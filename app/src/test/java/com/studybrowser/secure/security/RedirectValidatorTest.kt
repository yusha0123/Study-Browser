package com.studybrowser.secure.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

/**
 * Redirects are re-decided hop by hop on the target URL only.
 * `continue=`/`url=` parameters are never inspected: they are judged when
 * (and if) the browser actually navigates to them.
 */
class RedirectValidatorTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun loadRules() {
            PolicyEngine.loadFromRepoAssetsForTests()
        }
    }

    @Test
    fun `redirect between approved hosts is allowed`() {
        val d: NavigationPolicy.Decision = RedirectValidator.validateRedirect(
            "https://accounts.google.com/",
            "https://classroom.google.com/u/0/h",
        )
        assertTrue(d.allowed)
    }

    @Test
    fun `redirect to social is blocked as redirect`() {
        val d: NavigationPolicy.Decision = RedirectValidator.validateRedirect(
            "https://www.google.com/",
            "https://instagram.com/",
        )
        assertFalse(d.allowed)
        assertEquals(NavigationPolicy.Category.REDIRECT, d.category)
    }

    @Test
    fun `redirect carrying social continue is still allowed`() {
        // The continue target is not judged now; navigating to it later blocks.
        val d: NavigationPolicy.Decision = RedirectValidator.validateRedirect(
            "https://accounts.google.com/ServiceLogin",
            "https://accounts.google.com/ServiceLogin?continue=https://www.instagram.com/",
        )
        assertTrue("continue param must not affect the current hop, got ${d.category}", d.allowed)
        val later: NavigationPolicy.Decision =
            NavigationPolicy.decide("https://www.instagram.com/")
        assertFalse(later.allowed)
    }

    @Test
    fun `redirect to javascript is blocked`() {
        val d: NavigationPolicy.Decision = RedirectValidator.validateRedirect(
            "https://www.google.com/",
            "javascript:alert(1)",
        )
        assertFalse(d.allowed)
        assertEquals(NavigationPolicy.Category.REDIRECT, d.category)
    }

    @Test
    fun `redirect to open-redirect path is blocked`() {
        val d: NavigationPolicy.Decision = RedirectValidator.validateRedirect(
            "https://www.google.com/search?q=x",
            "https://www.google.com/url?q=https://instagram.com/",
        )
        assertFalse(d.allowed)
        assertEquals(NavigationPolicy.Category.REDIRECT, d.category)
    }
}
