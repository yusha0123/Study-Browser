package com.studybrowser.secure.security

/**
 * Redirect-chain enforcement.
 *
 * GeckoView reports each redirect hop through `onLoadRequest(isRedirect)`,
 * and every hop is decided independently by [NavigationPolicy]. This object
 * adds the extra checks that a single-URL decision cannot see:
 * - the redirect *target* must pass the full policy on its own;
 * - query parameters that smuggle a second URL (`?url=`, `?continue=`, …)
 *   are extracted and each embedded URL must pass the policy too.
 */
object RedirectValidator {

    /**
     * Query-parameter names commonly abused for open redirects / login
     * `continue` flows. Google legitimately uses `continue` during sign-in;
     * values pointing at allowlisted hosts pass, everything else blocks.
     */
    val NESTED_URL_PARAM_KEYS: Set<String> = setOf(
        "url", "u", "redirect", "redirect_to", "redirecturl", "redirect_url",
        "continue", "next", "target", "to", "r", "dest", "destination",
        "return", "return_to", "returnurl", "callback", "link",
    )

    fun validateRedirect(
        currentUrl: String,
        targetUrl: String,
    ): NavigationPolicy.Decision {
        val target: NavigationPolicy.Decision = NavigationPolicy.decide(targetUrl)
        if (!target.allowed) {
            return NavigationPolicy.Decision.block(
                "Blocked redirect to disallowed address. ${target.reason}",
                NavigationPolicy.Category.REDIRECT,
            )
        }
        val nested: String? = firstBlockedNestedUrl(targetUrl)
        if (nested != null) {
            return NavigationPolicy.Decision.block(
                "Blocked redirect carrying a disallowed nested address ($nested).",
                NavigationPolicy.Category.REDIRECT,
            )
        }
        return NavigationPolicy.Decision.allow(
            "Redirect approved (${describeHost(targetUrl)}).",
        )
    }

    /**
     * Returns the first embedded URL (raw value) that fails the policy, or
     * null when every embedded candidate passes / there is none.
     */
    fun firstBlockedNestedUrl(url: String): String? {
        for (candidate in extractNestedUrlCandidates(url)) {
            val decision: NavigationPolicy.Decision = NavigationPolicy.decide(candidate)
            if (!decision.allowed) return candidate
        }
        return null
    }

    /**
     * Extracts candidate nested URLs from query parameters: absolute
     * `http(s)://…` values, plus schemeless `host.tld[/path]` values for the
     * keys above (covers `?url=twitter.com/x` style open redirects).
     */
    fun extractNestedUrlCandidates(url: String): List<String> {
        val query: String = url.substringAfter('?', missingDelimiterValue = "")
        if (query.isEmpty()) return emptyList()
        val found = mutableListOf<String>()
        for (pair in query.split("&")) {
            if (pair.isEmpty()) continue
            val key: String = pair.substringBefore("=").trim().lowercase()
            if (!NESTED_URL_PARAM_KEYS.contains(key)) continue
            var value: String = pair.substringAfter("=", missingDelimiterValue = "")
            if (value.isEmpty()) continue
            value = SocialMediaBlocklist.percentDecode(value).trim()
            if (value.length > 2048) continue
            if (looksAbsolute(value)) {
                found.add(value)
            } else if (looksSchemelessUrl(value)) {
                found.add("https://$value")
            }
        }
        return found
    }

    private fun looksAbsolute(value: String): Boolean {
        val lower: String = value.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://") ||
            lower.startsWith("javascript:") || lower.startsWith("data:") ||
            lower.startsWith("file:") || lower.startsWith("intent:") ||
            lower.contains("://")
    }

    private fun looksSchemelessUrl(value: String): Boolean {
        if (value.any { it.isWhitespace() }) return false
        val hostPart: String = value.substringBefore("/")
        if (!hostPart.contains(".")) return false
        if (!hostPart.matches(Regex("^[A-Za-z0-9._-]+\\.[A-Za-z]{2,63}(:\\d+)?$"))) return false
        return true
    }

    private fun describeHost(url: String): String {
        val parsed: UrlValidator.Result = UrlValidator.parse(url)
        return if (parsed is UrlValidator.Result.Valid) parsed.host.ifEmpty { "internal" } else "unknown host"
    }
}
