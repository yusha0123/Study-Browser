package com.studybrowser.secure.ui.about

import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.studybrowser.secure.R
import com.studybrowser.secure.ui.common.WindowInsetsHelper

/**
 * About screen: application identity and developer credit.
 */
class AboutActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_about)
        WindowInsetsHelper.applyFullScreenInsets(findViewById(R.id.aboutRoot))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val version: String = try {
            val info = if (android.os.Build.VERSION.SDK_INT >= 33) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            info.versionName ?: "1.0.0"
        } catch (e: PackageManager.NameNotFoundException) {
            "1.0.0"
        }
        findViewById<TextView>(R.id.aboutVersion).text = getString(R.string.about_version, version)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
