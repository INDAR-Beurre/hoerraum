package de.hoerraum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordsTest {
    private val languages = listOf("en", "de", "fr", "es", "it", "pt", "nl", "pl", "cs", "tr")
    private val files = languages.associateWith(::FileWords)
    private val value = Regex("""%(?:\d\$)?(?:02)?[sd]""")
    private fun values(text: String) = value.findAll(text).map { it.value.replace("02", "") }.sorted().toList()

    @Test fun everyLanguageSaysEverything() {
        val english = files.getValue("en")
        for ((language, words) in files) {
            assertEquals(language, english.texts.keys, words.texts.keys)
            assertEquals(language, english.counted.keys, words.counted.keys)
            assertEquals(language, words.texts["language"])
            for ((name, text) in words.texts) {
                assertTrue("$language $name", text.isNotBlank())
                assertEquals("$language $name", values(english.texts.getValue(name)), values(text))
                // A lone percent sign would stop the app where a value is put in.
                assertEquals("$language $name", text.count { it == '%' }, values(text).size)
            }
        }
    }

    @Test fun everyLanguageCountsItsOwnWay() {
        val forms = mapOf("pl" to setOf("one", "few", "many", "other"), "cs" to setOf("one", "few", "many", "other")) +
            listOf("fr", "es", "it", "pt").associateWith { setOf("one", "many", "other") }
        for ((language, words) in files) for ((name, counted) in words.counted) {
            assertEquals("$language $name", forms[language] ?: setOf("one", "other"), counted.keys)
            for ((form, text) in counted) if (form != "one") assertEquals("$language $name $form", listOf("%d"), values(text))
        }
    }

    @Test fun theTabsFitUnderTheirSymbols() {
        for ((language, words) in files) for (tab in listOf("tab_today", "tab_search", "tab_library"))
            assertTrue("$language $tab", words.texts.getValue(tab).length <= 11)
    }

    @Test fun lengthsAndSpeedsFollowTheLanguage() {
        Words.source = files.getValue("en")
        assertEquals("1 hr 5 min", lengthLabel(65 * 60_000L))
        assertEquals("1.25×", rateLabel(1.25f))
        Words.source = files.getValue("de")
        assertEquals("1 Std. 5 Min.", lengthLabel(65 * 60_000L))
        assertEquals("1,25×", rateLabel(1.25f))
    }
}
