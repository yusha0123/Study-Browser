package com.studybrowser.secure.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Explicit social-media host recognition and keyword-layer behavior. */
class SocialMediaBlocklistTest {

    @Test
    fun `recognizes every platform from the required list`() {
        val samples: Map<String, String> = mapOf(
            "Facebook" to "facebook.com",
            "Instagram" to "instagram.com",
            "Threads" to "threads.net",
            "X" to "x.com",
            "Twitter" to "twitter.com",
            "Snapchat" to "snapchat.com",
            "Telegram" to "telegram.org",
            "WhatsApp" to "whatsapp.com",
            "TikTok" to "tiktok.com",
            "Reddit" to "reddit.com",
            "Pinterest" to "pinterest.com",
            "Discord" to "discord.com",
            "Tumblr" to "tumblr.com",
            "LinkedIn" to "linkedin.com",
            "Mastodon" to "mastodon.social",
            "Bluesky" to "bsky.app",
            "Twitch" to "twitch.tv",
            "YouTube" to "youtube.com",
            "Vimeo" to "vimeo.com",
            "Likee" to "likee.video",
            "WeChat" to "wechat.com",
            "QQ" to "qq.com",
            "VK" to "vk.com",
            "ShareChat" to "sharechat.com",
            "Moj" to "mojapp.in",
            "Josh" to "myjosh.in",
            "Koo" to "kooapp.com",
            "Clubhouse" to "clubhouse.com",
        )
        for ((platform, host) in samples) {
            assertEquals("host $host", platform, SocialMediaBlocklist.matchHost(host))
        }
    }

    @Test
    fun `matches subdomains of blocked hosts`() {
        assertEquals("Facebook", SocialMediaBlocklist.matchHost("m.facebook.com"))
        assertEquals("Instagram", SocialMediaBlocklist.matchHost("www.instagram.com"))
        assertEquals("Twitter", SocialMediaBlocklist.matchHost("mobile.twitter.com"))
        assertEquals("YouTube", SocialMediaBlocklist.matchHost("m.youtube.com"))
    }

    @Test
    fun `covers shorteners and cdn hosts`() {
        assertNotNull(SocialMediaBlocklist.matchHost("t.co"))
        assertNotNull(SocialMediaBlocklist.matchHost("youtu.be"))
        assertNotNull(SocialMediaBlocklist.matchHost("wa.me"))
        assertNotNull(SocialMediaBlocklist.matchHost("t.me"))
        assertNotNull(SocialMediaBlocklist.matchHost("twimg.com"))
        assertNotNull(SocialMediaBlocklist.matchHost("googlevideo.com"))
    }

    @Test
    fun `does not flag approved educational hosts`() {
        assertNull(SocialMediaBlocklist.matchHost("classroom.google.com"))
        assertNull(SocialMediaBlocklist.matchHost("docs.google.com"))
        assertNull(SocialMediaBlocklist.matchHost("accounts.google.com"))
        assertNull(SocialMediaBlocklist.matchHost("lh3.googleusercontent.com"))
    }

    @Test
    fun `keyword layer catches platform names in paths and queries`() {
        assertEquals(
            "instagram",
            SocialMediaBlocklist.findKeywordInUrl("https://example.com/instagram/profile"),
        )
        assertEquals(
            "facebook",
            SocialMediaBlocklist.findKeywordInUrl("https://example.com/social/facebook"),
        )
        assertEquals(
            "twitter",
            SocialMediaBlocklist.findKeywordInUrl("https://example.com/redirect?url=twitter.com/x"),
        )
        assertEquals(
            "snapchat",
            SocialMediaBlocklist.findKeywordInUrl("https://example.com/path/snapchat"),
        )
    }

    @Test
    fun `keyword layer is case-insensitive`() {
        assertEquals(
            "tiktok",
            SocialMediaBlocklist.findKeywordInUrl("https://example.com/TikTok/feed"),
        )
    }

    @Test
    fun `keyword layer decodes single and double encoded urls`() {
        // %69 = 'i' → instagram
        assertEquals(
            "instagram",
            SocialMediaBlocklist.findKeywordInUrl("https://example.com/%69nstagram/x"),
        )
        // %2569 decodes to %69 then to 'i' → instagram
        assertEquals(
            "instagram",
            SocialMediaBlocklist.findKeywordInUrl("https://example.com/%2569nstagram/x"),
        )
    }

    @Test
    fun `keyword matching is boundary-aware`() {
        // 'exchange', 'snapdragon' must NOT match 'x' / 'snap'.
        assertNull(SocialMediaBlocklist.findKeywordInUrl("https://www.google.com/search?q=exchange+rates"))
        assertNull(SocialMediaBlocklist.findKeywordInUrl("https://www.google.com/search?q=snapdragon"))
        assertNull(SocialMediaBlocklist.findKeywordInUrl("https://www.google.com/search?q=classroom"))
    }

    @Test
    fun `short identifiers only enforced at host level`() {
        // A lone 'x' or 'qq' token in a path must not nuke the page.
        assertNull(SocialMediaBlocklist.findKeywordInUrl("https://www.google.com/search?q=x+ray+model"))
        // …while the hosts themselves are still blocked.
        assertTrue(SocialMediaBlocklist.isBlockedHost("x.com"))
        assertTrue(SocialMediaBlocklist.isBlockedHost("qq.com"))
    }
}
