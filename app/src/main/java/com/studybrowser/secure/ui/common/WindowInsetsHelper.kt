package com.studybrowser.secure.ui.common

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * System-bar inset handling for edge-to-edge layouts.
 *
 * Android 15+ enforces edge-to-edge for apps targeting SDK 35+ (we target
 * 37), so the status/navigation bars are transparent overlays. Without
 * explicit handling the toolbar draws underneath the status bar (see the
 * overlap bug). This helper pads views by the *dynamic* system-bar insets —
 * never hardcoded heights — and recomputes from the initial padding on every
 * dispatch so insets are applied exactly once (no accumulation on rotation,
 * keyboard show/hide, or re-dispatch).
 */
object WindowInsetsHelper {

    /**
     * Pads [toolbar] with the top/side system-bar insets (status bar height,
     * display cutout) and [content] with the bottom/side insets (gesture /
     * three-button nav bar). The toolbar keeps its own background, so the
     * status-bar area visually extends the toolbar color.
     */
    fun applyToolbarAndContentInsets(toolbar: View, content: View) {
        val initialToolbarTop = toolbar.paddingTop
        val initialToolbarLeft = toolbar.paddingLeft
        val initialToolbarRight = toolbar.paddingRight
        val initialToolbarBottom = toolbar.paddingBottom
        val initialContentTop = content.paddingTop
        val initialContentLeft = content.paddingLeft
        val initialContentRight = content.paddingRight
        val initialContentBottom = content.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(toolbar) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout(),
            )
            toolbar.setPadding(
                initialToolbarLeft + bars.left,
                initialToolbarTop + bars.top,
                initialToolbarRight + bars.right,
                initialToolbarBottom,
            )
            content.setPadding(
                initialContentLeft + bars.left,
                initialContentTop,
                initialContentRight + bars.right,
                initialContentBottom + bars.bottom,
            )
            insets
        }
        ViewCompat.requestApplyInsets(toolbar)
    }

    /**
     * Pads a single full-screen view (e.g. the About ScrollView) with the
     * top/side/bottom system-bar insets.
     */
    fun applyFullScreenInsets(view: View) {
        val initialTop = view.paddingTop
        val initialLeft = view.paddingLeft
        val initialRight = view.paddingRight
        val initialBottom = view.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout(),
            )
            view.setPadding(
                initialLeft + bars.left,
                initialTop + bars.top,
                initialRight + bars.right,
                initialBottom + bars.bottom,
            )
            insets
        }
        ViewCompat.requestApplyInsets(view)
    }
}
