package com.studybrowser.secure.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end check that a real multi-level-encoded Google sign-in chain
 * passes the policy. The specific URL shape came out of a real post-login
 * flow on the phone — the fix must not regress if Google reshuffles this
 * chain tomorrow.
 */
class GoogleAuthRealChainTest {

    private val serviceLoginChain = "https://accounts.google.com/ServiceLogin?continue=https://gds.google.com/web/landing?ep%3Dp%26gdsid%3D-1399574593%26tda%3DCAA%26gm3e%3Dfalse%26authuser%3D0%26hl%3Den%26continue%3Dhttps://accounts.google.com/ServiceLogin?continue%253Dhttps://www.google.com/%2526hl%253Den%2526authuser%253D0%2526passive%253Dtrue%2526sarp%253D1%2526aodrpl%253D1%2526checkedDomains%253Dyoutube%2526pstMsg%253D1%26rapt%3DAEjHL4N0fBCxSotZXYE_jiTKcxCHkENcr9dAZOLxIKLPS1Akvt-xp799Hjb98MVCVyi3VCEziboDIkGbhkSB3GL-Iz_N6kcANQ&hl=en&authuser=0&passive=true&sarp=1&osid=1"

    @Test
    fun `real post-login ServiceLogin chain is allowed`() {
        val decision = NavigationPolicy.decide(serviceLoginChain)
        assertTrue(
            "expected ALLOW but got ${decision.category}: ${decision.reason}",
            decision.allowed,
        )
        assertEquals(NavigationPolicy.Category.ALLOWED, decision.category)
    }

    @Test
    fun `real post-login redirect chain is allowed at every depth`() {
        // RedirectValidator recursively peels `continue`/`url`/… at every
        // encoded layer; the nested target (gds.google.com, accounts.google.com,
        // www.google.com) must all pass the policy.
        val redirect = NavigationPolicy.decideRedirect(serviceLoginChain, serviceLoginChain)
        assertTrue(
            "expected redirect ALLOW but got ${redirect.category}: ${redirect.reason}",
            redirect.allowed,
        )
        assertEquals(NavigationPolicy.Category.ALLOWED, redirect.category)
        assertTrue(RedirectValidator.firstBlockedNestedUrl(serviceLoginChain) == null)
    }

    @Test
    fun `recognises known google auth hosts`() {
        // Known hosts pass even though most are not in the education allowlist.
        for (h in listOf(
            "gds.google.com",
            "login.google.com",
            "one.google.com",
            "oauth.google.com",
            "consent.google.com",
            "ogs.google.com",
            "security.google.com",
            "passwords.google.com",
            "identitytoolkit.google.com",
        )) {
            val d = NavigationPolicy.decide("https://$h/")
            assertTrue(
                "$h expected allowed, got ${d.category}: ${d.reason}",
                d.allowed,
            )
            assertEquals(NavigationPolicy.Category.GOOGLE_AUTH_TRANSITION, d.category)
        }
    }

    @Test
    fun `rejects spoofed google auth host names`() {
        // Exact-domain-boundary checks: subdomain-of-fake-google and
        // look-alike TLDs must not be recognised as auth hosts.
        for (h in listOf(
            "accounts.google.com.evil.example",
            "gds.google.com.attacker.net",
            "accounts.googlecom.evil",
            "accountsgoogle.com",
            "googlegds.com",
            "login-google.com",
        )) {
            val d = NavigationPolicy.decide("https://$h/")
            assertFalse(
                "$h must not be recognised as a Google auth host",
                d.category == NavigationPolicy.Category.GOOGLE_AUTH_TRANSITION,
            )
        }
    }

    @Test
    fun `keyword layer still enforced outside google auth hosts`() {
        // The keyword exemption is scoped to auth hosts; on any other host
        // the same `checkedDomains=youtube` token still blocks.
        val d = NavigationPolicy.decide("https://www.google.com/?checkedDomains=youtube")
        assertFalse(d.allowed)
        assertEquals(NavigationPolicy.Category.KEYWORD, d.category)
    }

    @Test
    fun `nested social redirect on an exempt host is still blocked`() {
        // Open-redirect protection survives the exemption: a nested
        // social target is still rejected as REDIRECT.
        val d = NavigationPolicy.decideRedirect(
            "https://accounts.google.com/CheckCookie?continue=https://www.google.com/",
            "https://accounts.google.com/CheckCookie?continue=https://instagram.com/",
        )
        assertFalse(d.allowed)
        assertEquals(NavigationPolicy.Category.REDIRECT, d.category)
    }
}
