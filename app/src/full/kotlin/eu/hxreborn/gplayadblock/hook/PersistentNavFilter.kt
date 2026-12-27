package eu.hxreborn.gplayadblock.hook

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import eu.hxreborn.gplayadblock.Logger
import eu.hxreborn.gplayadblock.full.PersistentNavTargets
import eu.hxreborn.gplayadblock.settings.prefs.FilterSettings
import eu.hxreborn.gplayadblock.settings.prefs.FilterSwitch
import eu.hxreborn.gplayadblock.settings.prefs.StartTab
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

object PersistentNavFilter {
    fun install(
        module: XposedModule,
        application: Application,
        classLoader: ClassLoader,
        settings: FilterSettings,
        targets: PersistentNavTargets,
    ): Boolean {
        val constructor = targets.navConstructor.resolve(classLoader)
        val itemTypeField = targets.navItemTypeField.resolve(classLoader)
        val primaryCallbackField = targets.navPrimaryCallbackField.resolve(classLoader)
        val secondaryCallbackField = targets.navSecondaryCallbackField.resolve(classLoader)
        val actionConstructor = targets.navActionConstructor.resolve(classLoader)
        val callbackMethod = targets.navCallbackMethod.resolve(classLoader)
        val actionArguments =
            NavActionArguments.resolve(
                actionConstructor,
                primaryCallbackField,
                secondaryCallbackField,
            )
        val callbackClass = callbackMethod.declaringClass
        require(
            callbackClass.isInterface,
        ) { "nav callback ${callbackClass.name} is not an interface" }
        val navHidden =
            if (settings.isOn(FilterSwitch.MINIMAL_SEARCH_HOME)) {
                targets.navHiddenInstanceField?.resolve(classLoader)?.get(null)
            } else {
                null
            }
        if (settings.isOn(FilterSwitch.MINIMAL_SEARCH_HOME) && navHidden == null) {
            Logger.warn("navigation visibility target unresolved, bottom bar kept")
        }
        val positions = NavArguments.of(constructor, actionConstructor.declaringClass, navHidden)
        val hiddenTypes = settings.hiddenTabs().mapTo(mutableSetOf(), StartTab::name)
        val startTab = settings.startTab.name
        val hideBarWithOneTab = navHidden != null

        installLaunchTracking(
            module,
            application,
            classLoader,
            onSheetResumed = { runSheetSwitch(callbackMethod) },
            onMainResumedAfterOverlay = { runPendingRecovery(callbackMethod) },
        )

        module
            .hook(constructor)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val original =
                    chain.getArg(positions.items) as? List<*> ?: return@intercept chain.proceed()
                val selected = chain.getArg(positions.selected) as Int
                recovery.onSelected(selected)
                val previousSelected = lastSelected.getAndSet(selected)
                val indexed =
                    original.mapIndexedNotNull { index, item ->
                        item?.let { value -> IndexedValue(index, value) }
                    }
                val retained =
                    indexed.filterNot { item ->
                        enumName(itemTypeField.get(item.value)) in hiddenTypes
                    }
                if (retained.isEmpty()) return@intercept chain.proceed()

                val generation = launchGeneration.get()
                val linkAtPlan = linkGeneration.get()
                val now = SystemClock.elapsedRealtime()
                // The grace period covers the model built before the sheet is resumed; after
                // that the sheet's lifecycle decides, however late the model arrives.
                val underSheet = recovery.protectsNavigation()
                val isExternalNavigation = now < externalNavigationDeadline.get() || underSheet
                val applyStartTab = !isExternalNavigation && now < startTabDeadline.get()
                // The first model after a link always takes the request. If the sheet is already
                // closed (a late model), nothing has to wait: the planner switches tabs directly.
                val recoveryToken = recovery.consumeRequest()
                val hideBar = hideBarWithOneTab && retained.size == 1
                if (retained.size == indexed.size &&
                    !applyStartTab &&
                    !isExternalNavigation &&
                    !hideBar
                ) {
                    return@intercept chain.proceed()
                }
                val externalRecoveryRequested = isExternalNavigation && recoveryToken != null
                val originalIndices = retained.map { it.index }
                val plan =
                    NavSelectionPlanner.plan(
                        retainedTypes =
                            retained.map { item ->
                                enumName(itemTypeField.get(item.value))
                            },
                        retainedIndices = originalIndices,
                        selected = selected,
                        startTab = startTab,
                        applyStartTab = applyStartTab,
                        isExternalNavigation = isExternalNavigation,
                        externalRecoveryRequested = externalRecoveryRequested,
                        previousSelected = previousSelected,
                        isRecreating = now < recreationDeadline.get(),
                    )
                if (plan.consumesStartTab) {
                    startTabDeadline.set(0L)
                }
                val originalAction = chain.getArg(positions.action)
                val originalCallback = primaryCallbackField.get(originalAction)
                val arguments = chain.args.toTypedArray()
                if (retained.size != indexed.size) {
                    val filteredCallback =
                        filteredCallback(
                            classLoader,
                            callbackMethod,
                            originalCallback,
                            originalIndices,
                        )
                    arguments[positions.items] = retained.map { it.value }
                    arguments[positions.action] =
                        actionConstructor.newInstance(
                            *actionArguments.values(
                                filteredCallback,
                                secondaryCallbackField.get(originalAction),
                            ),
                        )
                }
                arguments[positions.selected] = plan.selectedPosition
                if (hideBar) positions.visibility?.let { index -> arguments[index] = navHidden }
                val result = chain.proceed(arguments)

                plan.navigateToIndex?.let { index ->
                    navigateBeforeReturning(linkAtPlan) {
                        callbackMethod.invoke(originalCallback, index)
                    }
                }
                latestCallback.set(originalCallback)
                if (plan.leavesApp) {
                    Logger.debug { "persistent nav back on the stand-in home tab: leaving" }
                    Handler(Looper.getMainLooper()).post {
                        // A launch meanwhile opened a new view: it must not go to the back.
                        if (launchGeneration.get() != generation) return@post
                        resumedMain.get()?.get()?.moveTaskToBack(true)
                    }
                }
                // The model of a link is usually built before its details sheet shows. The
                // switch then runs once the sheet is in front, or when the main activity is
                // resumed again if no sheet was involved (see installLaunchTracking).
                // The sheet may already be closed when a slow model arrives: recover now.
                var recoverNow =
                    plan.externalRecoveryIndex?.let { index ->
                        recoveryToken != null && recovery.plan(index, recoveryToken)
                    } == true
                // Play Store resets to its home tab behind the details sheet. A hidden tab must
                // not show there either, whichever model of the link reports it.
                originalIndices[plan.selectedPosition]
                    .takeIf { index -> isExternalNavigation && selected >= 0 && index != selected }
                    ?.let { index -> recoverNow = recovery.planForHiddenTab(index) || recoverNow }
                if (isExternalNavigation) {
                    Handler(Looper.getMainLooper()).post {
                        if (recoverNow) runPendingRecovery(callbackMethod)
                        runSheetSwitch(callbackMethod)
                    }
                }
                if (retained.size != original.size) {
                    Logger.debug { "persistent nav tabs=${original.size}->${retained.size}" }
                }
                result
            }
        return true
    }

    private class NavArguments(
        val items: Int,
        val selected: Int,
        val action: Int,
        val visibility: Int?,
    ) {
        companion object {
            fun of(
                constructor: Constructor<*>,
                actionClass: Class<*>,
                navHidden: Any?,
            ): NavArguments {
                val types = constructor.parameterTypes

                fun single(
                    role: String,
                    matches: (Class<*>) -> Boolean,
                ): Int {
                    val indices = types.indices.filter { index -> matches(types[index]) }
                    return requireNotNull(indices.singleOrNull()) {
                        "nav constructor $role parameters=${indices.size}"
                    }
                }

                return NavArguments(
                    items = single("list") { type -> List::class.java.isAssignableFrom(type) },
                    selected = single("int") { type -> type == Int::class.javaPrimitiveType },
                    action = single("action") { type -> type.isAssignableFrom(actionClass) },
                    visibility =
                        navHidden?.let { hidden ->
                            single("visibility") { type -> type.isInstance(hidden) }
                        },
                )
            }
        }
    }

    private fun filteredCallback(
        classLoader: ClassLoader,
        callbackMethod: Method,
        originalCallback: Any?,
        originalIndices: List<Int>,
    ): Any =
        Proxy.newProxyInstance(
            classLoader,
            arrayOf(callbackMethod.declaringClass),
        ) { proxy, method, args ->
            when (method.name) {
                callbackMethod.name -> {
                    val originalIndex =
                        (args?.firstOrNull() as? Int)?.let(
                            originalIndices::getOrNull,
                        )
                    originalIndex?.let { index -> callbackMethod.invoke(originalCallback, index) }
                }

                "toString" -> {
                    "FilteredPersistentNavCallback"
                }

                "hashCode" -> {
                    System.identityHashCode(proxy)
                }

                "equals" -> {
                    proxy === args?.firstOrNull()
                }

                else -> {
                    method.invoke(originalCallback, *(args ?: emptyArray()))
                }
            }
        }

    private fun runPendingRecovery(callbackMethod: Method) {
        val index = recovery.takeRecovery() ?: return
        val callback = latestCallback.get() ?: return
        try {
            Logger.debug { "external recovery index=$index" }
            callbackMethod.invoke(callback, index)
        } catch (exception: ReflectiveOperationException) {
            Logger.warn("external navigation recovery failed", exception)
        }
    }

    private fun runSheetSwitch(callbackMethod: Method) {
        val index = recovery.takeUnderOverlay(SystemClock.elapsedRealtime()) ?: return
        val callback = latestCallback.get() ?: return recovery.onSwitchFailed(index)
        try {
            Logger.debug { "tab switch under the details sheet index=$index" }
            callbackMethod.invoke(callback, index)
        } catch (exception: ReflectiveOperationException) {
            Logger.warn("tab switch under the details sheet failed", exception)
            recovery.onSwitchFailed(index)
        }
    }

    private fun installLaunchTracking(
        module: XposedModule,
        application: Application,
        classLoader: ClassLoader,
        onSheetResumed: () -> Unit,
        onMainResumedAfterOverlay: () -> Unit,
    ) {
        val mainActivityClass = classLoader.loadClass(mainActivityName(application))
        val mainHandler = Handler(Looper.getMainLooper())
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityPreCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) {
                    if (!mainActivityClass.isInstance(activity)) return
                    // A recreated activity (rotation, process restore) is not a new launch.
                    if (savedInstanceState != null) {
                        onMainRecreated()
                        return
                    }
                    lastSelected.set(null)
                    updateLaunchState(activity.intent, newTask = true)
                }

                override fun onActivityCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) = Unit

                override fun onActivityStarted(activity: Activity) = Unit

                override fun onActivityResumed(activity: Activity) {
                    if (mainActivityClass.isInstance(activity)) {
                        resumedMain.set(WeakReference(activity))
                    }
                    val isMain = mainActivityClass.isInstance(activity)
                    if (recovery.onActivityResumed(isMain)) {
                        mainHandler.postAtFrontOfQueue(onMainResumedAfterOverlay)
                    } else if (!isMain) {
                        mainHandler.post(onSheetResumed)
                    }
                }

                override fun onActivityPaused(activity: Activity) {
                    if (resumedMain.get()?.get() === activity) resumedMain.set(null)
                }

                override fun onActivityStopped(activity: Activity) = Unit

                override fun onActivitySaveInstanceState(
                    activity: Activity,
                    outState: Bundle,
                ) = Unit

                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )

        declaredInHierarchy(mainActivityClass, "onNewIntent", Intent::class.java)
            .forEach { method ->
                module
                    .hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        updateLaunchState(chain.getArg(0) as? Intent, newTask = false)
                        chain.proceed()
                    }
            }
        declaredInHierarchy(mainActivityClass, "recreate")
            .forEach { method ->
                module
                    .hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (mainActivityClass.isInstance(chain.thisObject)) onMainRecreated()
                        chain.proceed()
                    }
            }
    }

    private fun declaredInHierarchy(
        activityClass: Class<*>,
        name: String,
        vararg parameterTypes: Class<*>,
    ): List<Method> =
        generateSequence(activityClass) { type -> type.superclass }
            .flatMap { type -> type.declaredMethods.asSequence() }
            .filter { method ->
                method.name == name && method.parameterTypes.contentEquals(parameterTypes)
            }.distinct()
            .onEach { method -> method.isAccessible = true }
            .toList()

    private fun onMainRecreated() {
        recreationDeadline.set(SystemClock.elapsedRealtime() + RECREATION_GRACE_MILLIS)
        lastSelected.set(null)
        launchGeneration.incrementAndGet()
    }

    private fun updateLaunchState(
        intent: Intent?,
        newTask: Boolean,
    ) {
        val now = SystemClock.elapsedRealtime()
        // A launch starts a new tab history: its first hidden home tab is no Back.
        if (intent?.action == Intent.ACTION_VIEW || intent?.action == Intent.ACTION_MAIN) {
            lastSelected.set(null)
        }
        val tabRootLink =
            intent?.action == Intent.ACTION_VIEW &&
                intent.data?.let { uri ->
                    StoreLink.opensTabRoot(
                        scheme = uri.scheme,
                        host = uri.host,
                        path = uri.path,
                        hasQuery = uri.query != null,
                    )
                } == true
        when {
            tabRootLink ||
                (
                    intent?.action == Intent.ACTION_MAIN &&
                        intent.hasCategory(Intent.CATEGORY_LAUNCHER)
                )
            -> {
                launchGeneration.incrementAndGet()
                // A tab root link opens its own tab; only the launcher keeps a queued switch.
                if (tabRootLink) linkGeneration.incrementAndGet()
                externalNavigationDeadline.set(0L)
                recovery.onLauncherLaunch()
                // The start tab is a launch preference: apply it once for a fresh launch,
                // never again while the user moves between tabs.
                if (newTask) startTabDeadline.set(now + START_TAB_WINDOW_MILLIS)
            }

            intent?.action == Intent.ACTION_VIEW -> {
                launchGeneration.incrementAndGet()
                linkGeneration.incrementAndGet()
                externalNavigationDeadline.set(now + EXTERNAL_NAVIGATION_GRACE_MILLIS)
                recovery.onExternalLink()
                startTabDeadline.set(0L)
            }
        }
    }

    /** Enum constant name; enums are compared by name, never by an overridable toString. */
    private fun enumName(value: Any?): String? = (value as? Enum<*>)?.name

    private fun mainActivityName(application: Application): String {
        val component =
            requireNotNull(
                application.packageManager
                    .getLaunchIntentForPackage(application.packageName)
                    ?.component,
            ) { "Play Store launcher activity not found" }
        val info = application.packageManager.getActivityInfo(component, 0)
        return info.targetActivity ?: info.name
    }

    /**
     * Runs [action] on the main thread unless a link arrived since the navigation model was
     * built: the link opened its own page or tab and a tab switch would replace it.
     *
     * A launcher launch must not cancel it. Returning to a Play Store that has been in the
     * background for long makes it reset to its home tab while the activity starts, before the
     * launcher intent is delivered; dropping the switch then would leave a hidden tab on screen.
     */
    private fun navigateBeforeReturning(
        linkAtPlan: Long,
        action: () -> Unit,
    ) {
        navigation.submit {
            if (linkGeneration.get() != linkAtPlan) return@submit
            try {
                action()
            } catch (exception: InvocationTargetException) {
                Logger.warn("start tab navigation failed", exception)
            } catch (exception: IllegalAccessException) {
                Logger.warn("start tab navigation failed", exception)
            }
        }
    }

    private val navigation =
        PendingNavigation { action ->
            if (Looper.myLooper() == Looper.getMainLooper()) {
                action()
                true
            } else {
                Handler(Looper.getMainLooper()).postAtFrontOfQueue(action)
            }
        }
    private val launchGeneration = AtomicLong(0L)

    // Counts links only, not launcher launches, see navigateBeforeReturning.
    private val linkGeneration = AtomicLong(0L)
    private val externalNavigationDeadline = AtomicLong(0L)
    private val recovery = ExternalRecovery()
    private val latestCallback = AtomicReference<Any?>(null)

    // The tab selected by the previous navigation model, to recognize Back to a hidden home tab.
    private val lastSelected = AtomicReference<Int?>(null)
    private val resumedMain = AtomicReference<WeakReference<Activity>?>(null)
    private val startTabDeadline = AtomicLong(0L)
    private val recreationDeadline = AtomicLong(0L)

    private const val EXTERNAL_NAVIGATION_GRACE_MILLIS = 2_000L
    private const val START_TAB_WINDOW_MILLIS = 10_000L
    private const val RECREATION_GRACE_MILLIS = 2_000L
}
