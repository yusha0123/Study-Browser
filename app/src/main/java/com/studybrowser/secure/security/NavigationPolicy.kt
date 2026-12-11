package com.studybrowser.secure.security

/**
 * Central navigation policy: every navigation — main frame, redirect,
 * sub-frame, popup, download, session creation — is decided here.
 *
 * Decision order (fail-closed at every step):
 * 1. Structural validation ([UrlValidator]): HTTPS only, sane hostname.
 * 2. Explicit social-media host denylist ([SocialMediaBlocklist]).
 * 3. Google-auth transition: recognised Google-owned authentication /
 *    landing hosts ([GoogleAuthHosts]) pass here even though they are not
 *    part of the education allowlist. The keyword layer is also skipped on
 *    those hosts — Google's own sign-in query strings legitimately name
 *    other Google properties (e.g. `checkedDomains=youtube`,
 *    `flowName=GlifWebSignIn`) and blocking them breaks login.
 * 4. Social-media keyword layer ([SocialMediaBlocklist]) — applies to every
 *    other host.
 * 5. Default-deny allowlist ([DomainAllowlist]).
 *
 * The keyword layer can only *add* blocks; it can never allow something the
 * allowlist denies. Open-redirect safety is enforced separately in
 * [RedirectValidator] (which calls back into [decide] on every nested URL).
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

        /**
         * Navigation targets a Google-owned authentication / landing host
         * (`accounts.google.com`, `login.google.com`, `gds.google.com`, …
         * — see [GoogleAuthHosts]). These are not part of the education
         * allowlist but are transient Google sign-in infrastructure and
         * must be permitted for Google login to complete.
         */
        GOOGLE_AUTH_TRANSITION,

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
            fun allow(reason: String, category: Category = Category.ALLOWED): Decision =
                Decision(true, reason, category)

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

        // The keyword scan is skipped for recognised Google auth hosts:
        // Google's own sign-in query strings legitimately name other Google
        // properties (e.g. `checkedDomains=youtube`,
        // `flowName=GlifWebSignIn`), and blocking those tokens breaks
        // login without adding security — every nested URL is still
        // re-validated by [RedirectValidator].
        val isAuthHost: Boolean = GoogleAuthHosts.isGoogleAuthHost(host)
        if (!isAuthHost) {
            val keyword: String? = SocialMediaBlocklist.findKeywordInUrl(parsed.url)
            if (keyword != null) {
                return Decision.block(
                    "Blocked: address references '$keyword'.",
                    Category.KEYWORD,
                )
            }
        }

        if (DomainAllowlist.isAllowed(host)) {
            return Decision.allow("Approved educational service ($host).")
        }

        // Google-owned authentication / landing infrastructure that is not
        // in the education allowlist is still allowed to be visited: these
        // hosts are transient Google sign-in infrastructure and blocking
        // them breaks login. Everything else is default-deny.
        if (isAuthHost) {
            return Decision.allow(
                "Google authentication host ($host).",
                Category.GOOGLE_AUTH_TRANSITION,
            )
        }

        return Decision.block(
            "Blocked: '$host' is not an approved educational service.",
            Category.DEFAULT_DENY,
        )
    }

    /**
     * Decides a redirect hop from [currentUrl] to [targetUrl].
     * Both ends are validated independently; nested URLs smuggled inside the
     * target's query parameters are inspected as well.
     */
    fun decideRedirect(currentUrl: String, targetUrl: String): Decision =
        RedirectValidator.validateRedirect(currentUrl, targetUrl)
}
