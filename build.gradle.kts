// Top-level build file for Study Browser.
//
// This project builds a completely independent Android application.
// It consumes Mozilla GeckoView as a binary Maven dependency (MPL 2.0)
// and does NOT vendor or fork the Firefox codebase.
// See LICENSE-NOTICE.md for attribution and license obligations.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
}
