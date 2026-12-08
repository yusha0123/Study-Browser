package com.studybrowser.secure.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exact-match and scoped-suffix semantics of the default-deny allowlist. */
class DomainAllowlistTest {

    @Test
    fun `approves the six educational entry points`() {
        assertTrue(DomainAllowlist.isAllowed("www.google.com"))
        assertTrue(DomainAllowlist.isAllowed("google.com"))
        assertTrue(DomainAllowlist.isAllowed("forms.google.com"))
        assertTrue(DomainAllowlist.isAllowed("classroom.google.com"))
        assertTrue(DomainAllowlist.isAllowed("drive.google.com"))
        assertTrue(DomainAllowlist.isAllowed("docs.google.com"))
        assertTrue(DomainAllowlist.isAllowed("meet.google.com"))
    }

    @Test
    fun `approves auth and static dependencies`() {
        assertTrue(DomainAllowlist.isAllowed("accounts.google.com"))
        assertTrue(DomainAllowlist.isAllowed("apis.google.com"))
        assertTrue(DomainAllowlist.isAllowed("ssl.gstatic.com"))
        assertTrue(DomainAllowlist.isAllowed("fonts.gstatic.com"))
    }

    @Test
    fun `allows scoped googleusercontent subdomains`() {
        assertTrue(DomainAllowlist.isAllowed("lh3.googleusercontent.com"))
        assertTrue(DomainAllowlist.isAllowed("lh6.googleusercontent.com"))
    }

    @Test
    fun `blocks lookalike domains that contain approved names`() {
        assertFalse(DomainAllowlist.isAllowed("google.com.instagram.com"))
        assertFalse(DomainAllowlist.isAllowed("google.com.fakewebsite.net"))
        assertFalse(DomainAllowlist.isAllowed("google-login-example.com"))
        assertFalse(DomainAllowlist.isAllowed("classroom.google.com.evil.com"))
        assertFalse(DomainAllowlist.isAllowed("evilgoogle.com"))
        assertFalse(DomainAllowlist.isAllowed("googIe.com"))
    }

    @Test
    fun `blocks unrelated google services`() {
        assertFalse(DomainAllowlist.isAllowed("mail.google.com"))
        assertFalse(DomainAllowlist.isAllowed("play.google.com"))
        assertFalse(DomainAllowlist.isAllowed("photos.google.com"))
        assertFalse(DomainAllowlist.isAllowed("translate.google.com"))
    }

    @Test
    fun `suffix rules never match bare suffixes or unrelated hosts`() {
        assertFalse(DomainAllowlist.isAllowed("googleusercontent.com"))
        assertFalse(DomainAllowlist.isAllowed("evilgoogleusercontent.com"))
        assertFalse(DomainAllowlist.isAllowed("googleusercontent.com.evil.com"))
        assertFalse(DomainAllowlist.isAllowed("com"))
        assertFalse(DomainAllowlist.isAllowed(""))
    }

    @Test
    fun `approves forms share-link shortener host only`() {
        assertTrue(DomainAllowlist.isAllowed("forms.gle"))
        assertFalse(DomainAllowlist.isAllowed("evilforms.gle"))
        assertFalse(DomainAllowlist.isAllowed("forms.gle.evil.com"))
    }
}
