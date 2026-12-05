// Top-level build file for Study Browser.
//
// This project builds a completely independent Android application.
// It consumes Mozilla GeckoView as a binary Maven dependency (MPL 2.0)
// and does NOT vendor or fork the Firefox codebase.
// See LICENSE-NOTICE.md for attribution and license obligations.
//
// AGP 9 provides built-in Kotlin: the kotlin-android plugin is intentionally
// NOT applied. AGP's default KGP (2.2.x) is older than the kotlin-stdlib
// pulled in transitively by AndroidX/GeckoView, so the compiler version is
// pinned here to match (see "Choose a Kotlin Gradle plugin version" in the
// AGP built-in-Kotlin migration guide).
buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
}
