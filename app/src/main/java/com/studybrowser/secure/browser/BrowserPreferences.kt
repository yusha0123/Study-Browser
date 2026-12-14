package com.studybrowser.secure.browser

import android.content.Context
import android.content.SharedPreferences

/**
 * Durable user preferences for 1.0.2.
 *
 * Only stores small, non-sensitive UI choices. Browsing history stays in
 * [BrowserHistory]; authentication URLs are never written here.
 */
class BrowserPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isDesktopMode(): Boolean =
        prefs.getBoolean(KEY_DESKTOP_MODE, false)

    fun setDesktopMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DESKTOP_MODE, enabled).apply()
    }

    companion object {
        private const val PREFS_NAME: String = "study_browser_settings"
        const val KEY_DESKTOP_MODE: String = "desktop_mode"
    }
}
