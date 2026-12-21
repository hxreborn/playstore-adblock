package eu.hxreborn.gplayadblock.hook

import eu.hxreborn.gplayadblock.Logger
import eu.hxreborn.gplayadblock.discovery.ConstructorRef
import eu.hxreborn.gplayadblock.settings.prefs.FilterSettings
import eu.hxreborn.gplayadblock.settings.prefs.FilterSwitch
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule

object AutoUpdateCardFilter {
    private const val ELIGIBLE_ARGUMENT = 1

    fun install(
        module: XposedModule,
        classLoader: ClassLoader,
        settings: FilterSettings,
        stateConstructor: ConstructorRef,
    ): Boolean {
        if (!settings.isOn(FilterSwitch.HIDE_AUTO_UPDATE_CARD)) return false
        val constructor = stateConstructor.resolve(classLoader)
        if (constructor.parameterTypes.getOrNull(ELIGIBLE_ARGUMENT) !=
            Boolean::class.javaPrimitiveType
        ) {
            return false
        }
        module
            .hook(constructor)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                if (chain.getArg(ELIGIBLE_ARGUMENT) != true) return@intercept chain.proceed()
                Logger.debug { "auto-update card eligibility cleared" }
                val arguments = chain.args.toTypedArray()
                arguments[ELIGIBLE_ARGUMENT] = false
                chain.proceed(arguments)
            }
        return true
    }
}
