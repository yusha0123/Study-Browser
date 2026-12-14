package com.studybrowser.secure.security

import java.net.URI

/**
 * Narrow policy for Google's device-phone-verification deep link.
 *
 * This does not authorize arbitrary external intents. It only recognizes the
 * exact Google Play Services action/component and an HTTPS URL on the
 * allowlisted accounts.google.com endpoint. The URL still passes the normal
 * Study Browser policy before either native dispatch or fallback.
 */
internal object GoogleAuthIntentPolicy {
    const val GOOGLE_PLAY_SERVICES_PACKAGE: String = "com.google.android.gms"
    const val GOOGLE_AUTH_COMPONENT: String =
        "com.google.android.gms.auth.aang.impl.deeplink.DeepLinkActivity"
    const val DEVICE_VERIFICATION_PATH: String = "/devicephoneverification/begin"

    fun supports(
        action: String?,
        packageName: String?,
        componentPackageName: String?,
        componentClassName: String?,
        hasSelector: Boolean,
        triggerUrl: String?,
        dataUrl: String?,
    ): Boolean {
        if (action != "android.intent.action.VIEW") return false
        if (packageName != GOOGLE_PLAY_SERVICES_PACKAGE) return false
        if (componentPackageName != GOOGLE_PLAY_SERVICES_PACKAGE) return false
        if (componentClassName != GOOGLE_AUTH_COMPONENT) return false
        if (hasSelector) return false

        // An unrelated approved page must not be able to launch this
        // component by constructing a matching intent URI.
        val trigger: UrlValidator.Result =
            UrlValidator.parse(triggerUrl ?: return false)
        if (trigger !is UrlValidator.Result.Valid ||
            trigger.host != "accounts.google.com" ||
            !NavigationPolicy.decide(trigger.url).allowed
        ) {
            return false
        }

        val data: UrlValidator.Result = UrlValidator.parse(dataUrl ?: return false)
        if (data !is UrlValidator.Result.Valid || data.host != "accounts.google.com") {
            return false
        }
        val uri: URI = runCatching { URI(data.url) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true) ||
            uri.rawPath != DEVICE_VERIFICATION_PATH
        ) {
            return false
        }
        return NavigationPolicy.decide(data.url).allowed
    }

    /**
     * Only accept Google's same-endpoint HTTPS browser fallback. Redirect
     * validation inspects nested URL parameters as well as the target host.
     */
    fun safeFallback(dataUrl: String, fallbackUrl: String?): String? {
        val fallback: String = fallbackUrl?.takeIf { it.length <= 16_384 } ?: return null
        val source: UrlValidator.Result = UrlValidator.parse(dataUrl)
        val target: UrlValidator.Result = UrlValidator.parse(fallback)
        if (source !is UrlValidator.Result.Valid ||
            target !is UrlValidator.Result.Valid ||
            source.host != "accounts.google.com" ||
            target.host != "accounts.google.com"
        ) {
            return null
        }
        val targetUri: URI = runCatching { URI(target.url) }.getOrNull() ?: return null
        if (!targetUri.scheme.equals("https", ignoreCase = true) ||
            targetUri.rawPath != DEVICE_VERIFICATION_PATH
        ) {
            return null
        }
        return fallback.takeIf {
            NavigationPolicy.decideRedirect(source.url, it).allowed
        }
    }
}
