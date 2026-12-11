package com.studybrowser.secure.browser

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.studybrowser.secure.security.GoogleAuthIntentPolicy

/**
 * Parses and dispatches only the known Google Play Services device
 * phone-verification intent. A fresh explicit intent is constructed so
 * untrusted URI flags, selectors, arbitrary extras and alternate components
 * are never forwarded to another application.
 */
internal object GoogleAuthIntentHandler {
    data class Request(
        val nativeIntent: Intent,
        val fallbackUrl: String?,
    )

    fun parse(rawUri: String, triggerUri: String?): Request? {
        if (rawUri.length > MAX_INTENT_URI_LENGTH ||
            !rawUri.startsWith("intent://", ignoreCase = true)
        ) {
            return null
        }

        val parsed: Intent = try {
            Intent.parseUri(rawUri, Intent.URI_INTENT_SCHEME)
        } catch (_: Exception) {
            return null
        }
        val data: Uri = parsed.data ?: return null
        val component: ComponentName = parsed.component ?: return null
        if (!GoogleAuthIntentPolicy.supports(
                action = parsed.action,
                packageName = parsed.`package`,
                componentPackageName = component.packageName,
                componentClassName = component.className,
                hasSelector = parsed.selector != null,
                triggerUrl = triggerUri,
                dataUrl = data.toString(),
            )
        ) {
            return null
        }

        val safeFallback: String? = GoogleAuthIntentPolicy.safeFallback(
            dataUrl = data.toString(),
            fallbackUrl = parsed.getStringExtra(BROWSER_FALLBACK_URL),
        )
        // Do not forward the parsed intent: it may contain launch flags or
        // fields supplied by page content. Preserve only the auth request URL
        // and its fixed, package-scoped destination.
        val nativeIntent = Intent(Intent.ACTION_VIEW)
            .setComponent(
                ComponentName(
                    GoogleAuthIntentPolicy.GOOGLE_PLAY_SERVICES_PACKAGE,
                    GoogleAuthIntentPolicy.GOOGLE_AUTH_COMPONENT,
                ),
            )
            .setPackage(GoogleAuthIntentPolicy.GOOGLE_PLAY_SERVICES_PACKAGE)
            .setData(data)
        return Request(nativeIntent, safeFallback)
    }

    /**
     * Resolves and starts only the exact Google component. Resolution and
     * launch can both fail (package removed/disabled or component unavailable);
     * callers should then use the already-validated browser fallback.
     */
    fun launch(context: Context, request: Request): Boolean {
        return try {
            val resolved = context.packageManager.resolveActivity(
                request.nativeIntent,
                PackageManager.MATCH_DEFAULT_ONLY,
            )?.activityInfo ?: return false
            if (resolved.packageName != GoogleAuthIntentPolicy.GOOGLE_PLAY_SERVICES_PACKAGE ||
                resolved.name != GoogleAuthIntentPolicy.GOOGLE_AUTH_COMPONENT
            ) {
                return false
            }
            context.startActivity(request.nativeIntent)
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    private const val BROWSER_FALLBACK_URL: String = "browser_fallback_url"
    private const val MAX_INTENT_URI_LENGTH: Int = 32_768
}
