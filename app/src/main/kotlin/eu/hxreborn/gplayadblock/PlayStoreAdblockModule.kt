package eu.hxreborn.gplayadblock

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import eu.hxreborn.gplayadblock.discovery.DexKitResolver
import eu.hxreborn.gplayadblock.discovery.HookGroup
import eu.hxreborn.gplayadblock.discovery.ResolvedTargets
import eu.hxreborn.gplayadblock.discovery.TargetCache
import eu.hxreborn.gplayadblock.hook.EmptyPageLoader
import eu.hxreborn.gplayadblock.hook.PresentationClassifier
import eu.hxreborn.gplayadblock.hook.SearchSuggestionFilter
import eu.hxreborn.gplayadblock.hook.SpotlightHeaderFilter
import eu.hxreborn.gplayadblock.hook.StreamCacheFilter
import eu.hxreborn.gplayadblock.hook.StreamNodeFilter
import eu.hxreborn.gplayadblock.hook.StreamResponseFilter
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import java.util.concurrent.atomic.AtomicBoolean

@PublishedApi
internal lateinit var module: PlayStoreAdblockModule

class PlayStoreAdblockModule : XposedModule() {
    private lateinit var processName: String

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        module = this
        processName = param.processName
        if (processName != TARGET_PACKAGE) return
        Logger.info("loaded in $processName")
    }

    @SuppressLint("DiscouragedPrivateApi")
    override fun onPackageReady(param: PackageReadyParam) {
        if (param.packageName != TARGET_PACKAGE ||
            processName != TARGET_PACKAGE ||
            !param.isFirstPackage
        ) {
            return
        }
        val attach = Application::class.java.getDeclaredMethod("attach", Context::class.java)
        attach.isAccessible = true
        val interceptor = BootstrapInterceptor(this, param.classLoader)
        hook(attach)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain -> interceptor.intercept(chain) }
    }

    private class BootstrapInterceptor(
        private val module: PlayStoreAdblockModule,
        private val classLoader: ClassLoader,
    ) {
        private val installed = AtomicBoolean()

        fun intercept(chain: XposedInterface.Chain): Any? {
            chain.proceed()
            if (!installed.compareAndSet(false, true)) return null
            val context = chain.getArg(0) as Context
            module.install(context, chain.thisObject as Application, classLoader)
            return null
        }
    }

    private fun install(
        context: Context,
        application: Application,
        classLoader: ClassLoader,
    ) {
        try {
            val packageInfo = context.packageManager.getPackageInfo(TARGET_PACKAGE, 0)
            val cacheKey =
                TargetCache.Key(
                    targetVersionCode = packageInfo.longVersionCode,
                    targetLastUpdateTime = packageInfo.lastUpdateTime,
                    moduleVersionCode = BuildConfig.VERSION_CODE.toLong(),
                    moduleApkPath = moduleApplicationInfo.sourceDir,
                )
            val status =
                "Play Store ${packageInfo.versionName} (${packageInfo.longVersionCode}) " +
                    "module v${BuildConfig.VERSION_NAME}"
            val applicationInfo = context.applicationInfo
            val cached = TargetCache.load(dataDir = applicationInfo.dataDir, key = cacheKey)
            val targets =
                cached ?: DexKitResolver
                    .resolve(
                        buildList {
                            add(applicationInfo.sourceDir)
                            applicationInfo.splitSourceDirs?.let(::addAll)
                        },
                    ).also { resolved ->
                        TargetCache.store(
                            dataDir = applicationInfo.dataDir,
                            key = cacheKey,
                            targets = resolved,
                        )
                    }
            val source =
                when {
                    cached != null -> "from-cache"
                    DexKitResolver.hasNativeLoadFailure() -> "native-load-failed"
                    else -> "fresh-scan"
                }

            when (targets) {
                is ResolvedTargets.Missing -> {
                    Logger.error(
                        "resolution missing resolved=$source : $status reason=${targets.reason}",
                    )
                    notifyFilteringUnavailable(context)
                }

                is ResolvedTargets.Resolved -> {
                    Logger.debug {
                        "targets resolved streamMethod=${targets.streamDataMethod.className}." +
                            targets.streamDataMethod.methodName
                    }
                    val variant =
                        VariantConfiguration.setUp(
                            this,
                            application,
                            classLoader,
                            targets,
                            cacheKey,
                        )
                    val installed = installHookGroups(classLoader, targets, variant)
                    val active = installed.joinToString(",", "[", "]")
                    val missing = REQUIRED_HOOK_GROUPS - installed
                    if (missing.isEmpty()) {
                        Logger.info("hooks installed hooks=$active resolved=$source : $status")
                    } else {
                        Logger.warn(
                            "hooks install incomplete active=$active " +
                                "missing=${missing.joinToString(",", "[", "]")} " +
                                "resolved=$source : $status",
                        )
                        notifyFilteringUnavailable(context)
                    }
                    variant.installAfterSponsored(installed)
                }
            }
        } catch (exception: Exception) {
            Logger.error("deferred installation failed", exception)
            notifyFilteringUnavailable(context)
        }
    }

    private fun installHookGroups(
        classLoader: ClassLoader,
        targets: ResolvedTargets.Resolved,
        variant: VariantSetup,
    ): Set<String> {
        targets.suggestionFailure?.let { reason ->
            Logger.warn("search suggestion targets unresolved reason=$reason")
        }
        targets.spotlightFailure?.let { reason ->
            Logger.warn("spotlight header targets unresolved reason=$reason")
        }
        targets.pageLoaderFailure?.let { reason ->
            Logger.warn("page loader targets unresolved reason=$reason")
        }
        val mismatches = HookGroup.inputMismatches(targets)

        fun sponsored() = PresentationClassifier.from(classLoader, targets)
        return listOfNotNull(
            install(HookGroup.GRAPH, mismatches) {
                StreamNodeFilter.install(
                    this,
                    classLoader,
                    targets,
                    variant.removalPolicy(sponsored(), graph = true),
                )
            },
            targets.suggestion?.let { suggestion ->
                install(HookGroup.SEARCH, mismatches) {
                    SearchSuggestionFilter.install(this, classLoader, suggestion)
                }
            },
            install(HookGroup.CACHE, mismatches) {
                StreamCacheFilter.install(
                    this,
                    classLoader,
                    targets,
                    variant.removalPolicy(sponsored(), graph = false),
                )
            },
            install(HookGroup.RESPONSE, mismatches) {
                StreamResponseFilter.install(
                    this,
                    classLoader,
                    targets,
                    variant.removalPolicy(sponsored(), graph = false),
                )
            },
            targets.spotlight?.let { spotlight ->
                install(HookGroup.SPOTLIGHT, mismatches) {
                    SpotlightHeaderFilter.install(this, classLoader, targets, spotlight)
                }
            },
            targets.pageLoader?.let { pageLoader ->
                install(HookGroup.PAGE_LOADER, mismatches) {
                    EmptyPageLoader.install(this, classLoader, pageLoader)
                }
            },
        ).toSet()
    }

    private fun install(
        group: HookGroup,
        mismatches: Map<HookGroup, List<String>>,
        install: () -> Unit,
    ): String? {
        mismatches[group]?.let { reasons ->
            Logger.error(
                "hook group '${group.label}' refused, its arguments moved: " +
                    reasons.joinToString("; "),
            )
            return null
        }
        return try {
            install()
            group.label
        } catch (exception: Exception) {
            Logger.error("hook group '${group.label}' failed to install", exception)
            null
        }
    }

    private companion object {
        val REQUIRED_HOOK_GROUPS = setOf(HookGroup.CACHE.label, HookGroup.RESPONSE.label)
        const val FILTERING_UNAVAILABLE_TOAST_DELAY_MS = 3000L
        val FILTERING_UNAVAILABLE_MESSAGE =
            LocalizedText(
                english = "GPlay Adblock couldn't start. Ads may appear. Check Xposed logs.",
                russian =
                    "GPlay Adblock не запустился. Может появляться реклама. " +
                        "Проверьте журналы Xposed.",
                simplifiedChinese = "GPlay Adblock 未能启动，可能会出现广告。请查看 Xposed 日志。",
            )
        val TARGET_PACKAGE: String = BuildConfig.TARGET_PACKAGE

        fun notifyFilteringUnavailable(context: Context) {
            Handler(Looper.getMainLooper()).postDelayed(
                {
                    try {
                        Toast
                            .makeText(
                                context,
                                FILTERING_UNAVAILABLE_MESSAGE.current(),
                                Toast.LENGTH_LONG,
                            ).show()
                    } catch (_: Exception) {
                    }
                },
                FILTERING_UNAVAILABLE_TOAST_DELAY_MS,
            )
        }
    }
}
