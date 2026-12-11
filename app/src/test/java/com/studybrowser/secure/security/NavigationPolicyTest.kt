package com.studybrowser.secure.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end policy decisions: the exact acceptance table from the
 * requirements, plus spoofing, encoding, redirect, pop-up/new-tab,
 * external-intent and keyword-injection cases.
 */
class NavigationPolicyTest {

    private fun assertAllowed(url: String) {
        val decision: NavigationPolicy.Decision = NavigationPolicy.decide(url)
        assertTrue("expected ALLOW for $url but got ${decision.category}: ${decision.reason}", decision.allowed)
        assertEquals(NavigationPolicy.Category.ALLOWED, decision.category)
    }

    private fun assertBlocked(url: String): NavigationPolicy.Decision {
        val decision: NavigationPolicy.Decision = NavigationPolicy.decide(url)
        assertFalse("expected BLOCK for $url but it was allowed", decision.allowed)
        return decision
    }

    // -- required acceptance table ------------------------------------------

    @Test
    fun `allows classroom`() = assertAllowed("https://classroom.google.com/")

    @Test
    fun `allows forms`() = assertAllowed("https://forms.google.com/")

    @Test
    fun `allows docs`() = assertAllowed("https://docs.google.com/")

    @Test
    fun `allows drive`() = assertAllowed("https://drive.google.com/")

    @Test
    fun `allows meet`() = assertAllowed("https://meet.google.com/")

    @Test
    fun `allows google search`() = assertAllowed("https://www.google.com/")

    @Test
    fun `allows google search query`() =
        assertAllowed("https://www.google.com/search?q=photosynthesis")

    @Test
    fun `blocks instagram`() {
        assertBlocked("https://instagram.com/")
    }

    @Test
    fun `blocks facebook`() {
        assertBlocked("https://facebook.com/")
    }

    @Test
    fun `blocks x`() {
        assertBlocked("https://x.com/")
    }

    @Test
    fun `blocks twitter`() {
        assertBlocked("https://twitter.com/")
    }

    @Test
    fun `blocks snapchat`() {
        assertBlocked("https://snapchat.com/")
    }

    @Test
    fun `blocks telegram`() {
        assertBlocked("https://telegram.org/")
    }

    @Test
    fun `blocks tiktok`() {
        assertBlocked("https://tiktok.com/")
    }

    @Test
    fun `blocks reddit`() {
        assertBlocked("https://reddit.com/")
    }

    @Test
    fun `blocks discord`() {
        assertBlocked("https://discord.com/")
    }

    @Test
    fun `blocks youtube`() {
        assertBlocked("https://youtube.com/")
    }

    @Test
    fun `blocks random websites`() {
        assertBlocked("https://randomwebsite.com/")
    }

    @Test
    fun `blocks deceptive subdomain google com instagram`() {
        assertBlocked("https://google.com.instagram.com/")
    }

    @Test
    fun `blocks lookalike domain google-login-example`() {
        assertBlocked("https://google-login-example.com/")
    }

    @Test
    fun `blocks javascript urls`() {
        assertBlocked("javascript:alert(1)")
    }

    @Test
    fun `blocks file urls`() {
        assertBlocked("file:///etc/passwd")
    }

    @Test
    fun `blocks intent urls`() {
        assertBlocked("intent://example.com/#Intent;scheme=https;end")
    }

    @Test
    fun `blocks http external website`() {
        assertBlocked("http://example.com/")
    }

    // -- hardening cases -----------------------------------------------------

    @Test
    fun `blocks whatsapp telegram tiktok pinterest linkedin twitch vimeo`() {
        assertBlocked("https://whatsapp.com/")
        assertBlocked("https://web.telegram.org/")
        assertBlocked("https://www.tiktok.com/@x")
        assertBlocked("https://pinterest.com/")
        assertBlocked("https://linkedin.com/in/x")
        assertBlocked("https://twitch.tv/")
        assertBlocked("https://vimeo.com/123")
        assertBlocked("https://m.facebook.com/")
    }

    @Test
    fun `blocks deceptive nested approved names`() {
        assertBlocked("https://classroom.google.com.evil.com/")
        assertBlocked("https://google.com.fakewebsite.net/")
        assertBlocked("https://drive-google.com/")
        assertBlocked("https://googledocs.example.com/")
    }

    @Test
    fun `denylist category beats default deny for social hosts`() {
        val decision: NavigationPolicy.Decision = assertBlocked("https://instagram.com/p/1")
        assertEquals(NavigationPolicy.Category.DENYLIST_DOMAIN, decision.category)
    }

    @Test
    fun `unknown hosts get default-deny category`() {
        val decision: NavigationPolicy.Decision = assertBlocked("https://some-random-site-12345.example/")
        assertEquals(NavigationPolicy.Category.DEFAULT_DENY, decision.category)
    }

    @Test
    fun `blocks url-encoded social references`() {
        assertBlocked("https://example.com/%69nstagram/profile")
    }

    @Test
    fun `blocks mixed-case social hosts`() {
        assertBlocked("https://InStAgRaM.CoM/")
    }

    @Test
    fun `blocks trailing-dot social hosts`() {
        assertBlocked("https://instagram.com./")
    }

    @Test
    fun `blocks unicode homograph spoofing`() {
        // Cyrillic 'с' + 'lassroom.google.com' — punycode ≠ allowlisted host.
        assertBlocked("https://сlassroom.google.com/")
    }

    @Test
    fun `blocks social keywords in paths and queries`() {
        assertBlocked("https://example.com/instagram/profile")
        assertBlocked("https://example.com/social/facebook")
        assertBlocked("https://example.com/path/snapchat")
    }

    @Test
    fun `blocks nested redirect urls in query`() {
        val decision: NavigationPolicy.Decision = NavigationPolicy.decideRedirect(
            "https://www.google.com/",
            "https://classroom.google.com/?continue=https://twitter.com/x",
        )
        assertFalse(decision.allowed)
        assertEquals(NavigationPolicy.Category.REDIRECT, decision.category)
    }

    @Test
    fun `allows legitimate google auth continue redirects`() {
        val decision: NavigationPolicy.Decision = NavigationPolicy.decideRedirect(
            "https://accounts.google.com/",
            "https://classroom.google.com/?continue=https://classroom.google.com/u/0/h",
        )
        assertTrue(decision.allowed)
    }

    @Test
    fun `blocks redirect hops to disallowed hosts`() {
        val decision: NavigationPolicy.Decision = NavigationPolicy.decideRedirect(
            "https://www.google.com/",
            "https://instagram.com/",
        )
        assertFalse(decision.allowed)
    }

    @Test
    fun `popups and new tabs face the same policy`() {
        // The delegate routes onNewSession targets through decide(); verify
        // both outcomes at the policy level.
        assertAllowed("https://docs.google.com/document/d/1/edit")
        assertBlocked("https://twitter.com/intent/tweet")
    }

    @Test
    fun `external intents are never authorized`() {
        assertBlocked("intent://classroom.google.com/#Intent;scheme=https;end")
        assertBlocked("fb://profile/1")
        assertBlocked("whatsapp://send?text=hi")
        assertBlocked("market://details?id=com.example")
    }

    @Test
    fun `blocks ip based navigation`() {
        assertBlocked("https://142.250.72.14/")
        assertBlocked("https://2130706433/")
    }

    @Test
    fun `google forms auth and submission urls stay working`() {
        assertAllowed("https://accounts.google.com/ServiceLogin?continue=https://forms.google.com/")
        assertAllowed("https://forms.google.com/forms/d/e/ABC123/viewform")
        assertAllowed("https://docs.google.com/forms/d/e/ABC123/viewform")
        assertAllowed("https://drive.google.com/drive/folders/ABC123")
    }

    @Test
    fun `google device verification endpoint remains allowlisted`() {
        assertAllowed(
            "https://accounts.google.com/devicephoneverification/begin?flow=signin",
        )
    }

    @Test
    fun `allows google checkcookie login flow carrying checkedDomains`() {
        // Real post-sign-in shape (token truncated): Google's own login state
        // names other properties (checkedDomains=youtube). Must not trip the
        // social-keyword layer on the sign-in host.
        assertAllowed(
            "https://accounts.google.com/CheckCookie?continue=https://www.google.com/&hl=en&checkedDomains=youtube&pstMsg=1&flowName=GlifWebSignIn&chtml=LoginDoneHtml",
        )
    }

    @Test
    fun `keyword exemption never allows nested social redirects`() {
        // Open-redirect protection stays intact on the exempt host: a nested
        // social target is still blocked as REDIRECT.
        val decision: NavigationPolicy.Decision = NavigationPolicy.decideRedirect(
            "https://accounts.google.com/CheckCookie?continue=https://www.google.com/",
            "https://accounts.google.com/CheckCookie?continue=https://instagram.com/",
        )
        assertFalse(decision.allowed)
        assertEquals(NavigationPolicy.Category.REDIRECT, decision.category)
    }

    @Test
    fun `keyword layer still enforced outside the sign-in host`() {
        // The exemption is host-scoped: the same token elsewhere still blocks.
        val decision: NavigationPolicy.Decision = assertBlocked(
            "https://www.google.com/?checkedDomains=youtube",
        )
        assertEquals(NavigationPolicy.Category.KEYWORD, decision.category)
    }

    @Test
    fun `allows forms share-link slugs paths queries and fragments`() {
        assertAllowed("https://forms.gle/")
        assertAllowed("https://forms.gle/WtmToA8rBpUEM7yu7")
        assertAllowed("https://forms.gle/another-form-id")
        assertAllowed("https://forms.gle/another-form-id?usp=sharing")
        assertAllowed("https://forms.gle/another-form-id?entry.123456=value")
        assertAllowed("https://forms.gle/another-form-id?usp=header&embedded=true")
        assertAllowed("https://forms.gle/abc?usp=sharing")
        assertAllowed("https://forms.gle/abc?entry.123=value")
        assertAllowed("https://forms.gle/abc#section")
    }

    @Test
    fun `allows approved hosts regardless of case or trailing dot`() {
        assertAllowed("https://FORMS.GLE/AbC")
        assertAllowed("https://forms.gle./AbC?usp=sharing")
        assertAllowed("https://GOOGLE.COM/search?q=education")
        assertAllowed("https://google.com/search?q=education")
    }

    @Test
    fun `blocks spoofed and unapproved hosts with paths and queries`() {
        assertBlocked("https://google.com.attacker.example/")
        assertBlocked("https://google.com.attacker.example/path")
        assertBlocked("https://fakegoogle.com/")
        assertBlocked("https://unapproved.example/abc?x=1")
        assertBlocked("https://evilforms.gle/abc?x=1")
        assertBlocked("https://forms.gle.evil.com/abc?x=1")
    }
}
