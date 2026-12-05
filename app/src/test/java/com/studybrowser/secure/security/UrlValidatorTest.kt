package com.studybrowser.secure.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Structural URL validation: scheme, credentials, host shape, IP forms.
 * Policy outcomes (allow vs block) are covered in [NavigationPolicyTest].
 */
class UrlValidatorTest {

    @Test
    fun `parses a normal approved https url`() {
        val result = UrlValidator.parse("https://classroom.google.com/")
        assertTrue(result is UrlValidator.Result.Valid)
        result as UrlValidator.Result.Valid
        assertEquals("classroom.google.com", result.host)
    }

    @Test
    fun `lowercases mixed-case hostnames`() {
        val result = UrlValidator.parse("https://ClassRoom.Google.COM/")
        assertTrue(result is UrlValidator.Result.Valid)
        assertEquals("classroom.google.com", (result as UrlValidator.Result.Valid).host)
    }

    @Test
    fun `strips trailing dot from hostnames`() {
        val result = UrlValidator.parse("https://docs.google.com./edit")
        assertTrue(result is UrlValidator.Result.Valid)
        assertEquals("docs.google.com", (result as UrlValidator.Result.Valid).host)
    }

    @Test
    fun `rejects javascript scheme`() {
        assertTrue(UrlValidator.parse("javascript:alert(1)") is UrlValidator.Result.Invalid)
    }

    @Test
    fun `rejects file scheme`() {
        assertTrue(UrlValidator.parse("file:///etc/passwd") is UrlValidator.Result.Invalid)
    }

    @Test
    fun `rejects intent scheme`() {
        assertTrue(UrlValidator.parse("intent://example.com/#Intent;scheme=https;end") is UrlValidator.Result.Invalid)
    }

    @Test
    fun `rejects data scheme`() {
        assertTrue(UrlValidator.parse("data:text/html,<h1>hi</h1>") is UrlValidator.Result.Invalid)
    }

    @Test
    fun `rejects plain http`() {
        val result = UrlValidator.parse("http://classroom.google.com/")
        assertTrue(result is UrlValidator.Result.Invalid)
    }

    @Test
    fun `rejects embedded credentials`() {
        assertTrue(
            UrlValidator.parse("https://user:pass@classroom.google.com/") is UrlValidator.Result.Invalid,
        )
    }

    @Test
    fun `rejects userinfo without password`() {
        assertTrue(
            UrlValidator.parse("https://user@classroom.google.com/") is UrlValidator.Result.Invalid,
        )
    }

    @Test
    fun `rejects ipv4 hosts`() {
        assertTrue(UrlValidator.parse("https://142.250.1.1/") is UrlValidator.Result.Invalid)
    }

    @Test
    fun `rejects decimal integer ip form`() {
        assertTrue(UrlValidator.parse("https://2130706433/") is UrlValidator.Result.Invalid)
    }

    @Test
    fun `rejects non-default ports`() {
        assertTrue(UrlValidator.parse("https://www.google.com:8443/") is UrlValidator.Result.Invalid)
    }

    @Test
    fun `allows explicit default port`() {
        val result = UrlValidator.parse("https://www.google.com:443/search?q=x")
        assertTrue(result is UrlValidator.Result.Valid)
    }

    @Test
    fun `rejects malformed urls`() {
        assertTrue(UrlValidator.parse("https://[::1") is UrlValidator.Result.Invalid)
        assertTrue(UrlValidator.parse("::::") is UrlValidator.Result.Invalid)
        assertTrue(UrlValidator.parse("") is UrlValidator.Result.Invalid)
        assertTrue(UrlValidator.parse("   ") is UrlValidator.Result.Invalid)
    }

    @Test
    fun `rejects single-label hosts`() {
        assertTrue(UrlValidator.parse("https://intranet/") is UrlValidator.Result.Invalid)
    }

    @Test
    fun `about blank is valid internal page`() {
        val result = UrlValidator.parse("about:blank")
        assertTrue(result is UrlValidator.Result.Valid)
    }

    @Test
    fun `normalizeHost handles idn homograph without crashing`() {
        // Cyrillic 'с' (U+0441) in place of Latin 'c'. Must normalize to
        // punycode — which will NOT equal the allowlisted ASCII host.
        val normalized = UrlValidator.normalizeHost("сlassroom.google.com")
        assertTrue(normalized == null || normalized != "classroom.google.com")
    }

    @Test
    fun `isIpAddress covers literal forms`() {
        assertTrue(UrlValidator.isIpAddress("8.8.8.8"))
        assertTrue(UrlValidator.isIpAddress("0x7f000001"))
        assertTrue(UrlValidator.isIpAddress("12345"))
        assertTrue(UrlValidator.isIpAddress("::1"))
        assertFalse(UrlValidator.isIpAddress("classroom.google.com"))
        assertFalse(UrlValidator.isIpAddress("google.com"))
    }

    @Test
    fun `normalizeHost rejects bad labels`() {
        assertNull(UrlValidator.normalizeHost("-bad-.com"))
        assertNull(UrlValidator.normalizeHost("under_score.com"))
        assertNull(UrlValidator.normalizeHost(""))
        assertNull(UrlValidator.normalizeHost("a".repeat(300)))
    }
}
