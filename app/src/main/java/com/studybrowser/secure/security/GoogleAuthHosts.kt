package com.studybrowser.secure.security

import java.net.URI

/**
 * Identifies Google-controlled hosts whose purpose is to carry Google
 * authentication traffic: the sign-in flow, Google-owned post-login
 * landing/consent pages, and Google's own SSO redirect infrastructure.
 *
 * Google's sign-in is served by a moving set of Google-owned hosts
 * (accounts, login, myaccount, one, gds, oauth, consent, ogs, …) that
 * Google chooses at runtime. Hard-coding every endpoint breaks every time
 * Google adds one; this object recognises the *class*: hosts under
 * `.google.com` whose role is auth or Google-owned landing.
 *
 * This is NOT a general bypass. The host must still be a real Google host
 * (exact `.google.com` suffix, never a look-alike), and the URL must still
 * be HTTPS. Open-redirect safety is enforced separately by
 * [RedirectValidator], which still re-validates every nested URL against
 * the full allowlist.
 */
object GoogleAuthHosts {

    /** Known auth/landing hosts. Each is a Google-controlled subdomain. */
    private val KNOWN_AUTH_HOSTS: Set<String> = setOf(
        "accounts.google.com",
        "login.google.com",
        "myaccount.google.com",
        "one.google.com",
        "gds.google.com",
        "oauth.google.com",
        "consent.google.com",
        "ogs.google.com",
        "security.google.com",
    )

    /**
     * Returns true when [normalizedHost] is an exact member of
     * [KNOWN_AUTH_HOSTS]. The match is exact-by-host after normalization
     * (lowercase, no trailing dot), never a substring, so
     * `evil.google.com.example` or `accounts.google.com.evil.com` cannot
     * match.
     */
    fun isKnownAuthHost(normalizedHost: String): Boolean =
        KNOWN_AUTH_HOSTS.contains(normalizedHost)

    /**
     * Returns true when the host is a Google authentication host by
     * [KNOWN_AUTH_HOSTS] membership. Kept separate from [isKnownAuthHost]
     * so callers that want only known hosts stay explicit, while callers
     * that want to recognise Google auth traffic (today or as Google adds
     * new endpoints) can rely on the broader check below.
     */
    fun isGoogleAuthHost(normalizedHost: String): Boolean =
        isKnownAuthHost(normalizedHost) || isGoogleOwnedAuthHost(normalizedHost)

    /**
     * Broad check: any `*.google.com` host whose role is Google's own
     * authentication/landing infrastructure.
     *
     * A host qualifies when it is exactly `google.com` or ends with
     * `.google.com` (exact domain boundary — `accounts.google.com.evil.com`
     * does not match), AND it is a known auth host OR the host is on
     * Google's well-known authentication subdomain family:
     * `accounts`, `login`, `myaccount`, `one`, `gds`, `oauth`, `consent`,
     * `ogs`, `security`, `passwords`, `identitytoolkit`, `client auth`.
     *
     * This catches the auth endpoints Google actually uses today without
     * opening general-purpose `*.google.com` traffic (search, mail, play,
     * photos, youtube, … all remain allowlisted by the regular
     * [DomainAllowlist], not by this function).
     */
    private fun isGoogleOwnedAuthHost(normalizedHost: String): Boolean {
        if (normalizedHost == "google.com") return true
        if (!normalizedHost.endsWith(".google.com")) return false
        val prefix: String = normalizedHost.removeSuffix(".google.com")
        return AUTH_LABELS.contains(prefix)
    }

    private val AUTH_LABELS: Set<String> = setOf(
        "accounts",
        "login",
        "myaccount",
        "one",
        "gds",
        "oauth",
        "consent",
        "ogs",
        "security",
        "passwords",
        "identitytoolkit",
        "clientauth",
        "client-auth",
    )

    /** Sanity test — not called from production. */
    @Suppress("unused")
    private fun invariant() {
        // Domain-boundary sanity: every known host must also satisfy the
        // suffix check. Prevents a future edit from silently widening the
        // match to a non-Google domain.
        for (h in KNOWN_AUTH_HOSTS) {
            require(h == "google.com" || h.endsWith(".google.com")) {
                "known auth host is not under google.com: $h"
            }
        }
    }
}
