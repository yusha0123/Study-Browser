package com.studybrowser.secure.security

import java.net.URLEncoder

/**
 * Address-bar interpretation: URL vs. search query.
 *
 * - Input that parses as an explicit URL keeps its scheme, so
 *   `http://…` is rejected downstream as non-HTTPS (HTTPS-only policy;
 *   the browser never silently "upgrades" an explicit scheme choice…
 *   except bare hostnames, see below).
 * - A bare hostname without a scheme (`classroom.google.com/foo`) is
 *   interpreted as `https://…` — standard address-bar behavior.
 * - Anything else (spaces, plain words) becomes a Google Search URL.
 *   Search queries are NEVER sent anywhere except `www.google.com/search`.
 */
object SearchHelper {

    const val SEARCH_BASE: String = "https://www.google.com/search?q="

    /**
     * Converts raw address-bar text into the URL the browser should attempt.
     * The result still passes through [NavigationPolicy] — this only
     * interprets intent, it never authorizes.
     */
    fun toNavigationUrl(rawInput: String): String {
        val input: String = rawInput.trim()
        if (input.isEmpty()) return HOME_URL
        if (looksLikeExplicitUrl(input)) return input
        if (looksLikeBareHost(input)) return "https://$input"
        return SEARCH_BASE + urlEncode(input)
    }

    /** True when the input already carries a scheme (`scheme:…`). */
    fun looksLikeExplicitUrl(input: String): Boolean {
        val trimmed: String = input.trim()
        if (trimmed.any { it.isWhitespace() }) return false
        return trimmed.matches(Regex("^[A-Za-z][A-Za-z0-9+.-]*:.*"))
    }

    /**
     * True for `host.tld[/path…]` without a scheme and without spaces.
     * `user@host` and `host:port` forms are excluded so credentials and
     * port tricks fall through to search (and can never become navigation).
     */
    fun looksLikeBareHost(input: String): Boolean {
        val trimmed: String = input.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
        if (trimmed.contains("@")) return false
        val hostPart: String = trimmed.substringBefore("/")
        if (!hostPart.contains(".")) return false
        if (hostPart.contains(":")) return false
        if (!hostPart.matches(Regex("^[A-Za-z0-9._-]+\\.[A-Za-z]{2,63}([/?#].*)?$", RegexOption.DOT_MATCHES_ALL))) {
            // Allow paths after the host: re-check with path included.
            if (!trimmed.matches(Regex("^[A-Za-z0-9._-]+\\.[A-Za-z]{2,63}(/[^\\s]*)?$"))) return false
        }
        return true
    }

    fun buildSearchUrl(query: String): String = SEARCH_BASE + urlEncode(query.trim())

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    companion object {
        /** Start page: Google Search over HTTPS (allowlisted). */
        const val HOME_URL: String = "https://www.google.com/"
    }
}
