package eu.hxreborn.gplayadblock.hook

import eu.hxreborn.gplayadblock.Logger
import eu.hxreborn.gplayadblock.discovery.MethodRef
import eu.hxreborn.gplayadblock.settings.prefs.FilterSettings
import eu.hxreborn.gplayadblock.settings.prefs.FilterSwitch
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule

object AiPlanFilter {
    fun install(
        module: XposedModule,
        classLoader: ClassLoader,
        settings: FilterSettings,
        disabledCheck: MethodRef,
    ): Boolean {
        if (!settings.isOn(FilterSwitch.HIDE_AI_PLAN)) return false
        module
            .hook(disabledCheck.resolve(classLoader))
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                if (chain.proceed() != true) Logger.debug { "account menu AI plan disabled" }
                true
            }
        return true
    }
}
