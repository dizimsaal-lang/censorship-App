package com.example.censorship

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CensorMatcherTest {

    private val sampleBlacklist = CensorMatcher.compileBlacklist(
        listOf("password", "secret", "ass", "bad phrase", "reddit.com")
    )

    @Test
    fun detectsPlainAndLeetspeakVisualWords() {
        val text = "Do not share your p@ssw0rd or s3cr3t!"
        val matches = CensorMatcher.findVisualMatches(text, sampleBlacklist)

        assertEquals(2, matches.size)
        assertEquals("password", matches[0].matchedWord)
        assertEquals("p@ssw0rd", text.substring(matches[0].startIndex, matches[0].endIndex))
        assertEquals("secret", matches[1].matchedWord)
        assertEquals("s3cr3t!", text.substring(matches[1].startIndex, matches[1].endIndex))
    }

    @Test
    fun detectsSpacedOutObfuscationWithoutFalseMatchingNormalWords() {
        val spacedText = "Here is s e c r e t text and a classic sentence"
        val matches = CensorMatcher.findVisualMatches(spacedText, sampleBlacklist)

        assertEquals(1, matches.size)
        assertEquals("secret", matches[0].matchedWord)
        assertEquals("s e c r e t", spacedText.substring(matches[0].startIndex, matches[0].endIndex))
    }

    @Test
    fun avoidsFalsePositivesOnShortWordsInsideBenignWords() {
        val benign = "The glass class passed assessment smoothly"
        val matches = CensorMatcher.findVisualMatches(benign, sampleBlacklist)
        assertTrue(matches.isEmpty())
    }

    @Test
    fun detectsMultiWordPhrase() {
        val text = "Please avoid saying bad phrase here"
        val matches = CensorMatcher.findVisualMatches(text, sampleBlacklist)
        assertEquals(1, matches.size)
        assertEquals("bad phrase", matches[0].matchedWord)
        assertEquals("bad phrase", text.substring(matches[0].startIndex, matches[0].endIndex))
    }

    @Test
    fun spokenMatcherEnforcesWordBoundaries() {
        assertNull(CensorMatcher.findSpokenMatch("hello class assembly", sampleBlacklist))
        assertEquals("password", CensorMatcher.findSpokenMatch("say the passwords aloud", sampleBlacklist))
        assertEquals("bad phrase", CensorMatcher.findSpokenMatch("this is a bad phrase", sampleBlacklist))
    }

    @Test
    fun restrictedDomainMatcherCatchesAdultAndCustomDomains() {
        val rules = CensorMatcher.compileBlacklist(listOf("reddit.com", "x.com"))
        assertNotNull(CensorMatcher.findRestrictedDomainMatch("https://www.reddit.com/r/all", rules))
        assertNotNull(CensorMatcher.findRestrictedDomainMatch("mobile.x.com/home", rules))
        assertNotNull(CensorMatcher.findRestrictedDomainMatch("example.xxx:443/video", rules))
        assertNotNull(CensorMatcher.findRestrictedDomainMatch("google.com/search?q=pornhub", rules))
        assertNotNull(CensorMatcher.findRestrictedDomainMatch("pornhub", rules))
        assertNull(CensorMatcher.findRestrictedDomainMatch("dropbox.com/home", rules))
        assertNull(CensorMatcher.findRestrictedDomainMatch("netflix.com/browse", rules))
        assertNull(CensorMatcher.findRestrictedDomainMatch("wikipedia.org/wiki/Pebble", rules))
    }
}
