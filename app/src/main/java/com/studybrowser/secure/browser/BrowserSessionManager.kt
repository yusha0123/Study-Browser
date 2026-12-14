package com.studybrowser.secure.browser

import android.content.Context
import android.util.Log
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import com.studybrowser.secure.security.NavigationPolicy
import com.studybrowser.secure.security.SearchHelper
import com.studybrowser.secure.security.UrlValidator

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
    private val preferences = BrowserPreferences(context.applicationContext)
    private val permissionDelegate = MeetPermissionDelegate(context.applicationContext)

    var session: GeckoSession? = null
        private set

    val history: BrowserHistory = BrowserHistory(context.applicationContext)

    /**
     * Desktop-site request (GeckoView user-agent + viewport modes). Persisted
     * in [BrowserPreferences] so the choice survives process death (1.0.2);
     * applied to the live session on change and to every newly created
     * session in [ensureSession]. Takes effect on subsequent loads — callers
     * reload the current page when web content is showing.
     */
    private var desktopMode: Boolean = preferences.isDesktopMode()

    fun isDesktopMode(): Boolean = desktopMode

    fun setDesktopMode(enabled: Boolean) {
        if (desktopMode == enabled) {
            // Keep storage in sync even if memory already matches (e.g. a
            // fresh manager after process recreation).
            if (preferences.isDesktopMode() != enabled) {
                preferences.setDesktopMode(enabled)
            }
            return
        }
        desktopMode = enabled
        preferences.setDesktopMode(enabled)
        applyDesktopMode()
        Log.i(NavigationPolicy.LOG_TAG, "Desktop site ${if (enabled) "enabled" else "disabled"}")
    }

    /** Re-reads the persisted choice (e.g. after returning from Settings). */
    fun syncDesktopModeFromPreferences() {
        val stored: Boolean = preferences.isDesktopMode()
        if (stored != desktopMode) {
            desktopMode = stored
            applyDesktopMode()
        }
    }

    /** Creates (or reuses) the process-wide runtime and opens a session. */
    @Synchronized
    fun ensureSession(): GeckoSession {
        ensurePolicyLoaded()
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
        newSession.setPermissionDelegate(permissionDelegate)
        newSession.open(runtime)
        session = newSession
        // A recreated session starts in mobile mode: re-apply the choice.
        applyDesktopMode()
        return newSession
    }

    /**
     * Policy-checked navigation for address-bar input, home buttons and
     * history entries. Returns the decision so the UI can react (e.g. show
     * the blocked page instead of touching the session).
     */
    fun navigate(rawInput: String): NavigationPolicy.Decision {
        val url: String = SearchHelper.toNavigationUrl(rawInput)
        ensurePolicyLoaded()
        val decision: NavigationPolicy.Decision =
            NavigationPolicy.decide(url, NavigationPolicy.RequestType.TOP)
        Log.i(
            NavigationPolicy.LOG_TAG,
            "navigate url=${UrlValidator.safeLogUrl(url)} decision=${decision.category} rule=${decision.ruleId ?: "-"}",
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

    /**
     * Pushes the current desktop choice into the live session, if any.
     * No-op before the first [ensureSession] — the flag is stored and
     * applied when the session is created.
     */
    private fun applyDesktopMode() {
        val live: GeckoSession = session ?: return
        val userAgentMode: Int = if (desktopMode) {
            GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
        } else {
            GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        }
        val viewportMode: Int = if (desktopMode) {
            GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
        } else {
            GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        }
        live.settings.userAgentMode = userAgentMode
        live.settings.viewportMode = viewportMode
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

    private fun ensurePolicyLoaded() {
        try {
            com.studybrowser.secure.security.PolicyEngine.init(context.applicationContext)
        } catch (e: Exception) {
            Log.w(NavigationPolicy.LOG_TAG, "Policy init failed: ${e.message}")
        }
    }
}
