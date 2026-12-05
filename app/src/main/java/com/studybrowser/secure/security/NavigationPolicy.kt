package com.studybrowser.secure.security

/**
 * Central navigation policy: every navigation — main frame, redirect,
 * sub-frame, popup, download, session creation — is decided here.
 *
 * Decision order (fail-closed at every step):
 * 1. Structural validation ([UrlValidator]): HTTPS only, sane hostname.
 * 2. Explicit social-media host denylist ([SocialMediaBlocklist]).
 * 3. Social-media keyword layer ([SocialMediaBlocklist]).
 * 4. Default-deny allowlist ([DomainAllowlist]).
 *
 * The keyword layer can only *add* blocks; it can never allow something the
 * allowlist denies.
 */
object NavigationPolicy {

    const val LOG_TAG: String = "StudyBrowserPolicy"

    enum class Category {
        /** Navigation targets an approved educational host. */
        ALLOWED,

        /** Malformed URL, non-HTTPS scheme, IP host, credentials, bad port… */
        INVALID_URL,

        /** Host is a known social-media domain (exact or subdomain). */
        DENYLIST_DOMAIN,

        /** Social-media identifier found in host/path/query tokens. */
        KEYWORD,

        /** Well-formed but not on the allowlist. The common case. */
        DEFAULT_DENY,

        /** Redirect target (or a nested URL it carries) failed validation. */
        REDIRECT,
    }

    data class Decision(
        val allowed: Boolean,
        val reason: String,
        val category: Category,
    ) {
        companion object {
            fun allow(reason: String): Decision =
                Decision(true, reason, Category.ALLOWED)

            fun block(reason: String, category: Category): Decision =
                Decision(false, reason, category)
        }
    }

    /**
     * Decides a single URL. Pure function of the URL string: deterministic,
     * side-effect free, fully unit-testable.
     */
    fun decide(rawUrl: String): Decision {
        if (rawUrl.isBlank()) {
            return Decision.block("Empty address.", Category.INVALID_URL)
        }
        val parsed: UrlValidator.Result = UrlValidator.parse(rawUrl)
        if (parsed is UrlValidator.Result.Invalid) {
            return Decision.block(parsed.reason + ".", Category.INVALID_URL)
        }
        parsed as UrlValidator.Result.Valid
        if (parsed.url.equals(UrlValidator.ABOUT_BLANK, ignoreCase = true)) {
            return Decision.allow("Internal blank page.")
        }
        val host: String = parsed.host

        val platform: String? = SocialMediaBlocklist.matchHost(host)
        if (platform != null) {
            return Decision.block(
                "Blocked: $platform is a social-media platform.",
                Category.DENYLIST_DOMAIN,
            )
        }

        val keyword: String? = SocialMediaBlocklist.findKeywordInUrl(parsed.url)
        if (keyword != null) {
            return Decision.block(
                "Blocked: address references '$keyword'.",
                Category.KEYWORD,
            )
        }

        if (!DomainAllowlist.isAllowed(host)) {
            return Decision.block(
                "Blocked: '$host' is not an approved educational service.",
                Category.DEFAULT_DENY,
            )
        }
        return Decision.allow("Approved educational service ($host).")
    }

    /**
     * Decides a redirect hop from [currentUrl] to [targetUrl].
     * Both ends are validated independently; nested URLs smuggled inside the
     * target's query parameters are inspected as well.
     */
    fun decideRedirect(currentUrl: String, targetUrl: String): Decision =
        RedirectValidator.validateRedirect(currentUrl, targetUrl)
}
