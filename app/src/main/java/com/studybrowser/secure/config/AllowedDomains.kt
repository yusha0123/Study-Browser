package com.studybrowser.secure.config

/**
 * Central website allowlist for Study Browser (default-deny).
 *
 * A navigation is permitted ONLY when its normalized HTTPS hostname matches
 * [EXACT_HOSTS] or one of the narrowly scoped [SUFFIX_RULES].
 * Everything else is blocked, including subdomains that merely *contain* an
 * approved name (e.g. `google.com.evil.com`).
 *
 * Why each entry exists:
 *
 * Education entry points (user-visible):
 * - `google.com`, `www.google.com` — Google Search. The address bar sends
 *   plain query text to `www.google.com/search`; the bare domain covers
 *   users who type `google.com`.
 * - `forms.google.com` — Google Forms listing, editing and responses.
 * - `forms.gle` — Google's official Forms share-link shortener
 *   (`forms.gle/<id>`). Shared form links use this host, never
 *   `forms.google.com`, so without it every shared form is unreachable.
 *   It serves only short-link redirects into `docs.google.com/forms`
 *   (itself allowlisted); each redirect hop is re-validated independently,
 *   so allowing the host cannot smuggle in another destination.
 * - `classroom.google.com` — Google Classroom courses and coursework.
 * - `drive.google.com` — Google Drive file browsing and previews.
 * - `docs.google.com` — Docs/Sheets/Slides viewing and editing.
 * - `meet.google.com` — Google Meet conferencing.
 *
 * Authentication (required by all of the above; verified during login-flow
 * testing — without it sign-in redirects fail):
 * - `accounts.google.com` — Google sign-in, session selection, OAuth consent.
 *
 * Redirect landing pages (Google sends signed-out users here instead of the
 * app directly; blocking them breaks the home tiles):
 * - `edu.google.com` — Google for Education hub. Classroom's signed-out
 *   redirect chain (`classroom.google.com` → `accounts.google.com` →
 *   `edu.google.com/.../classroom/`) lands here.
 * - `workspace.google.com` — Google Workspace hub. Drive/Meet fall back to
 *   this marketing/landing page when no session exists.
 * - `app.google.com` — Google app host observed as a Meet redirect target.
 *
 * Static assets / APIs (required for the pages above to render and function;
 * each was added only after observing a blocked subresource break a page):
 * - `apis.google.com` — Google JS API loader (`apis.google.com/js/...`)
 *   used by Classroom/Drive front-ends.
 * - `content.googleapis.com` — Drive/Docs REST back-ends.
 * - `ssl.gstatic.com`, `www.gstatic.com` — static JS/CSS bundles shared by
 *   Google apps.
 * - `fonts.googleapis.com`, `fonts.gstatic.com` — web fonts used by
 *   Classroom/Forms/Docs (cosmetic, but cheap to allow: both are
 *   Google-controlled static hosts).
 *
 * Scoped suffixes (Google-controlled infrastructure that serves
 * per-user/per-document subdomains, so exact enumeration is impossible):
 * - `.googleusercontent.com` — avatars, Drive/Docs image previews and
 *   thumbnails (`lh3.googleusercontent.com`, …). All subdomains are served
 *   by Google; user content here is inert without an accompanying Google
 *   app page, which itself must be allowlisted.
 * - `.gstatic.com` — additional Google static-content subdomains.
 * - `.meet.google.com`, `.classroom.google.com`, `.docs.google.com`,
 *   `.drive.google.com` — future per-region/per-document subdomains of
 *   already-approved services.
 *
 * Deliberately NOT allowed (explicitly blocked by the denylist even though
 * they are Google-owned): `mail.google.com` (Gmail), `play.google.com`
 * (Play), `photos.google.com` (Photos), `youtube.com`, `youtu.be`,
 * `googlevideo.com`, `ytimg.com` (YouTube incl. its CDN and embeds).
 */
object AllowedDomains {

    /** Hostnames matched exactly (after normalization: lowercase, no trailing dot, punycode). */
    val EXACT_HOSTS: Set<String> = setOf(
        "google.com",
        "www.google.com",
        "accounts.google.com",
        "forms.google.com",
        "forms.gle",
        "classroom.google.com",
        "drive.google.com",
        "docs.google.com",
        "meet.google.com",
        "apis.google.com",
        "content.googleapis.com",
        "ssl.gstatic.com",
        "www.gstatic.com",
        "fonts.googleapis.com",
        "fonts.gstatic.com",
        "edu.google.com",
        "workspace.google.com",
        "app.google.com",
    )

    /**
     * Suffix rules, each starting with a dot. `host` matches when it ends
     * with the suffix AND has a non-empty owner prefix (so `evil.com` can
     * never match `.googleusercontent.com`, and the suffix alone never matches).
     */
    val SUFFIX_RULES: List<String> = listOf(
        ".googleusercontent.com",
        ".gstatic.com",
        ".meet.google.com",
        ".classroom.google.com",
        ".docs.google.com",
        ".drive.google.com",
    )

    /** Returns true only for exact or suffix-rule matches. Never substring matching. */
    fun isAllowed(normalizedHost: String): Boolean {
        if (EXACT_HOSTS.contains(normalizedHost)) return true
        for (suffix in SUFFIX_RULES) {
            if (normalizedHost.endsWith(suffix) &&
                normalizedHost.length > suffix.length
            ) {
                return true
            }
        }
        return false
    }
}
