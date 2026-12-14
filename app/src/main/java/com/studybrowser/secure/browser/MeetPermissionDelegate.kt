package com.studybrowser.secure.browser

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.studybrowser.secure.security.MeetMediaPolicy
import com.studybrowser.secure.security.NavigationPolicy
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession

/**
 * Bridges GeckoView media prompts to Android runtime permissions.
 *
 * Previous releases requested CAMERA/RECORD_AUDIO at the Android level but
 * never installed a [GeckoSession.PermissionDelegate], so the engine's
 * default (`reject()`) silently broke Meet audio/video. This delegate grants
 * camera/microphone capture only when all of these hold:
 *
 * - the requesting page is the allowlisted Meet host ([MeetMediaPolicy]);
 * - the corresponding Android permission is already granted;
 * - the requested source is a real camera/microphone (never screen share).
 *
 * Every other media or content permission is denied, preserving the
 * previous fail-closed behavior for all other sites and permission types.
 */
class MeetPermissionDelegate(
    private val appContext: Context,
) : GeckoSession.PermissionDelegate {

    override fun onAndroidPermissionsRequest(
        session: GeckoSession,
        permissions: Array<out String>?,
        callback: GeckoSession.PermissionDelegate.Callback,
    ) {
        val requested: List<String> = permissions?.toList().orEmpty()
        if (requested.isEmpty()) {
            callback.reject()
            return
        }
        val known: Set<String> = setOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
        )
        if (!requested.all { known.contains(it) }) {
            callback.reject()
            return
        }
        val allGranted: Boolean = requested.all {
            ContextCompat.checkSelfPermission(appContext, it) ==
                PackageManager.PERMISSION_GRANTED
        }
        if (allGranted) callback.grant() else callback.reject()
    }

    override fun onMediaPermissionRequest(
        session: GeckoSession,
        uri: String,
        video: Array<GeckoSession.PermissionDelegate.MediaSource>?,
        audio: Array<GeckoSession.PermissionDelegate.MediaSource>?,
        callback: GeckoSession.PermissionDelegate.MediaCallback,
    ) {
        if (!MeetMediaPolicy.isMediaRequestAllowed(uri)) {
            Log.i(NavigationPolicy.LOG_TAG, "Media denied: not a Meet page")
            callback.reject()
            return
        }
        val wantsVideo: Boolean = !video.isNullOrEmpty()
        val wantsAudio: Boolean = !audio.isNullOrEmpty()
        if (!wantsVideo && !wantsAudio) {
            callback.reject()
            return
        }
        // Never allow screen/audio-capture sharing; Meet calls need only the
        // physical camera and microphone.
        val videoOk: Boolean = video?.all {
            it.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_CAMERA
        } ?: true
        val audioOk: Boolean = audio?.all {
            it.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_MICROPHONE
        } ?: true
        if (!videoOk || !audioOk) {
            Log.i(NavigationPolicy.LOG_TAG, "Media denied: unsupported source type")
            callback.reject()
            return
        }
        if (wantsVideo && !hasPermission(Manifest.permission.CAMERA)) {
            callback.reject()
            return
        }
        if (wantsAudio && !hasPermission(Manifest.permission.RECORD_AUDIO)) {
            callback.reject()
            return
        }
        callback.grant(video?.firstOrNull(), audio?.firstOrNull())
    }

    override fun onContentPermissionRequest(
        session: GeckoSession,
        perm: GeckoSession.PermissionDelegate.ContentPermission,
    ): GeckoResult<Int>? {
        // Fail closed, matching the previous no-delegate behavior where every
        // content permission was denied.
        return GeckoResult.fromValue(
            GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY,
        )
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) ==
            PackageManager.PERMISSION_GRANTED
}
