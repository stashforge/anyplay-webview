package dev.anyplay.webview

import org.junit.Assert.*
import org.junit.Test

class LanguagePrefsTest {
    @Test fun normalizesIso2AndIso3AndDeduplicatesInOrder() {
        assertEquals("eng", normalizeLanguageCode("en"))
        assertEquals("tel", normalizeLanguageCode("TE"))
        assertEquals("jpn", normalizeLanguageCode("ja"))
        assertEquals("custom", normalizeLanguageCode(" Custom "))
        assertEquals(listOf("eng", "tel", "jpn"), parseLanguageList("en, tel, ENG, ja, , jpn"))
        assertEquals("eng,tel,jpn", formatLanguageList(listOf("en", "te", "en", "ja")))
    }

    @Test fun summaryShowsArrowPriorityOrAuto() {
        assertEquals("Auto", languageSummary(""))
        assertEquals("Auto", languageSummary(" , "))
        assertEquals("Telugu → English → Japanese", languageSummary("te,en,jpn"))
    }

    @Test fun filterQueryAndCompletedCodesHandlePartialTyping() {
        assertEquals("jp", parseLanguageInput("eng,jp").filterQuery)
        assertEquals(listOf("eng"), parseLanguageInput("eng,jp").codes)
        assertEquals(listOf("eng", "jpn"), parseLanguageInput("eng,ja").codes)
        assertEquals(listOf("eng", "tel"), parseLanguageInput("eng,tel").codes)
        assertEquals(listOf("eng", "tel", "jpn"), toggleLanguageCode(parseLanguageInput("eng,tel").codes, "ja"))
        assertEquals(listOf("eng", "jpn"), parseLanguageInput("eng,ja,").codes)
        assertEquals(listOf("eng", "tel"), parseLanguageInput("eng,tel", commitAll = true).codes)
        assertEquals(listOf("eng", "tel"), parseLanguageInput("en,telugu", commitAll = true).codes)
    }

    @Test fun tieredResolutionHandlesNamesCustomCodesAndTypos() {
        assertEquals(LanguageToken.Known("eng"), resolveLanguageToken("english"))
        assertEquals(LanguageToken.Known("tel"), resolveLanguageToken("te"))
        assertEquals(LanguageToken.Known("por-br"), resolveLanguageToken("pt-br"))
        assertEquals(LanguageToken.Custom("und"), resolveLanguageToken("und"))
        assertEquals(LanguageToken.Custom("yue"), resolveLanguageToken("yue"))
        assertEquals(LanguageToken.Invalid("japp"), resolveLanguageToken("japp"))
        assertEquals(LanguageToken.Invalid("123"), resolveLanguageToken("123"))

        val parsed = parseLanguageInput("english,yue,japp,", commitAll = false)
        assertEquals(listOf("eng", "yue"), parsed.codes)
        assertEquals(setOf("yue"), parsed.customCodes)
        assertEquals(listOf("japp"), parsed.invalidTokens)
        assertNotNull(invalidLanguageMessage(parsed.invalidTokens))
    }

    @Test fun toggleAddsAndRemovesWhilePreservingOrder() {
        var list = emptyList<String>()
        list = toggleLanguageCode(list, "te")
        list = toggleLanguageCode(list, "en")
        list = toggleLanguageCode(list, "ja")
        assertEquals(listOf("tel", "eng", "jpn"), list)
        list = toggleLanguageCode(list, "eng")
        assertEquals(listOf("tel", "jpn"), list)
    }

    @Test fun sidecarCanOutrankAnEmbeddedTrackButTiesKeepEmbedded() {
        val pref = "tel,eng"
        val embedded = bestLanguageMatch(listOf("fr","en"), pref) { it }!!
        assertEquals("en", embedded.first)
        assertEquals("te", bestLanguageMatch(listOf("eng","te"), pref, embedded.second) { it }?.first)
        assertNull(bestLanguageMatch(listOf("eng"), pref, embedded.second) { it })
        assertNull(bestLanguageMatch(listOf("tel"), "") { it })
    }

    @Test fun regionalTagsKeepTheirRegion() {
        assertEquals(0, languagePriorityRank("pt-BR,en", "pt_BR.forced"))
        assertEquals(1, languagePriorityRank("pt-PT,pt", "por-BR"))
        assertEquals(Int.MAX_VALUE, languagePriorityRank("pt-BR", "pt-PT"))
    }

    @Test fun priorityRankMatchesOrderedPreferenceList() {
        val pref = "tel,eng,jpn"
        assertEquals(0, languagePriorityRank(pref, "te.forced"))
        assertEquals(0, languagePriorityRank(pref, "tel"))
        assertEquals(1, languagePriorityRank(pref, "ENG"))
        assertEquals(2, languagePriorityRank(pref, "jpn"))
        assertEquals(Int.MAX_VALUE, languagePriorityRank(pref, "fra"))
        assertTrue(languageMatches(pref, "en"))
        assertFalse(languageMatches(pref, "ben"))
    }

    @Test fun queryMatchesDisplayNameIso2AndIso3() {
        val jpn = canonicalLanguageOptions().first { it.code == "jpn" }
        assertTrue(languageOptionMatchesQuery(jpn, "jpn"))
        assertTrue(languageOptionMatchesQuery(jpn, "ja"))
        assertTrue(languageOptionMatchesQuery(jpn, "japan"))
        assertFalse(languageOptionMatchesQuery(jpn, "telugu"))
    }
}
