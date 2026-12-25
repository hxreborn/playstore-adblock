package eu.hxreborn.gplayadblock

import java.util.Locale

internal class LocalizedText(
    private val english: String,
    private val russian: String,
    private val simplifiedChinese: String,
) {
    fun current(): String = forLocale(Locale.getDefault())

    fun forLocale(locale: Locale): String =
        when {
            locale.language == "ru" -> russian
            isSimplifiedChinese(locale) -> simplifiedChinese
            else -> english
        }

    private fun isSimplifiedChinese(locale: Locale): Boolean =
        locale.language == "zh" &&
            when (locale.script) {
                "Hans" -> true
                "" -> locale.country !in TRADITIONAL_CHINESE_REGIONS
                else -> false
            }

    private companion object {
        val TRADITIONAL_CHINESE_REGIONS = setOf("TW", "HK", "MO")
    }
}
