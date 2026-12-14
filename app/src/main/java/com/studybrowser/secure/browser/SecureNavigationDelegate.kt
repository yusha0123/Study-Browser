package com.studybrowser.secure.browser

import android.util.Log
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebResponse
import com.studybrowser.secure.security.NavigationPolicy
import com.studybrowser.secure.security.UrlValidator

/**
 * All GeckoView navigation callbacks funnel through the centralized
 * [NavigationPolicy]. There is no path from web content to the network that
 * bypasses this delegate:
 *
 * - [onLoadRequest]: every top-level navigation AND every redirect hop
 *   (redirects re-enter here with `isRedirect == true` and are additionally
 *   checked for smuggled nested URLs).
 * - [onSubframeLoadRequest]: iframes and other sub-resources. Blocked
 *   silently (the top frame keeps working) but logged for audit.
 * - [onNewSession]: pop-ups / `target="_blank"` / `window.open`. New
 *   sessions are never created (blocks tab escapes); allowed URLs are
 *   re-loaded in the current session *after* the callback returns.
 * - [onLoadError]: network failures surface the in-app error screen.
 * - [onExternalResponse]: downloads. Study Browser performs no downloads;
 *   the response is dropped and the user is told why.
 */
class SecureNavigationDelegate(
    private val callbacks: Callbacks,
) : GeckoSession.NavigationDelegate, GeckoSession.ContentDelegate, GeckoSession.ProgressDelegate {

    interface Callbacks {
        fun onPageStarted(url: String)
        fun onPageStopped(success: Boolean)
        fun onProgressChanged(progress: Int)
        fun onTitleChanged(title: String?)
        fun onCanGoBackChanged(canGoBack: Boolean)
        fun onCanGoForwardChanged(canGoForward: Boolean)
        fun onSecureStatusChanged(secure: Boolean)
        /** Committed top-level URL (redirects resolved). Never about:blank. */
        fun onLocationCommitted(url: String)
        /** First pixels of a newly loaded document are on screen. */
        fun onFirstContentPaint()
        fun onBlockedTopLevel(url: String, reason: String)
        fun onNetworkError(url: String?, description: String)
        fun onDownloadBlocked(url: String)
        fun loadInCurrentSession(url: String)
        /** Handles the one explicitly supported Google auth deep link. */
        fun onGoogleAuthIntent(uri: String, triggerUri: String?)
    }

    // -- NavigationDelegate -------------------------------------------------

    override fun onLoadRequest(
        session: GeckoSession,
        request: GeckoSession.NavigationDelegate.LoadRequest,
    ): GeckoResult<AllowOrDeny>? {
        val url: String = request.uri
        if (url.startsWith("intent:", ignoreCase = true)) {
            val isCurrentTarget =
                request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT ||
                    request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_NONE
            if (isCurrentTarget) {
                callbacks.onGoogleAuthIntent(url, request.triggerUri)
            } else {
                callbacks.onBlockedTopLevel(url, "Unsupported navigation target.")
            }
            Log.i(
                NavigationPolicy.LOG_TAG,
                "External intent intercepted scheme=intent target=${request.target}",
            )
            return GeckoResult.fromValue(AllowOrDeny.DENY)
        }
        val decision: NavigationPolicy.Decision = if (request.isRedirect) {
            NavigationPolicy.decideRedirect(request.triggerUri ?: url, url)
        } else {
            NavigationPolicy.decide(url, NavigationPolicy.RequestType.TOP)
        }
        Log.i(
            NavigationPolicy.LOG_TAG,
            "onLoadRequest redirect=${request.isRedirect} target=${request.target} " +
                "decision=${decision.category} rule=${decision.ruleId ?: "-"} url=${UrlValidator.safeLogUrl(url)}",
        )
        return if (decision.allowed) {
            null // ALLOW: returning null lets Gecko continue the load.
        } else {
            if (request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT ||
                request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_NONE
            ) {
                callbacks.onBlockedTopLevel(url, decision.reason)
            }
            GeckoResult.fromValue(AllowOrDeny.DENY)
        }
    }

    override fun onSubframeLoadRequest(
        session: GeckoSession,
        request: GeckoSession.NavigationDelegate.LoadRequest,
    ): GeckoResult<AllowOrDeny>? {
        val url: String = request.uri
        val decision: NavigationPolicy.Decision =
            NavigationPolicy.decide(url, NavigationPolicy.RequestType.SUB)
        if (!decision.allowed) {
            Log.i(
                NavigationPolicy.LOG_TAG,
                "Subresource blocked: ${UrlValidator.safeLogUrl(url)} (${decision.category} rule=${decision.ruleId ?: "-"})",
            )
            return GeckoResult.fromValue(AllowOrDeny.DENY)
        }
        return null
    }

    override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
        val target: String = uri
        val decision: NavigationPolicy.Decision =
            NavigationPolicy.decide(target, NavigationPolicy.RequestType.TOP)
        Log.i(
            NavigationPolicy.LOG_TAG,
            "onNewSession decision=${decision.category} rule=${decision.ruleId ?: "-"} url=${UrlValidator.safeLogUrl(target)}",
        )
        if (!decision.allowed) {
            callbacks.onBlockedTopLevel(target, decision.reason)
            return null // Refuse the new window; window.open() sees null.
        }
        // Allowed pop-ups open in the CURRENT session (no tabs in this browser).
        // Must not call load() synchronously here — defer past the callback.
        callbacks.loadInCurrentSession(target)
        return null
    }

    override fun onLoadError(
        session: GeckoSession,
        uri: String?,
        error: org.mozilla.geckoview.WebRequestError,
    ): GeckoResult<String>? {
        Log.i(
            NavigationPolicy.LOG_TAG,
            "onLoadError uri=${uri?.let(UrlValidator::safeLogUrl) ?: "<none>"} error=$error",
        )
        callbacks.onNetworkError(uri, error.toString())
        // Returning null halts the load entirely (documented contract);
        // the activity shows its own error UI.
        return null
    }

    override fun onLocationChange(
        session: GeckoSession,
        url: String?,
        perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
        hasUserGesture: Boolean,
    ) {
        // about:blank is the engine's internal idle page (also shown behind
        // the home launcher) — never let it drive the security indicator or
        // the omnibox. It is not a committed navigation.
        if (url != null && !url.equals("about:blank", ignoreCase = true)) {
            callbacks.onSecureStatusChanged(url.lowercase().startsWith("https://"))
            callbacks.onLocationCommitted(url)
        }
    }

    override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
        callbacks.onCanGoBackChanged(canGoBack)
    }

    override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
        callbacks.onCanGoForwardChanged(canGoForward)
    }

    // -- ContentDelegate -----------------------------------------------------

    override fun onTitleChange(session: GeckoSession, title: String?) {
        callbacks.onTitleChanged(title)
    }

    override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
        val url: String = response.uri
        Log.i(
            NavigationPolicy.LOG_TAG,
            "Download blocked (downloads disabled): ${UrlValidator.safeLogUrl(url)}",
        )
        callbacks.onDownloadBlocked(url)
    }

    /**
     * First contentful paint of a newly loaded document: the compositor now
     * holds new pixels. The activity uses this to reveal the surface after
     * an overlay-to-web transition instead of flashing the previous page.
     *
     * Deliberately NOT forwarded: onFirstComposite. It fires for any first
     * frame (surface (re)creation, old retained frame) and can arrive before
     * the new document paints — revealing on it re-exposes the stale page
     * the transition is hiding.
     */
    override fun onFirstContentfulPaint(session: GeckoSession) {
        callbacks.onFirstContentPaint()
    }

    override fun onCrash(session: GeckoSession) {
        callbacks.onNetworkError(null, "The page renderer crashed. Reload to try again.")
    }

    // -- ProgressDelegate ----------------------------------------------------

    override fun onPageStart(session: GeckoSession, url: String) {
        Log.i(NavigationPolicy.LOG_TAG, "onPageStart url=${UrlValidator.safeLogUrl(url)}")
        callbacks.onPageStarted(url)
    }

    override fun onPageStop(session: GeckoSession, success: Boolean) {
        Log.i(NavigationPolicy.LOG_TAG, "onPageStop success=$success")
        callbacks.onProgressChanged(100)
        callbacks.onPageStopped(success)
    }

    override fun onProgressChange(session: GeckoSession, progress: Int) {
        callbacks.onProgressChanged(progress)
    }

}
