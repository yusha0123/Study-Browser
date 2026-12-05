package com.studybrowser.secure.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Address-bar intent interpretation (URL vs. search query). */
class SearchHelperTest {

    @Test
    fun `plain words become google search urls`() {
        assertEquals(
            "https://www.google.com/search?q=photosynthesis",
            SearchHelper.toNavigationUrl("photosynthesis"),
        )
    }

    @Test
    fun `multi-word queries become google search urls`() {
        val url: String = SearchHelper.toNavigationUrl("what is photosynthesis")
        assertTrue(url.startsWith("https://www.google.com/search?q="))
        // Never leak the query to another engine or plain http.
        assertFalse(url.startsWith("http://"))
    }

    @Test
    fun `queries are percent-encoded`() {
        val url: String = SearchHelper.toNavigationUrl("a&b=c?d")
        assertTrue(url.startsWith(SearchHelper.SEARCH_BASE))
        assertFalse(url.contains("&b="))
    }

    @Test
    fun `bare hostnames gain https scheme`() {
        assertEquals(
            "https://classroom.google.com/",
            SearchHelper.toNavigationUrl("classroom.google.com/"),
        )
    }

    @Test
    fun `explicit https urls pass through untouched`() {
        assertEquals(
            "https://docs.google.com/x",
            SearchHelper.toNavigationUrl("https://docs.google.com/x"),
        )
    }

    @Test
    fun `explicit http is preserved so policy can block it`() {
        assertEquals(
            "http://example.com/",
            SearchHelper.toNavigationUrl("http://example.com/"),
        )
        assertFalse(NavigationPolicy.decide(SearchHelper.toNavigationUrl("http://example.com/")).allowed)
    }

    @Test
    fun `credential-like input never becomes navigation`() {
        val url: String = SearchHelper.toNavigationUrl("user@classroom.google.com")
        // Falls through to search; the '@' form must not turn into a URL.
        assertTrue(url.startsWith(SearchHelper.SEARCH_BASE))
    }

    @Test
    fun `empty input goes home`() {
        assertEquals(SearchHelper.HOME_URL, SearchHelper.toNavigationUrl("   "))
    }
}
