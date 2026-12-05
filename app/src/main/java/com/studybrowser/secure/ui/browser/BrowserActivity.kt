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
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.studybrowser.secure.R
import com.studybrowser.secure.browser.BrowserSessionManager
import com.studybrowser.secure.browser.SecureNavigationDelegate
import com.studybrowser.secure.security.NavigationPolicy
import com.studybrowser.secure.security.SearchHelper
import com.studybrowser.secure.ui.about.AboutActivity
import com.studybrowser.secure.ui.history.HistoryActivity

/**
 * Single-screen minimal browser: toolbar, progress, title, secure indicator,
 * GeckoView, and three mutually-exclusive overlays (home / blocked / error).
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
    private lateinit var blockedReason: TextView
    private lateinit var errorDetail: TextView
    private lateinit var buttonBack: ImageButton
    private lateinit var buttonMenu: ImageButton
    private var canGoForwardState: Boolean = false

    private var pendingUrl: String? = null
    private var lastAttemptedUrl: String? = null
    private var lastPageTitle: String? = null
    private var hasLoadedPage: Boolean = false
    private var canGoBackState: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_StudyBrowser)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_browser)

        geckoView = findViewById(R.id.geckoView)
        addressBar = findViewById(R.id.addressBar)
        progressBar = findViewById(R.id.progressBar)
        secureIcon = findViewById(R.id.secureIcon)
        homeOverlay = findViewById(R.id.homeOverlay)
        blockedOverlay = findViewById(R.id.blockedOverlay)
        errorOverlay = findViewById(R.id.errorOverlay)
        blockedUrl = findViewById(R.id.blockedUrl)
        blockedReason = findViewById(R.id.blockedReason)
        errorDetail = findViewById(R.id.errorDetail)
        buttonBack = findViewById(R.id.buttonBack)
        buttonMenu = findViewById(R.id.buttonMenu)

        sessionManager = BrowserSessionManager(this, this)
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

        buttonBack.setOnClickListener { sessionManager.goBack() }
        findViewById<ImageButton>(R.id.buttonReload).setOnClickListener { sessionManager.reload() }
        buttonMenu.setOnClickListener { showMenu() }

        findViewById<Button>(R.id.homeSearch).setOnClickListener { navigateFromHome(SearchHelper.HOME_URL) }
        findViewById<Button>(R.id.homeForms).setOnClickListener { navigateFromHome("https://forms.google.com/") }
        findViewById<Button>(R.id.homeClassroom).setOnClickListener { navigateFromHome("https://classroom.google.com/") }
        findViewById<Button>(R.id.homeDrive).setOnClickListener { navigateFromHome("https://drive.google.com/") }
        findViewById<Button>(R.id.homeDocs).setOnClickListener { navigateFromHome("https://docs.google.com/") }
        findViewById<Button>(R.id.homeMeet).setOnClickListener {
            maybeRequestMeetPermissions()
            navigateFromHome("https://meet.google.com/")
        }

        findViewById<Button>(R.id.blockedBack).setOnClickListener {
            blockedOverlay.visibility = View.GONE
            if (!hasLoadedPage) showHome()
        }
        findViewById<Button>(R.id.blockedHome).setOnClickListener { showHome() }
        findViewById<Button>(R.id.errorRetry).setOnClickListener {
            errorOverlay.visibility = View.GONE
            lastAttemptedUrl?.let { sessionManager.navigate(it) }
        }
        findViewById<Button>(R.id.errorHome).setOnClickListener { showHome() }

        updateNavigationButtons()
        showHome()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Route through onResume exactly once.
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // History screen returns the picked URL via a new intent.
        intent?.let { HistoryActivity.consumeResultUrl(it)?.let { url -> sessionManager.navigate(url) } }
    }

    override fun onDestroy() {
        sessionManager.destroy()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    @Deprecated("Use OnBackPressedDispatcher in new code; kept lean deliberately")
    override fun onBackPressed() {
        when {
            blockedOverlay.visibility == View.VISIBLE -> {
                blockedOverlay.visibility = View.GONE
                if (!hasLoadedPage) showHome()
            }
            errorOverlay.visibility == View.VISIBLE -> {
                errorOverlay.visibility = View.GONE
                if (!hasLoadedPage) showHome()
            }
            homeOverlay.visibility == View.VISIBLE -> super.onBackPressed()
            canGoBackState -> sessionManager.goBack()
            else -> showHome()
        }
    }

    // -- toolbar ------------------------------------------------------------

    private fun submitAddressBar() {
        val input: String = addressBar.text.toString()
        lastAttemptedUrl = input
        sessionManager.navigate(input)
    }

    private fun navigateFromHome(url: String) {
        lastAttemptedUrl = url
        sessionManager.navigate(url)
    }

    private fun showHome() {
        sessionManager.stop()
        hideAllOverlays()
        homeOverlay.visibility = View.VISIBLE
        // Home is a local launcher, not a web page: no security icon at all
        // (a red warning here would falsely imply something is wrong).
        secureIcon.visibility = View.GONE
        title = getString(R.string.app_name)
    }

    private fun hideAllOverlays() {
        homeOverlay.visibility = View.GONE
        blockedOverlay.visibility = View.GONE
        errorOverlay.visibility = View.GONE
    }

    /** Overflow (⋮) menu: secondary navigation + About. */
    private fun showMenu() {
        val popup = PopupMenu(this, buttonMenu)
        popup.menu.add(MENU_GROUP, MENU_FORWARD, 0, getString(R.string.menu_forward))
            .isEnabled = canGoForwardState
        popup.menu.add(MENU_GROUP, MENU_HOME, 1, getString(R.string.menu_home))
        popup.menu.add(MENU_GROUP, MENU_HISTORY, 2, getString(R.string.menu_history))
        popup.menu.add(MENU_GROUP, MENU_ABOUT, 3, getString(R.string.menu_about))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_FORWARD -> sessionManager.goForward()
                MENU_HOME -> showHome()
                MENU_HISTORY -> startActivity(Intent(this, HistoryActivity::class.java))
                MENU_ABOUT -> startActivity(Intent(this, AboutActivity::class.java))
            }
            true
        }
        popup.show()
    }

    private fun updateNavigationButtons() {
        buttonBack.isEnabled = canGoBackState
        buttonBack.alpha = if (canGoBackState) 1.0f else 0.4f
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
        // page must never replace the home screen or fill the address bar.
        if (url.equals("about:blank", ignoreCase = true)) {
            runOnUiThread { showHome() }
            return
        }
        runOnUiThread {
            pendingUrl = url
            lastPageTitle = null
            hideAllOverlays()
            progressBar.visibility = View.VISIBLE
            progressBar.progress = 0
            if (!addressBar.isFocused) addressBar.setText(url)
            setSecureIndicator(secure = url.lowercase().startsWith("https://"))
        }
    }

    override fun onPageStopped(success: Boolean) {
        runOnUiThread {
            progressBar.visibility = View.GONE
            val url: String = pendingUrl ?: return@runOnUiThread
            if (url.equals("about:blank", ignoreCase = true)) return@runOnUiThread
            if (success) {
                hasLoadedPage = true
                if (NavigationPolicy.decide(url).allowed) {
                    sessionManager.history.record(url, lastPageTitle)
                }
            }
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
            updateNavigationButtons()
        }
    }

    override fun onCanGoForwardChanged(canGoForward: Boolean) {
        runOnUiThread {
            canGoForwardState = canGoForward
        }
    }

    override fun onSecureStatusChanged(secure: Boolean) {
        runOnUiThread { setSecureIndicator(secure) }
    }

    override fun onBlockedTopLevel(url: String, reason: String) {
        runOnUiThread {
            sessionManager.stop()
            hideAllOverlays()
            blockedUrl.text = url.take(300)
            blockedReason.text = reason.take(300)
            blockedOverlay.visibility = View.VISIBLE
            setSecureIndicator(secure = false)
        }
    }

    override fun onNetworkError(url: String?, description: String) {
        runOnUiThread {
            hideAllOverlays()
            errorDetail.text = if (url != null) {
                "${getString(R.string.error_message)}\n\n$url".take(400)
            } else {
                getString(R.string.error_message)
            }
            errorOverlay.visibility = View.VISIBLE
            setSecureIndicator(secure = false)
        }
    }

    override fun onDownloadBlocked(url: String) {
        runOnUiThread {
            Toast.makeText(this, R.string.downloads_disabled, Toast.LENGTH_LONG).show()
        }
    }

    override fun loadInCurrentSession(url: String) {
        // Deferred by contract (never load synchronously inside onNewSession).
        geckoView.post { sessionManager.loadApproved(url) }
    }

    companion object {
        private const val REQUEST_MEET_PERMISSIONS: Int = 1001
        private const val MENU_GROUP: Int = 0
        private const val MENU_FORWARD: Int = 1
        private const val MENU_HOME: Int = 2
        private const val MENU_HISTORY: Int = 3
        private const val MENU_ABOUT: Int = 4
    }
}
