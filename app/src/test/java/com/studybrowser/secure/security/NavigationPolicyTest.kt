package com.studybrowser.secure.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

/**
 * Phase 3 acceptance table for the structured policy engine.
 *
 * Decisions use scheme/host/port/path only. Query and fragment never affect
 * the verdict: the paired assertions below (same URL with and without a
 * social keyword in `?q=`) must agree.
 */
class NavigationPolicyTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun loadRules() {
            PolicyEngine.loadFromRepoAssetsForTests()
        }
    }

    private fun allow(url: String, type: NavigationPolicy.RequestType = NavigationPolicy.RequestType.TOP) {
        val d: NavigationPolicy.Decision = NavigationPolicy.decide(url, type)
        assertTrue("expected ALLOW for $url but got ${d.category} (rule=${d.ruleId}): ${d.reason}", d.allowed)
        assertEquals(NavigationPolicy.Category.ALLOWED, d.category)
    }

    private fun block(url: String, type: NavigationPolicy.RequestType = NavigationPolicy.RequestType.TOP): NavigationPolicy.Decision {
        val d: NavigationPolicy.Decision = NavigationPolicy.decide(url, type)
        assertFalse("expected BLOCK for $url but it was allowed (rule=${d.ruleId})", d.allowed)
        return d
    }

    // -- Phase 3 required table ----------------------------------------------

    @Test
    fun `instagram host is blocked`() {
        val d = block("https://www.instagram.com")
        assertEquals(NavigationPolicy.Category.BLOCKED, d.category)
        assertEquals("block-social-instagram", d.ruleId)
    }

    @Test
    fun `search query keywords never block`() {
        allow("https://www.google.com/search?q=instagram")
        allow("https://www.google.com/search?q=instagram.com")
        allow("https://www.google.com/search?q=tiktok+youtube+facebook")
    }

    @Test
    fun `setsid with long token and continue passes`() {
        val token: String = "ABCaBcDeFgHiJkLmNoPqRsTuVwXyZ0123456789-_".repeat(12) +
            "%2Babc%2Bdef/ghi+jkl%2BMNO"
        val url = "https://accounts.google.co.in/accounts/SetSID?ssdc=1&sidt=$token" +
            "&continue=https://www.google.com/?pli%3D1"
        allow(url)
    }

    @Test
    fun `continue param to social is not judged`() {
        // The ServiceLogin URL itself is allowed; the nested instagram target
        // is judged only when the browser actually navigates to it.
        allow("https://accounts.google.com/ServiceLogin?continue=https://www.instagram.com")
        val later = block("https://www.instagram.com/")
        assertEquals(NavigationPolicy.Category.BLOCKED, later.category)
    }

    @Test
    fun `spoofed and lookalike hosts blocked`() {
        block("https://accounts.google.com.evil.com/")
        block("https://evilgoogle.com/")
        block("https://accounts.google.com@evil.com/")
        block("https://google.com.attacker.example/")
        block("https://drive-google.com/")
    }

    @Test
    fun `host normalization allows case and trailing dot`() {
        allow("https://ACCOUNTS.GOOGLE.COM./")
        allow("https://WWW.GOOGLE.COM/search?q=x")
    }

    @Test
    fun `open redirect and proxy paths blocked on allowed hosts`() {
        val d1 = block("https://www.google.com/url?q=https://instagram.com")
        assertEquals("block-openredirect-google-url", d1.ruleId)
        val d2 = block("https://translate.google.com/translate?u=https://instagram.com")
        assertEquals("block-proxy-translate", d2.ruleId)
        block("https://webcache.googleusercontent.com/search?q=cache:example")
        val d3 = block("https://docs.google.com/viewer?url=https://example.com/x.pdf")
        assertEquals("block-proxy-docs-viewer", d3.ruleId)
        block("https://www.google.com/amp/s/example.com/article")
    }

    @Test
    fun `non-tls schemes blocked`() {
        block("http://classroom.google.com/")
        block("javascript:alert(1)")
        block("data:text/html,<h1>hi</h1>")
        block("file:///etc/passwd")
        block("intent://example.com/#Intent;scheme=https;end")
        block("blob:https://docs.google.com/uuid")
    }

    @Test
    fun `idn homograph blocked`() {
        // Cyrillic 'с' — punycode form matches no rule.
        block("https://сlassroom.google.com/")
    }

    @Test
    fun `product hosts allowed`() {
        allow("https://classroom.google.com/")
        allow("https://meet.google.com/abc-defg-hij")
        allow("https://docs.google.com/forms/d/e/ABC123/viewform")
        allow("https://drive.google.com/drive/folders/ABC123")
        allow("https://forms.gle/WtmToA8rBpUEM7yu7")
        allow("https://calendar.google.com/")
    }

    @Test
    fun `long query gets same verdict as short`() {
        val short: NavigationPolicy.Decision =
            NavigationPolicy.decide("https://www.google.com/search?q=photosynthesis")
        val long: NavigationPolicy.Decision = NavigationPolicy.decide(
            "https://www.google.com/search?q=" + "photosynthesis".repeat(300),
        )
        assertTrue("short search must pass", short.allowed)
        assertTrue("3000+ char query must match the short verdict, got ${long.category}", long.allowed)
        assertEquals(short.category, long.category)
    }

    @Test
    fun `redirect chain to google allowed, ending on social blocked`() {
        var r: NavigationPolicy.Decision = NavigationPolicy.decideRedirect(
            "https://accounts.google.co.in/SetSID",
            "https://accounts.youtube.com/SetSID",
        )
        assertTrue("accounts.youtube.com hop must pass, got ${r.category}: ${r.reason}", r.allowed)
        r = NavigationPolicy.decideRedirect(
            "https://accounts.youtube.com/SetSID",
            "https://www.google.com/?pli=1",
        )
        assertTrue("www.google.com landing must pass, got ${r.category}: ${r.reason}", r.allowed)
        r = NavigationPolicy.decideRedirect(
            "https://www.google.com/",
            "https://www.instagram.com/",
        )
        assertFalse("final hop to instagram must block", r.allowed)
        assertEquals(NavigationPolicy.Category.REDIRECT, r.category)
    }

    // -- structural guarantees -------------------------------------------------

    @Test
    fun `query never changes the verdict`() {
        val base: NavigationPolicy.Decision =
            NavigationPolicy.decide("https://classroom.google.com/u/0/h")
        val withKeyword: NavigationPolicy.Decision = NavigationPolicy.decide(
            "https://classroom.google.com/u/0/h?param=facebook&next=youtube",
        )
        assertEquals(base.allowed, withKeyword.allowed)
        assertEquals(base.category, withKeyword.category)
    }

    @Test
    fun `path boundary enforced on search top-level`() {
        // /search and below pass; unrelated www.google paths do not (top-level).
        allow("https://www.google.com/search")
        allow("https://www.google.com/search?q=x&oq=y")
        block("https://www.google.com/maps")
        block("https://www.google.com/searchfoo")
    }

    @Test
    fun `infra hosts are subresource-only`() {
        // Page subloads needed to render pass…
        allow("https://apis.google.com/js/client.js", NavigationPolicy.RequestType.SUB)
        allow("https://ssl.gstatic.com/classroom/x.js", NavigationPolicy.RequestType.SUB)
        allow("https://fonts.googleapis.com/css?family=Roboto", NavigationPolicy.RequestType.SUB)
        allow("https://lh3.googleusercontent.com/avatar/photo.jpg", NavigationPolicy.RequestType.SUB)
        allow("https://content.googleapis.com/drive/v3/files", NavigationPolicy.RequestType.SUB)
        // …while direct top-level navigation to pure infra stays strict.
        block("https://apis.google.com/js/client.js")
        block("https://ssl.gstatic.com/classroom/x.js")
    }

    @Test
    fun `play log beacon allowed as subresource only`() {
        allow("https://play.google.com/log?format=json", NavigationPolicy.RequestType.SUB)
        block("https://play.google.com/log?format=json")
        block("https://play.google.com/store")
    }

    @Test
    fun `cctld accounts hosts allowed`() {
        allow("https://accounts.google.co.in/ServiceLogin")
        allow("https://accounts.google.co.uk/ServiceLogin")
        allow("https://www.google.co.in/search?q=photosynthesis")
        allow("https://www.google.co.in/?pli=1")
    }

    @Test
    fun `social subdomains and shorteners blocked`() {
        block("https://m.facebook.com/")
        block("https://t.co/abc")
        block("https://google.com.instagram.com/")
        block("https://instagram.com.evil.example/")
    }

    @Test
    fun `unapproved google services blocked`() {
        block("https://mail.google.com/")
        block("https://photos.google.com/")
        block("https://sites.google.com/site/example")
    }

    @Test
    fun `accounts youtube is auth infrastructure and youtube is allowed`() {
        // accounts.youtube.com serves Google's SetSID/CheckConnection frames,
        // and YouTube itself is now an approved service.
        allow("https://accounts.youtube.com/SetSID")
        allow("https://www.youtube.com/")
        allow("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        allow("https://m.youtube.com/")
        allow("https://youtu.be/dQw4w9WgXcQ")
        allow("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ")
        // Video CDN/API hosts serve playback subresources.
        allow("https://r1---sn-example.googlevideo.com/videoplayback", NavigationPolicy.RequestType.SUB)
        allow("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", NavigationPolicy.RequestType.SUB)
    }
}
