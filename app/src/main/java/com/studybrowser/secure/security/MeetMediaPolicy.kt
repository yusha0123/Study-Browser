package com.studybrowser.secure.security

/**
 * Pure policy for Google Meet camera/microphone requests.
 *
 * Media capture is only ever considered on the allowlisted Meet host.
 * Android runtime permissions are checked separately by the permission
 * delegate; this object decides the URL side so it stays unit-testable
 * without Android dependencies.
 */
object MeetMediaPolicy {

    /**
     * Returns true only for HTTPS URLs on `meet.google.com` (or its
     * allowlisted subdomains) that also pass the full [NavigationPolicy].
     */
    fun isMediaRequestAllowed(url: String): Boolean {
        val parsed: UrlValidator.Result = UrlValidator.parse(url)
        if (parsed !is UrlValidator.Result.Valid) return false
        val host: String = parsed.host
        if (host != "meet.google.com" && !host.endsWith(".meet.google.com")) {
            return false
        }
        return NavigationPolicy.decide(parsed.url).allowed
    }
}
