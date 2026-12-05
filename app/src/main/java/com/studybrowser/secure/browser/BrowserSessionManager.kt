package com.studybrowser.secure.browser

import android.content.Context
import android.util.Log
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import com.studybrowser.secure.security.NavigationPolicy
import com.studybrowser.secure.security.SearchHelper

/**
 * Owns the single [GeckoSession] and its [GeckoRuntime], and is the only code
 * (besides the activity's toolbar wiring) that can trigger a navigation.
 *
 * Creation order matters: the session must be opened on the runtime before
 * it is attached to the [org.mozilla.geckoview.GeckoView], and every
 * navigation goes through [NavigationPolicy] first — including [goBack] /
 * [goForward] targets, which are re-validated via the session history only
 * implicitly. (GeckoView history entries were themselves policy-approved
 * when loaded, and any redirect they trigger re-enters the delegate.)
 */
class BrowserSessionManager(
    private val context: Context,
    private val callbacks: SecureNavigationDelegate.Callbacks,
) {

    private val delegate = SecureNavigationDelegate(callbacks)

    var session: GeckoSession? = null
        private set

    val history: BrowserHistory = BrowserHistory(context.applicationContext)

    /** Creates (or reuses) the process-wide runtime and opens a session. */
    @Synchronized
    fun ensureSession(): GeckoSession {
        session?.let { return it }
        val runtime: GeckoRuntime = synchronized(RuntimeHolder) {
            RuntimeHolder.runtime ?: GeckoRuntime.create(context.applicationContext).also {
                RuntimeHolder.runtime = it
                Log.i(NavigationPolicy.LOG_TAG, "GeckoRuntime created")
            }
        }
        val newSession = GeckoSession()
        // Workaround for GeckoView bug 1758212: a ContentDelegate must be set
        // before open() for title/download callbacks to fire reliably.
        newSession.setContentDelegate(delegate)
        newSession.setNavigationDelegate(delegate)
        newSession.setProgressDelegate(delegate)
        newSession.open(runtime)
        session = newSession
        return newSession
    }

    /**
     * Policy-checked navigation for address-bar input, home buttons and
     * history entries. Returns the decision so the UI can react (e.g. show
     * the blocked page instead of touching the session).
     */
    fun navigate(rawInput: String): NavigationPolicy.Decision {
        val url: String = SearchHelper.toNavigationUrl(rawInput)
        val decision: NavigationPolicy.Decision = NavigationPolicy.decide(url)
        Log.i(
            NavigationPolicy.LOG_TAG,
            "navigate input='$rawInput' url='$url' decision=${decision.category}",
        )
        if (!decision.allowed) {
            callbacks.onBlockedTopLevel(url, decision.reason)
            return decision
        }
        ensureSession().loadUri(url)
        return decision
    }

    /** Loads an already-decided URL (pop-up approved for the current session). */
    fun loadApproved(url: String) {
        ensureSession().loadUri(url)
    }

    fun reload() {
        session?.reload()
    }

    fun stop() {
        session?.stop()
    }

    fun goBack() {
        session?.goBack()
    }

    fun goForward() {
        session?.goForward()
    }

    fun destroy() {
        try {
            session?.close()
        } catch (e: Exception) {
            Log.w(NavigationPolicy.LOG_TAG, "Error closing session", e)
        }
        session = null
    }

    private object RuntimeHolder {
        // GeckoRuntime may only be created once per process.
        var runtime: GeckoRuntime? = null
    }
}
