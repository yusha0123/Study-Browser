package com.studybrowser.secure.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleAuthIntentPolicyTest {
    private val endpoint =
        "https://accounts.google.com/devicephoneverification/begin?flow=signin"

    private fun supported(
        action: String? = "android.intent.action.VIEW",
        packageName: String? = GoogleAuthIntentPolicy.GOOGLE_PLAY_SERVICES_PACKAGE,
        componentPackage: String? = GoogleAuthIntentPolicy.GOOGLE_PLAY_SERVICES_PACKAGE,
        component: String? = GoogleAuthIntentPolicy.GOOGLE_AUTH_COMPONENT,
        hasSelector: Boolean = false,
        triggerUrl: String? = "https://accounts.google.com/ServiceLogin",
        dataUrl: String? = endpoint,
    ): Boolean = GoogleAuthIntentPolicy.supports(
        action,
        packageName,
        componentPackage,
        component,
        hasSelector,
        triggerUrl,
        dataUrl,
    )

    @Test
    fun `accepts only the exact google device verification route`() {
        assertTrue(supported())
        assertFalse(supported(packageName = "com.example.attacker"))
        assertFalse(supported(componentPackage = "com.example.attacker"))
        assertFalse(supported(component = "com.example.AttackerActivity"))
        assertFalse(supported(action = "android.intent.action.MAIN"))
        assertFalse(supported(hasSelector = true))
        assertFalse(supported(triggerUrl = "https://classroom.google.com/"))
        assertFalse(supported(triggerUrl = null))
        assertFalse(supported(dataUrl = "https://accounts.google.com.evil.example/devicephoneverification/begin"))
        assertFalse(supported(dataUrl = "https://accounts.google.com/other"))
        assertFalse(supported(dataUrl = "http://accounts.google.com/devicephoneverification/begin"))
        assertFalse(supported(dataUrl = "https://classroom.google.com/devicephoneverification/begin"))
        assertFalse(supported(dataUrl = "intent://accounts.google.com/devicephoneverification/begin"))
    }

    @Test
    fun `fallback is limited to policy-approved https verification endpoint`() {
        assertEquals(
            endpoint,
            GoogleAuthIntentPolicy.safeFallback(endpoint, endpoint),
        )
        assertNull(
            GoogleAuthIntentPolicy.safeFallback(
                endpoint,
                "https://facebook.com/devicephoneverification/begin",
            ),
        )
        assertNull(
            GoogleAuthIntentPolicy.safeFallback(
                endpoint,
                "http://accounts.google.com/devicephoneverification/begin",
            ),
        )
        assertNull(
            GoogleAuthIntentPolicy.safeFallback(
                endpoint,
                "https://accounts.google.com/other",
            ),
        )
        assertNull(
            GoogleAuthIntentPolicy.safeFallback(
                endpoint,
                "https://accounts.google.com/devicephoneverification/begin?continue=https://instagram.com/",
            ),
        )
    }

    @Test
    fun `diagnostic url summary excludes path query and fragment`() {
        val summary = UrlValidator.safeLogUrl(
            "https://accounts.google.com/devicephoneverification/begin?token=secret#state",
        )
        assertEquals("https://accounts.google.com", summary)
        assertFalse(summary.contains("secret"))
        assertFalse(summary.contains("state"))
    }
}
