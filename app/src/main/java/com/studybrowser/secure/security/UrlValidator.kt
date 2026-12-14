package com.studybrowser.secure.security

import java.net.IDN
import java.net.URI

/**
 * Strict URL parsing and hostname normalization.
 *
 * Pure Kotlin/JVM (only `java.net`): no Android dependencies, so this runs
 * unchanged in local unit tests. Fail-closed: any doubt returns [Invalid].
 */
object UrlValidator {

    const val ABOUT_BLANK: String = "about:blank"

    sealed interface Result {
        /**
         * Validated URL plus its normalized host, lowercased scheme, and
         * decoded path ([pathname]). Query and fragment are intentionally
         * NOT included: policy decisions never use them (see [NavigationPolicy]).
         */
        data class Valid(
            val url: String,
            val host: String,
            val scheme: String = "https",
            val path: String = "/",
        ) : Result

        /** [reason] is shown on the blocked page and written to the log. */
        data class Invalid(val reason: String) : Result
    }

    /**
     * Parses [rawInput] and enforces:
     * - non-empty, syntactically valid URI;
     * - scheme exactly `https` (`about:blank` is the single internal exception);
     * - no embedded credentials (`user:pass@host`);
     * - a normalizable hostname (lowercase, no trailing dot, IDN-safe,
     *   strict LDH labels);
     * - no IP-address hosts (IPv4, IPv6, decimal/hex integer forms);
     * - default port (443) only.
     *
     * Returns the normalized host plus the decoded [pathname] ([Result.Valid.path]).
     * Query and fragment are parsed by `java.net.URI` but never returned:
     * callers cannot make decisions on them by construction.
     */
    fun parse(rawInput: String): Result {
        val input: String = rawInput.trim()
        if (input.isEmpty()) {
            return Result.Invalid("Empty address")
        }
        if (input.equals(ABOUT_BLANK, ignoreCase = true)) {
            return Result.Valid(input, "", "about", "/")
        }
        val uri: URI = try {
            URI(input)
        } catch (e: Exception) {
            return Result.Invalid("Malformed URL")
        }
        val scheme: String = uri.scheme?.lowercase() ?: return Result.Invalid("URL has no scheme")
        if (scheme != "https") {
            return Result.Invalid("Only HTTPS is allowed (found '$scheme')")
        }
        if (uri.userInfo != null) {
            return Result.Invalid("Credentials embedded in URL are not allowed")
        }
        val rawHost: String = uri.host ?: return Result.Invalid("URL has no host")
        val host: String = normalizeHost(rawHost) ?: return Result.Invalid("Invalid hostname")
        if (isIpAddress(host)) {
            return Result.Invalid("IP-address navigation is not allowed")
        }
        val port: Int = uri.port
        if (port != -1 && port != 443) {
            return Result.Invalid("Non-default ports are not allowed")
        }
        val path: String = uri.path?.ifEmpty { "/" } ?: "/"
        return Result.Valid(input, host, scheme, path)
    }

    /**
     * Safe URL summary for diagnostics. Never includes path, query, fragment,
     * credentials, or malformed input, all of which may contain secrets.
     */
    fun safeLogUrl(rawUrl: String): String {
        val uri: URI = try {
            URI(rawUrl)
        } catch (_: Exception) {
            return "<redacted-url>"
        }
        val scheme: String = uri.scheme?.lowercase() ?: return "<redacted-url>"
        val host: String? = uri.host?.let(::normalizeHost)
        return if (host != null) "$scheme://$host" else "$scheme:<redacted>"
    }

    /**
     * Normalizes a hostname: lowercase, strips trailing dots (FQDN root),
     * converts internationalized names to punycode via [IDN.toASCII], and
     * enforces strict LDH (letters-digits-hyphen) labels. Returns null when
     * the hostname cannot be trusted.
     */
    fun normalizeHost(rawHost: String): String? {
        var host: String = rawHost.trim().lowercase()
        if (host.isEmpty() || host.length > 253) return null
        while (host.endsWith(".")) {
            host = host.dropLast(1)
        }
        if (host.isEmpty() || host.length > 253) return null
        if (host.any { c -> c.isWhitespace() || Character.isISOControl(c) }) return null
        if (host.contains("@") || host.contains("/") || host.contains(":") ||
            host.contains("?") || host.contains("#")
        ) {
            // ':' covers IPv6 literals; the rest must never survive URI parsing
            // into a host — their presence means something is wrong.
            return null
        }
        val ascii: String = try {
            IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES)
        } catch (e: IllegalArgumentException) {
            return null
        }
        val normalized: String = ascii.lowercase()
        if (normalized.isEmpty() || normalized.length > 253) return null
        val labels: List<String> = normalized.split(".")
        if (labels.size < 2 && normalized != "localhost") {
            // Single-label hosts (intranet names, `localhost`) are not part of
            // the educational allowlist; reject them here.
            return null
        }
        for (label in labels) {
            if (label.isEmpty() || label.length > 63) return null
            if (label.startsWith("-") || label.endsWith("-")) return null
            if (!label.all { c -> c.isLetterOrDigit() || c == '-' }) return null
        }
        return normalized
    }

    /**
     * Conservative IP-literal detection. Covers dotted IPv4, IPv6 (any ':'),
     * and the decimal/hex integer forms browsers accept (`https://2130706433/`).
     * DNS resolution is deliberately NOT used (no network, no DNS rebinding input).
     */
    fun isIpAddress(normalizedHost: String): Boolean {
        if (normalizedHost.contains(":")) return true
        if (normalizedHost.all { it.isDigit() }) return true
        val withoutPrefix: String = normalizedHost.removePrefix("0x").removePrefix("0X")
        if (withoutPrefix.length != normalizedHost.length &&
            withoutPrefix.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
        ) {
            return true
        }
        if (normalizedHost.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$"))) return true
        return false
    }
}
