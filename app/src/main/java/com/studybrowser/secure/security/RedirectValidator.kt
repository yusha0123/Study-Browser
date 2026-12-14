package com.studybrowser.secure.security

/**
 * Redirect-chain enforcement.
 *
 * GeckoView reports each redirect hop through `onLoadRequest(isRedirect)`,
 * and every hop is decided independently by [NavigationPolicy] as a fresh
 * top-level request against the hop's own URL. Query parameters that carry
 * a second URL (`?continue=`, `?url=`, …) are deliberately NOT inspected:
 * they are validated if and when the browser actually navigates to them.
 * Judging them eagerly is what used to break Google's multi-level-encoded
 * sign-in chains and what made `?q=instagram` block search.
 */
object RedirectValidator {

    fun validateRedirect(
        currentUrl: String,
        targetUrl: String,
    ): NavigationPolicy.Decision = NavigationPolicy.decideRedirect(currentUrl, targetUrl)
}
