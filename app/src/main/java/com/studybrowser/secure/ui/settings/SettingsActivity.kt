package com.studybrowser.secure.ui.settings

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import com.studybrowser.secure.R
import com.studybrowser.secure.browser.BrowserHistory
import com.studybrowser.secure.browser.BrowserPreferences
import com.studybrowser.secure.ui.about.AboutActivity
import com.studybrowser.secure.ui.common.WindowInsetsHelper

/**
 * Minimal 1.0.2 settings: durable browsing choice, local data controls,
 * and a read-only security explanation.
 *
 * No whitelist editing, no search-engine choice, no JavaScript toggle:
 * those would conflict with the approved-sites-only model.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var preferences: BrowserPreferences
    private lateinit var desktopSwitch: SwitchMaterial

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_settings)
        WindowInsetsHelper.applyToolbarAndContentInsets(
            findViewById(R.id.settingsToolbar),
            findViewById(R.id.settingsContent),
        )

        preferences = BrowserPreferences(this)
        desktopSwitch = findViewById(R.id.settingsDesktopSwitch)
        desktopSwitch.isChecked = preferences.isDesktopMode()
        desktopSwitch.setOnCheckedChangeListener { _, checked ->
            preferences.setDesktopMode(checked)
        }

        findViewById<View>(R.id.settingsBack).setOnClickListener { finish() }

        findViewById<View>(R.id.settingsClearHistory).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.history_clear_title)
                .setMessage(R.string.history_clear_message)
                .setPositiveButton(R.string.history_clear_yes) { _, _ ->
                    BrowserHistory(this).clear()
                    Toast.makeText(this, R.string.history_cleared, Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        findViewById<View>(R.id.settingsAbout).setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }

        findViewById<TextView>(R.id.settingsVersion).text =
            getString(R.string.about_version, packageVersion())
    }

    private fun packageVersion(): String {
        return try {
            val info = if (android.os.Build.VERSION.SDK_INT >= 33) {
                packageManager.getPackageInfo(
                    packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            info.versionName ?: getString(R.string.settings_version_unknown)
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            getString(R.string.settings_version_unknown)
        }
    }
}
