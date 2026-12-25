package eu.hxreborn.gplayadblock

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LocalizedTextTest {
    private val text = LocalizedText("english", "russian", "chinese")

    @Test
    fun `russian and simplified chinese locales get their translation`() {
        listOf("ru", "ru-RU", "ru-KZ").forEach { assertText("russian", it) }
        listOf("zh", "zh-CN", "zh-SG", "zh-Hans-CN", "zh-Hans-HK").forEach {
            assertText("chinese", it)
        }
    }

    @Test
    fun `other locales and traditional chinese get english`() {
        listOf("en-US", "es-ES", "uk-UA", "zh-TW", "zh-HK", "zh-MO", "zh-Hant-TW").forEach {
            assertText("english", it)
        }
    }

    private fun assertText(
        expected: String,
        tag: String,
    ) = assertEquals(tag, expected, text.forLocale(Locale.forLanguageTag(tag)))
}
