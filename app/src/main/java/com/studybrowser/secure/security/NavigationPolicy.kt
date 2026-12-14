package com.studybrowser.secure.security

/**
 * Central navigation policy: every navigation — main frame, redirect,
 * sub-frame, popup, download, session creation — is decided here.
 *
 * Decisions come from [PolicyEngine], which evaluates the single JSON rules
 * file (`assets/policy_rules.json`) against the structured URL only:
 * scheme, host (normalized: lowercased, trailing dot removed, IDN to
 * punycode), port, and pathname. Query and fragment are NEVER used for
 * allow/block decisions — they are unrepresentable past [UrlValidator], so
 * `?q=instagram` cannot block search and `continue=<social>` cannot allow
 * anything. A `continue` target is judged only when the browser actually
 * navigates to it.
 *
 * Decision order (fail-closed at every step):
 * 1. Internal schemes (`about:blank`, `moz-extension:`, `resource:` — listed explicitly).
 * 2. Structural validation ([UrlValidator]): HTTPS only, no userinfo, sane
 *    hostname, no IP hosts, default port only.
 * 3. Explicit block rules (social-media hosts, open-redirect/proxy paths) —
 *    first match wins.
 * 4. Explicit allow rules (product, auth, search, infra) — first match wins.
 * 5. Default deny.
 */
object NavigationPolicy {

    const val LOG_TAG: String = "StudyBrowserPolicy"

    enum class Category {
        /** Navigation targets an approved host/path for this request type. */
        ALLOWED,

        /** Malformed URL, non-HTTPS scheme, userinfo, IP host, bad port… */
        INVALID_URL,

        /** An explicit block rule matched (social host, open-redirect/proxy path). */
        BLOCKED,

        /** Well-formed but no rule allows it. The common case. */
        DEFAULT_DENY,

        /** Redirect target failed the policy (re-run hop by hop, target only). */
        REDIRECT,
    }

    /** Top-level (main frame, redirect hop, popup) vs subload (iframe, script, XHR, font, image). */
    enum class RequestType { TOP, SUB }

    data class Decision(
        val allowed: Boolean,
        val reason: String,
        val category: Category,
        val ruleId: String? = null,
    ) {
        companion object {
            fun allow(reason: String, category: Category = Category.ALLOWED, ruleId: String? = null): Decision =
                Decision(true, reason, category, ruleId)

            fun block(reason: String, category: Category, ruleId: String? = null): Decision =
                Decision(false, reason, category, ruleId)
        }
    }

    /**
     * Decides a single URL. Pure function of (URL, request type):
     * deterministic, side-effect free, fully unit-testable. Query and
     * fragment never influence the verdict. Audit logging lives in the
     * Android layers ([SecureNavigationDelegate], [BrowserSessionManager]),
     * which record the matched rule id with the redacted URL.
     */
    fun decide(rawUrl: String, requestType: RequestType = RequestType.TOP): Decision {
        ensureLoaded()
        val engineType: PolicyEngine.RequestType = when (requestType) {
            RequestType.TOP -> PolicyEngine.RequestType.TOP
            RequestType.SUB -> PolicyEngine.RequestType.SUB
        }
        val outcome: PolicyEngine.Outcome = PolicyEngine.decideUrl(rawUrl, engineType)
        return when {
            outcome.allowed -> Decision.allow(outcome.reason, Category.ALLOWED, outcome.ruleId)
            outcome.ruleId == null && outcome.reason.startsWith("Policy not initialized") ->
                Decision.block("Policy not initialized.", Category.INVALID_URL, null)
            outcome.ruleId == null && isStructuralReason(outcome.reason) ->
                Decision.block(outcome.reason, Category.INVALID_URL, null)
            outcome.isBlockRule ->
                Decision.block(outcome.reason, Category.BLOCKED, outcome.ruleId)
            else ->
                Decision.block(outcome.reason, Category.DEFAULT_DENY, outcome.ruleId)
        }
    }

    /**
     * Decides a redirect hop to [targetUrl]. Only the target is evaluated —
     * as a fresh top-level request — never any `continue=` / `redirect_uri` /
     * `dest` parameter it carries. Such a parameter is validated if and when
     * the browser actually navigates to it. [currentUrl] is used for logging only.
     */
    fun decideRedirect(currentUrl: String, targetUrl: String): Decision {
        val target: Decision = decide(targetUrl, RequestType.TOP)
        if (!target.allowed) {
            return Decision.block(
                "Blocked redirect to disallowed address. ${target.reason}",
                Category.REDIRECT,
                target.ruleId,
            )
        }
        return Decision.allow(
            "Redirect approved (${target.reason}).",
            Category.ALLOWED,
            target.ruleId,
        )
    }

    private fun isStructuralReason(reason: String): Boolean {
        return reason.startsWith("Empty address.") ||
            reason.startsWith("Malformed URL") ||
            reason.startsWith("URL has no scheme") ||
            reason.startsWith("Only HTTPS is allowed") ||
            reason.startsWith("Credentials embedded") ||
            reason.startsWith("URL has no host") ||
            reason.startsWith("Invalid hostname") ||
            reason.startsWith("IP-address navigation") ||
            reason.startsWith("Non-default ports")
    }

    private fun ensureLoaded() {
        if (PolicyEngine.isInitialized()) return
        try {
            PolicyEngine.loadFromRepoAssetsForTests()
        } catch (_: Exception) {
            // Fail-closed: PolicyEngine.decideUrl reports "not initialized",
            // which decide() maps to INVALID_URL (block). No Android logging
            // here — this object stays pure JVM for unit tests.
        }
    }
}
