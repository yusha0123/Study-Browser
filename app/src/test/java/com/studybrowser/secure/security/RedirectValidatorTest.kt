package com.studybrowser.secure.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Redirect-chain and nested-URL extraction behavior. */
class RedirectValidatorTest {

    @Test
    fun `extracts absolute nested urls`() {
        val found: List<String> = RedirectValidator.extractNestedUrlCandidates(
            "https://example.com/redirect?url=https://twitter.com/x",
        )
        assertEquals(listOf("https://twitter.com/x"), found)
    }

    @Test
    fun `extracts schemeless nested hosts`() {
        val found: List<String> = RedirectValidator.extractNestedUrlCandidates(
            "https://example.com/redirect?url=twitter.com/x",
        )
        assertEquals(listOf("https://twitter.com/x"), found)
    }

    @Test
    fun `recognizes google continue parameters`() {
        val found: List<String> = RedirectValidator.extractNestedUrlCandidates(
            "https://accounts.google.com/ServiceLogin?continue=https://classroom.google.com/u/0/h",
        )
        assertEquals(listOf("https://classroom.google.com/u/0/h"), found)
    }

    @Test
    fun `ignores plain-text parameter values`() {
        assertTrue(
            RedirectValidator.extractNestedUrlCandidates(
                "https://www.google.com/search?q=photosynthesis",
            ).isEmpty(),
        )
    }

    @Test
    fun `flags blocked nested urls`() {
        assertNotNull(
            RedirectValidator.firstBlockedNestedUrl(
                "https://example.com/redirect?url=https://twitter.com/x",
            ),
        )
        assertNotNull(
            RedirectValidator.firstBlockedNestedUrl(
                "https://example.com/redirect?url=twitter.com/x",
            ),
        )
    }

    @Test
    fun `passes clean nested urls on allowlisted hosts`() {
        assertNull(
            RedirectValidator.firstBlockedNestedUrl(
                "https://accounts.google.com/x?continue=https://classroom.google.com/u/0/h",
            ),
        )
    }

    @Test
    fun `redirect to javascript is blocked`() {
        val decision: NavigationPolicy.Decision = RedirectValidator.validateRedirect(
            "https://www.google.com/",
            "javascript:alert(1)",
        )
        assertFalse(decision.allowed)
        assertEquals(NavigationPolicy.Category.REDIRECT, decision.category)
    }

    @Test
    fun `redirect between allowlisted hosts is allowed`() {
        val decision: NavigationPolicy.Decision = RedirectValidator.validateRedirect(
            "https://accounts.google.com/",
            "https://classroom.google.com/u/0/h",
        )
        assertTrue(decision.allowed)
    }
}
