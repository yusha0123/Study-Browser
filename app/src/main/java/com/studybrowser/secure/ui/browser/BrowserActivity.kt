package com.studybrowser.secure.ui.browser

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.studybrowser.secure.R
import com.studybrowser.secure.browser.BrowserSessionManager
import com.studybrowser.secure.browser.GoogleAuthIntentHandler
import com.studybrowser.secure.browser.SecureNavigationDelegate
import com.studybrowser.secure.security.NavigationPolicy
import com.studybrowser.secure.security.SearchHelper
import com.studybrowser.secure.security.UrlValidator
import com.studybrowser.secure.ui.common.WindowInsetsHelper
import com.studybrowser.secure.ui.history.HistoryActivity
import com.studybrowser.secure.ui.settings.SettingsActivity
import java.security.MessageDigest

/**
 * Single-screen minimal browser: toolbar, progress, title, secure indicator,
 * GeckoView, and three mutually-exclusive overlays (home / blocked / error).
 *
 * Toolbar holds Home + omnibox + overflow menu only. Back uses the system
 * gesture/button; Forward/Reload/Desktop site live in the overflow menu.
 */
class BrowserActivity : AppCompatActivity(), SecureNavigationDelegate.Callbacks {

    private lateinit var sessionManager: BrowserSessionManager
    private lateinit var geckoView: org.mozilla.geckoview.GeckoView
    private lateinit var addressBar: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var secureIcon: ImageView
    private lateinit var homeOverlay: ScrollView
    private lateinit var blockedOverlay: View
    private lateinit var errorOverlay: View
    private lateinit var blockedUrl: TextView
    private lateinit var errorDetail: TextView
    private lateinit var buttonHome: ImageButton
    private lateinit var buttonMenu: ImageButton
    private var canGoForwardState: Boolean = false

    private var pendingUrl: String? = null
    private var lastAttemptedUrl: String? = null
    private var lastPageTitle: String? = null
    private var hasLoadedPage: Boolean = false
    private var canGoBackState: Boolean = false
    /**
     * Single source of truth for the displayed page: the last committed
     * top-level URL from GeckoView's onLocationChange (redirects resolved).
     * Null means no web page is displayed (home launcher). The omnibox,
     * refresh and history all derive from this, never from a loading-start
     * URL or raw typed input.
     */
    private var committedUrl: String? = null
    /**
     * True while an overlay-to-web navigation is waiting for the new
     * document's first paint. Armed in [onPageStarted] when a real load
     * begins with an overlay covering the surface; the GeckoView is hidden
     * meanwhile so the stale compositor frame never flashes. Cleared when
     * new pixels arrive ([onFirstContentPaint]), on successful stop as a
     * fallback, or when the transition is abandoned (home / back-to-page).
     * Web-to-web navigations never arm this: the old page stays visible
     * until the new one paints, which is standard browser behavior.
     */
    private var awaitingFirstPaint: Boolean = false
    /**
     * True while an external `ACTION_VIEW` navigation is still in flight.
     * Guards the session-init `about:blank` handler: the blank's `showHome()`
     * (and its `stop()`) must not cancel a just-dispatched external load.
     * Cleared at every navigation terminal (commit, stop, block, error).
     */
    private var externalNavigationPending: Boolean = false
    /**
     * Companion to [awaitingFirstPaint]: a paint signal only ends the
     * transition after the new navigation has committed at least once
     * ([onLocationCommitted]). A compositor frame produced before the new
     * document commits (or a late frame from the previous page) must never
     * reveal the parked surface.
     */
    private var transitionNeedsCommit: Boolean = false
    /** Bounds repeated native auth handoffs; only a digest is retained. */
    private val handledGoogleAuthIntentDigests: MutableSet<String> = mutableSetOf()
    private var googleAuthHandoffCount: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_StudyBrowser)
        super.onCreate(savedInstanceState)
        // Edge-to-edge is enforced on Android 15+ (targetSdk 37); opt in
        // explicitly so older versions behave identically. The toolbar/content
        // padding for the transparent status/nav bars is applied below via
        // WindowInsetsHelper (dynamic insets, never hardcoded).
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_browser)

        // Keep the toolbar below the status bar and the web content above the
        // navigation bar (gesture or three-button), including cutouts.
        WindowInsetsHelper.applyToolbarAndContentInsets(
            findViewById(R.id.toolbarContainer),
            findViewById(R.id.contentContainer),
        )

        geckoView = findViewById(R.id.geckoView)
        addressBar = findViewById(R.id.addressBar)
        progressBar = findViewById(R.id.progressBar)
        secureIcon = findViewById(R.id.secureIcon)
        homeOverlay = findViewById(R.id.homeOverlay)
        blockedOverlay = findViewById(R.id.blockedOverlay)
        errorOverlay = findViewById(R.id.errorOverlay)
        blockedUrl = findViewById(R.id.blockedUrl)
        errorDetail = findViewById(R.id.errorDetail)
        buttonHome = findViewById(R.id.buttonHome)
        buttonMenu = findViewById(R.id.buttonMenu)

        sessionManager = BrowserSessionManager(this, this)
        // Desktop choice is durable (BrowserPreferences, 1.0.2): the manager
        // loads it on construction, so rotation and process recreation keep
        // it without saved-instance-state plumbing.
        geckoView.setSession(sessionManager.ensureSession())

        addressBar.setOnEditorActionListener { view, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                submitAddressBar()
                hideKeyboard(view)
                true
            } else {
                false
            }
        }

        buttonHome.setOnClickListener { showHome() }
        buttonMenu.setOnClickListener { showMenu() }

        buildHomeTiles()

        findViewById<Button>(R.id.blockedBack).setOnClickListener {
            blockedOverlay.visibility = View.GONE
            if (!hasLoadedPage) showHome() else syncAddressBarToState()
        }
        findViewById<Button>(R.id.blockedHome).setOnClickListener { showHome() }
        findViewById<Button>(R.id.errorRetry).setOnClickListener {
            // Do NOT hide the error overlay here: hiding it synchronously
            // would expose the stale Gecko surface before the retry load
            // starts. Leave it up; onPageStarted hides every overlay after
            // parking the surface, and onBlockedTopLevel swaps overlays
            // directly if the retry target is not allowed.
            lastAttemptedUrl?.let { sessionManager.navigate(it) }
        }
        findViewById<Button>(R.id.errorHome).setOnClickListener { showHome() }

        onBackPressedDispatcher.addCallback(this, backCallback)
        showHome()
        // Cold start via an external link (tap in another app, "Open with",
        // default-browser handling): route the VIEW intent through the same
        // policy-checked navigation as typed input. Launcher starts skip
        // this (action is MAIN, not VIEW) and stay on home.
        handleExternalViewIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Route through onResume exactly once.
        setIntent(intent)
        // Warm start (running or background instance): handle the external
        // link immediately; onResume below only handles History results, so
        // a VIEW intent can never be navigated twice.
        handleExternalViewIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Settings may have changed the persisted desktop choice while this
        // activity was stopped: re-apply it to the live session.
        sessionManager.syncDesktopModeFromPreferences()
        // History screen returns the picked URL via a new intent.
        intent?.let { HistoryActivity.consumeResultUrl(it)?.let { url -> sessionManager.navigate(url) } }
    }

    /**
     * Opens an external `ACTION_VIEW` link in the existing session.
     * Cold start calls this from `onCreate` after `showHome()`; warm starts
     * from [onNewIntent]. The URL goes through [BrowserSessionManager.navigate]
     * — the same policy funnel as typed input — so allowlist, HTTPS-only,
     * denylist and keyword checks all apply: approved pages load, everything
     * else (including `intent://`/`file://`/non-HTTPS schemes, which
     * [UrlValidator] rejects) lands on the existing blocked screen. The
     * intent is consumed afterwards so rotation never replays a stale link.
     */
    private fun handleExternalViewIntent(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val url: String = intent.data?.toString() ?: return
        lastAttemptedUrl = url
        // Mark the navigation in flight BEFORE dispatch: the session-init
        // about:blank callbacks arriving after this must not stop() it.
        externalNavigationPending = true
        sessionManager.navigate(url)
        // Consume: keep the component so rotation recreates a plain launcher
        // state instead of re-opening this link.
        setIntent(Intent(this, BrowserActivity::class.java).setAction(Intent.ACTION_MAIN))
    }

    override fun onDestroy() {
        sessionManager.destroy()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_MEET_PERMISSIONS) return
        if (grantResults.isNotEmpty() &&
            grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        ) {
            // Permissions now exist for the next Meet media prompt. Reload
            // only when Meet content is showing so an in-progress page is
            // not disturbed elsewhere.
            val current: String? = committedUrl ?: pendingUrl
            if (current != null && current.startsWith("https://meet.google.com", ignoreCase = true)) {
                sessionManager.reload()
            }
        } else {
            Toast.makeText(this, R.string.meet_permissions_denied, Toast.LENGTH_LONG).show()
        }
    }

    /** Back: dismiss overlays, then page history, then home, then exit. */
    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            when {
                blockedOverlay.visibility == View.VISIBLE -> {
                    blockedOverlay.visibility = View.GONE
                    if (!hasLoadedPage) showHome() else syncAddressBarToState()
                }
                errorOverlay.visibility == View.VISIBLE -> {
                    errorOverlay.visibility = View.GONE
                    if (!hasLoadedPage) showHome() else syncAddressBarToState()
                }
                homeOverlay.visibility == View.VISIBLE -> {
                    // Nothing left to dismiss: fall through to the default (exit).
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
                canGoBackState -> sessionManager.goBack()
                else -> showHome()
            }
        }
    }

    // -- toolbar ------------------------------------------------------------

    private fun submitAddressBar() {
        val input: String = addressBar.text.toString()
        lastAttemptedUrl = input
        sessionManager.navigate(input)
    }

    /** Approved-service tiles. Every tap still goes through navigate(). */
    private fun buildHomeTiles() {
        val grid: GridLayout = findViewById(R.id.homeTiles)
        val gap: Int = (6 * resources.displayMetrics.density).toInt()
        val tiles: List<Triple<Int, Int, String>> = listOf(
            Triple(R.string.service_search, R.drawable.ic_service_search, SearchHelper.HOME_URL),
            Triple(R.string.service_classroom, R.drawable.ic_service_classroom, "https://classroom.google.com/"),
            Triple(R.string.service_docs, R.drawable.ic_service_docs, "https://docs.google.com/"),
            Triple(R.string.service_drive, R.drawable.ic_service_drive, "https://drive.google.com/"),
            Triple(R.string.service_forms, R.drawable.ic_service_forms, "https://forms.google.com/"),
            Triple(R.string.service_meet, R.drawable.ic_service_meet, MEET_URL),
        )
        for ((label, icon, url) in tiles) {
            val tile: View = layoutInflater.inflate(R.layout.item_service_tile, grid, false)
            tile.findViewById<ImageView>(R.id.tileIcon).setImageResource(icon)
            tile.findViewById<TextView>(R.id.tileLabel).setText(label)
            tile.layoutParams = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f),
            ).apply {
                width = 0
                setMargins(gap, gap, gap, gap)
            }
            tile.setOnClickListener {
                if (url == MEET_URL) maybeRequestMeetPermissions()
                navigateFromHome(url)
            }
            grid.addView(tile)
        }
    }

    private fun navigateFromHome(url: String) {
        lastAttemptedUrl = url
        sessionManager.navigate(url)
    }

    private fun showHome() {
        sessionManager.stop()
        hideAllOverlays()
        // Park the surface hidden behind the home overlay. The next
        // overlay-to-web navigation re-arms [awaitingFirstPaint] in
        // onPageStarted and is revealed on first paint, so the page behind
        // home can never flash. Abandon any in-flight transition wait.
        awaitingFirstPaint = false
        transitionNeedsCommit = false
        geckoView.visibility = View.INVISIBLE
        homeOverlay.visibility = View.VISIBLE
        // Home is a local launcher, not a web page: no security icon at all
        // (a red warning here would falsely imply something is wrong).
        secureIcon.visibility = View.GONE
        title = getString(R.string.app_name)
        // Home has no URL: drop all navigation state so the omnibox shows
        // the placeholder and refresh can never resurrect a stale page.
        committedUrl = null
        pendingUrl = null
        lastAttemptedUrl = null
        progressBar.visibility = View.GONE
        if (addressBar.text.isNotEmpty()) addressBar.setText("")
        releaseAddressBarFocus()
    }

    private fun hideAllOverlays() {
        homeOverlay.visibility = View.GONE
        blockedOverlay.visibility = View.GONE
        errorOverlay.visibility = View.GONE
    }

    /** Overflow (⋮) menu: Forward/Reload/Desktop + History + Settings last
      * (Chrome/Material convention). Home lives in the toolbar; About lives
      * in Settings — neither is duplicated here. */
    private fun showMenu() {
        // Home and the blocked/error pages are local app states, not web
        // pages in the Gecko session: reloading or going forward there would
        // resurrect a stale URL behind the overlay. Keep those items disabled
        // unless real web content is showing. Desktop site just flips session
        // settings, so it stays available everywhere.
        val webVisible: Boolean =
            homeOverlay.visibility != View.VISIBLE &&
                blockedOverlay.visibility != View.VISIBLE &&
                errorOverlay.visibility != View.VISIBLE
        val popup = PopupMenu(this, buttonMenu)
        popup.menu.add(MENU_GROUP, MENU_FORWARD, 0, getString(R.string.menu_forward))
            .isEnabled = webVisible && canGoForwardState
        popup.menu.add(MENU_GROUP, MENU_RELOAD, 1, getString(R.string.menu_reload))
            .isEnabled = webVisible
        popup.menu.add(MENU_GROUP, MENU_DESKTOP_SITE, 2, getString(R.string.menu_desktop_site))
            .setCheckable(true)
            .setChecked(sessionManager.isDesktopMode())
        popup.menu.add(MENU_GROUP, MENU_HISTORY, 3, getString(R.string.menu_history))
        popup.menu.add(MENU_GROUP, MENU_SETTINGS, 4, getString(R.string.menu_settings))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_FORWARD -> if (webVisible) sessionManager.goForward()
                MENU_RELOAD -> if (webVisible) sessionManager.reload()
                MENU_DESKTOP_SITE -> {
                    val enabled: Boolean = !sessionManager.isDesktopMode()
                    sessionManager.setDesktopMode(enabled)
                    // The new user-agent/viewport applies to subsequent
                    // loads: re-render the current page in the requested
                    // mode. On overlays there is nothing to reload — the
                    // choice simply applies to the next navigation.
                    if (webVisible) sessionManager.reload()
                }
                MENU_HISTORY -> startActivity(Intent(this, HistoryActivity::class.java))
                MENU_SETTINGS -> startActivity(Intent(this, SettingsActivity::class.java))
            }
            true
        }
        popup.show()
    }

    /**
     * Re-renders the omnibox from the single source of truth ([committedUrl]
     * when web content shows, empty/hint on home). Called after any overlay
     * transition that does not start a Gecko load. Also re-derives the
     * security indicator and, when web content is the result, guarantees the
     * surface is visible again (recovers the hidden surface after a blocked
     * or failed overlay-to-web transition is dismissed back to the page).
     */
    private fun syncAddressBarToState() {
        when {
            homeOverlay.visibility == View.VISIBLE -> {
                if (addressBar.text.isNotEmpty()) addressBar.setText("")
            }
            blockedOverlay.visibility == View.VISIBLE ||
                errorOverlay.visibility == View.VISIBLE -> {
                // Blocked/error overlays show the attempted URL, already set
                // when the overlay was raised. Leave it untouched.
            }
            else -> {
                // Returning to already-committed web content (never a new
                // load): any parked/covered surface must come back now, and
                // no pending first-paint wait applies to this page.
                awaitingFirstPaint = false
                transitionNeedsCommit = false
                if (geckoView.visibility != View.VISIBLE) {
                    geckoView.visibility = View.VISIBLE
                }
                val url: String? = committedUrl ?: pendingUrl
                if (url != null) {
                    if (!addressBar.isFocused && addressBar.text.toString() != url) {
                        addressBar.setText(url)
                    }
                } else if (!addressBar.isFocused && addressBar.text.isNotEmpty()) {
                    addressBar.setText("")
                }
            }
        }
        refreshSecurityIndicator()
    }

    /**
     * Hands input focus back to web content after a navigation commits.
     * Clearing focus hides the cursor; hiding the keyboard dismisses it;
     * requesting focus on the GeckoView keeps key/talkback input on the page
     * instead of falling back to the omnibox. Safe to call repeatedly:
     * once the bar is unfocused (e.g. later redirect hops) it is a no-op
     * besides keeping the keyboard dismissed.
     */
    private fun releaseAddressBarFocus() {
        if (addressBar.hasFocus()) addressBar.clearFocus()
        hideKeyboard(addressBar)
        geckoView.requestFocus()
    }

    private fun setSecureIndicator(secure: Boolean) {
        // Only used for real page states (loading / blocked / error).
        // The home launcher hides the icon entirely (see showHome()).
        secureIcon.visibility = View.VISIBLE
        secureIcon.setImageResource(if (secure) R.drawable.ic_lock_small else R.drawable.ic_warning_small)
        secureIcon.contentDescription = getString(
            if (secure) R.string.desc_secure else R.string.desc_not_secure,
        )
    }

    /**
     * Derives the address-bar security indicator strictly from the currently
     * displayed state — never from a remembered flag. Home shows no icon;
     * blocked/error overlays always show the warning; web content reflects
     * the displayed URL's scheme (allowed pages are HTTPS-only, hence the
     * lock). Every transition that changes what is on screen calls this, so
     * a stale warning can never survive a navigation back to an allowed
     * page, and a blocked page can never inherit a stale lock.
     */
    private fun refreshSecurityIndicator() {
        when {
            homeOverlay.visibility == View.VISIBLE -> {
                secureIcon.visibility = View.GONE
            }
            blockedOverlay.visibility == View.VISIBLE ||
                errorOverlay.visibility == View.VISIBLE -> {
                setSecureIndicator(secure = false)
            }
            else -> {
                val url: String? = committedUrl ?: pendingUrl
                if (url == null) {
                    secureIcon.visibility = View.GONE
                } else {
                    setSecureIndicator(secure = url.lowercase().startsWith("https://"))
                }
            }
        }
    }

    /**
     * Reveals the Gecko surface once new content is actually on screen.
     * No-op unless an overlay-to-web transition is armed, and never reveals
     * over an overlay raised meanwhile (e.g. a redirect blocked after the
     * load started): the overlay owns the screen then, and the pending Back
     * path re-reveals the previous page via [syncAddressBarToState]. Also
     * requires the new navigation to have committed first
     * ([transitionNeedsCommit]): a paint that arrives before any commit
     * belongs to the previous page, not the new one.
     */
    private fun revealWebContentIfArmed() {
        if (!awaitingFirstPaint) return
        if (transitionNeedsCommit) return
        awaitingFirstPaint = false
        if (homeOverlay.visibility == View.VISIBLE) return
        if (blockedOverlay.visibility == View.VISIBLE) return
        if (errorOverlay.visibility == View.VISIBLE) return
        if (geckoView.visibility != View.VISIBLE) {
            geckoView.visibility = View.VISIBLE
        }
    }

    private fun displayHost(url: String): String {
        val host: String? = runCatching { android.net.Uri.parse(url).host }.getOrNull()
        return (if (host.isNullOrBlank()) url else host).take(100)
    }

    private fun hideKeyboard(view: View) {
        val imm: InputMethodManager =
            getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun maybeRequestMeetPermissions() {
        val needed: List<String> = listOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
        ).filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), REQUEST_MEET_PERMISSIONS)
        }
    }

    // -- SecureNavigationDelegate.Callbacks ---------------------------------

    override fun onPageStarted(url: String) {
        // GeckoView opens every new session on about:blank. That internal
        // page must never replace the home screen or fill the address bar —
        // unless an external link was just dispatched: the init blank then
        // arrives *after* the real loadUri, and its showHome()/stop() would
        // cancel that load back to an empty home. In that case leave
        // everything alone (onCreate already put up the home UI).
        if (url.equals("about:blank", ignoreCase = true)) {
            runOnUiThread { if (!externalNavigationPending) showHome() }
            return
        }
        runOnUiThread {
            pendingUrl = url
            lastPageTitle = null
            // Overlay-to-web transition (home/blocked/error -> real load):
            // park the surface BEFORE hiding the overlay so the stale
            // compositor frame is never exposed. It is revealed again on
            // first paint (see onFirstContentPaint) or successful stop.
            // Web-to-web loads skip this: the old page stays until the new
            // one paints, which is standard browser behavior, not a flash.
            if (homeOverlay.visibility == View.VISIBLE ||
                blockedOverlay.visibility == View.VISIBLE ||
                errorOverlay.visibility == View.VISIBLE
            ) {
                awaitingFirstPaint = true
                transitionNeedsCommit = true
                geckoView.visibility = View.INVISIBLE
            }
            hideAllOverlays()
            progressBar.visibility = View.VISIBLE
            progressBar.progress = 0
            // Provisional display: the loading-start URL. The committed URL
            // (redirects resolved) arrives via onLocationCommitted and
            // overwrites this. Never clobber text the user is editing.
            if (!addressBar.isFocused && addressBar.text.toString() != url) {
                addressBar.setText(url)
            }
            refreshSecurityIndicator()
            // Navigation committed: move focus to the page and dismiss the
            // keyboard. No-op on later redirect hops (already unfocused).
            releaseAddressBarFocus()
        }
    }

    override fun onFirstContentPaint() {
        // New pixels are on screen: end the overlay-to-web transition.
        runOnUiThread { revealWebContentIfArmed() }
    }

    override fun onPageStopped(success: Boolean) {
        runOnUiThread {
            progressBar.visibility = View.GONE
            // Any navigation — including a cold-start external link — has
            // now terminated: the session-init blank guard no longer applies.
            externalNavigationPending = false
            // Fallback reveal: if first-paint callbacks were missed for a
            // successful load, the document is complete now, so end the
            // transition. Failed loads keep the surface parked: an overlay
            // owns the screen, and Back re-reveals the previous page.
            if (success) revealWebContentIfArmed()
            // Prefer the committed URL (redirects resolved) over the
            // loading-start URL so history never records an intermediate hop.
            val url: String = committedUrl ?: pendingUrl ?: return@runOnUiThread
            if (url.equals("about:blank", ignoreCase = true)) return@runOnUiThread
            if (success) {
                hasLoadedPage = true
                if (NavigationPolicy.decide(url).allowed) {
                    sessionManager.history.record(url, lastPageTitle)
                }
            }
            pendingUrl = null
        }
    }

    override fun onProgressChanged(progress: Int) {
        runOnUiThread {
            if (progress in 1..99) {
                progressBar.visibility = View.VISIBLE
                progressBar.progress = progress
            } else if (progress >= 100) {
                progressBar.visibility = View.GONE
            }
        }
    }

    override fun onTitleChanged(title: String?) {
        runOnUiThread {
            lastPageTitle = title
            // No dedicated title strip in the layout (removed as clutter);
            // the title still labels the app in the task switcher and is
            // stored with each history entry.
            this.title = title ?: getString(R.string.app_name)
        }
    }

    override fun onCanGoBackChanged(canGoBack: Boolean) {
        runOnUiThread {
            canGoBackState = canGoBack
        }
    }

    override fun onCanGoForwardChanged(canGoForward: Boolean) {
        runOnUiThread {
            canGoForwardState = canGoForward
        }
    }

    override fun onSecureStatusChanged(secure: Boolean) {
        // A late callback from the page behind an overlay must never
        // overwrite the overlay's own warning icon (e.g. a search page that
        // is still loading when a blocked page is raised).
        runOnUiThread {
            if (homeOverlay.visibility == View.VISIBLE) return@runOnUiThread
            if (blockedOverlay.visibility == View.VISIBLE) return@runOnUiThread
            if (errorOverlay.visibility == View.VISIBLE) return@runOnUiThread
            setSecureIndicator(secure)
        }
    }

    override fun onLocationCommitted(url: String) {
        runOnUiThread {
            committedUrl = url
            // A real page committed: the external navigation (if any) is no
            // longer vulnerable to the session-init blank guard.
            externalNavigationPending = false
            // The new navigation has committed: paints from here on belong
            // to it, so a pending transition may now be revealed. Record
            // this even over overlays — a commit behind a blocked/error
            // overlay still proves the paint signal is fresh, not stale.
            if (awaitingFirstPaint) transitionNeedsCommit = false
            // Authoritative omnibox value (redirects resolved). Overlays
            // manage their own display; never write over user typing.
            // The indicator is re-derived from the committed URL so it can
            // never lag behind back/forward/redirect transitions.
            if (homeOverlay.visibility == View.VISIBLE) return@runOnUiThread
            if (blockedOverlay.visibility == View.VISIBLE) return@runOnUiThread
            if (errorOverlay.visibility == View.VISIBLE) return@runOnUiThread
            if (!addressBar.isFocused && addressBar.text.toString() != url) {
                addressBar.setText(url)
            }
            refreshSecurityIndicator()
        }
    }

    override fun onBlockedTopLevel(url: String, reason: String) {
        runOnUiThread {
            sessionManager.stop()
            progressBar.visibility = View.GONE
            hideAllOverlays()
            // Keep any stale page parked behind this opaque overlay so it
            // can never peek through during the swap. Dismissing back to the
            // previous page re-reveals it via syncAddressBarToState().
            geckoView.visibility = View.INVISIBLE
            // Friendly page: show only the host, never the internal reason.
            blockedUrl.text = displayHost(url)
            blockedOverlay.visibility = View.VISIBLE
            // The omnibox shows the attempted URL (not raw typed input), so
            // refresh/back semantics stay consistent. The last good page
            // stays in committedUrl behind the overlay for Go back.
            if (addressBar.text.toString() != url) addressBar.setText(url)
            lastAttemptedUrl = url
            pendingUrl = null
            externalNavigationPending = false
            refreshSecurityIndicator()
            releaseAddressBarFocus()
        }
    }

    override fun onNetworkError(url: String?, description: String) {
        runOnUiThread {
            progressBar.visibility = View.GONE
            hideAllOverlays()
            // Same parking as the blocked path: the failed load never
            // painted, so keep the stale surface hidden behind the overlay.
            geckoView.visibility = View.INVISIBLE
            errorDetail.text = if (url != null) {
                "${getString(R.string.error_message)}\n\n${displayHost(url)}"
            } else {
                getString(R.string.error_message)
            }
            errorOverlay.visibility = View.VISIBLE
            if (url != null) {
                // Retry must target the page that actually failed (link
                // clicks and redirects never update the submitted input).
                lastAttemptedUrl = url
                if (addressBar.text.toString() != url) addressBar.setText(url)
            }
            pendingUrl = null
            externalNavigationPending = false
            refreshSecurityIndicator()
            releaseAddressBarFocus()
        }
    }

    override fun onDownloadBlocked(url: String) {
        runOnUiThread {
            Toast.makeText(this, R.string.downloads_disabled, Toast.LENGTH_LONG).show()
        }
    }

    override fun onGoogleAuthIntent(uri: String, triggerUri: String?) {
        runOnUiThread {
            val digest: String = MessageDigest.getInstance("SHA-256")
                .digest(uri.toByteArray(Charsets.UTF_8))
                .joinToString("") { byte -> "%02x".format(byte) }
            if (handledGoogleAuthIntentDigests.contains(digest) ||
                googleAuthHandoffCount >= MAX_GOOGLE_AUTH_HANDOFFS
            ) {
                rejectGoogleAuthIntent("Repeated Google verification intent.")
                return@runOnUiThread
            }
            val request: GoogleAuthIntentHandler.Request =
                GoogleAuthIntentHandler.parse(uri, triggerUri) ?: run {
                    rejectGoogleAuthIntent("Unsupported external intent.")
                    return@runOnUiThread
                }
            handledGoogleAuthIntentDigests.add(digest)
            googleAuthHandoffCount += 1

            if (GoogleAuthIntentHandler.launch(this, request)) {
                // Gecko has already denied the intent URI. Keep the current
                // page visible while the native verification UI is active.
                externalNavigationPending = false
                progressBar.visibility = View.GONE
                return@runOnUiThread
            }

            val fallback: String? = request.fallbackUrl
            if (fallback != null &&
                NavigationPolicy.decideRedirect(triggerUri ?: fallback, fallback).allowed
            ) {
                lastAttemptedUrl = fallback
                externalNavigationPending = true
                sessionManager.navigate(fallback)
            } else {
                rejectGoogleAuthIntent("Google verification handler unavailable.")
            }
        }
    }

    /** Never echo an untrusted intent URI (which may contain auth tokens) into the omnibox. */
    private fun rejectGoogleAuthIntent(reason: String) {
        onBlockedTopLevel("intent://external-app/", reason)
    }

    override fun loadInCurrentSession(url: String) {
        // Deferred by contract (never load synchronously inside onNewSession).
        geckoView.post { sessionManager.loadApproved(url) }
    }

    companion object {
        private const val REQUEST_MEET_PERMISSIONS: Int = 1001
        private const val MEET_URL: String = "https://meet.google.com/"
        private const val MENU_GROUP: Int = 0
        private const val MENU_FORWARD: Int = 1
        private const val MENU_RELOAD: Int = 2
        private const val MENU_DESKTOP_SITE: Int = 3
        private const val MENU_HISTORY: Int = 4
        private const val MENU_SETTINGS: Int = 5
        private const val MAX_GOOGLE_AUTH_HANDOFFS: Int = 2
    }
}
