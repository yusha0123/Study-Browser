package com.studybrowser.secure

import android.app.Application

/**
 * Application entry point for Study Browser.
 *
 * Holds no browsing state itself: the single [GeckoRuntime] lives in
 * [com.studybrowser.secure.browser.BrowserSessionManager] so it is created
 * once per process, as required by GeckoView.
 */
class StudyBrowserApp : Application()
