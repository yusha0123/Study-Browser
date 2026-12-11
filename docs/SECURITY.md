# Security architecture

## Layers (defense in depth)

```
address bar / link / redirect / popup / iframe / download
        │  (1) UrlValidator ......... HTTPS-only, normalized host, no IP/creds/ports
        ▼  (2) SocialMediaBlocklist . explicit social host denylist (reason: DENYLIST_DOMAIN)
        ▼  (3) SocialMediaBlocklist . tokenized keyword scan (reason: KEYWORD)
        ▼  (4) DomainAllowlist ..... default-deny: unknown ⇒ blocked (reason: DEFAULT_DENY)
        ▼  GeckoView loads the page
```

The keyword layer can only **add** blocks; it can never override a deny.
Every layer fails closed: any parse error, unknown shape, or exception means
*block*, never *allow*.

## Enforcement points (GeckoView wiring)

All in `browser/SecureNavigationDelegate.kt`, the single delegate registered
as Navigation + Content + Progress delegate on the one `GeckoSession`:

| Surface | Callback | Behavior |
|---|---|---|
| Main-frame navigation | `onLoadRequest` | Full `NavigationPolicy.decide()`; DENY + blocked page |
| Redirect hops | `onLoadRequest(isRedirect)` | Target re-decided **plus** nested-URL inspection (`RedirectValidator`) |
| Sub-frames / iframes | `onSubframeLoadRequest` | Same policy; blocked silently (page keeps working), logged |
| Pop-ups, `target=_blank`, `window.open` | `onNewSession` | New sessions are **never created**. Allowed URLs reload in the current session (deferred past the callback, per API contract); disallowed ones show the blocked page |
| Address bar, home buttons, history | `BrowserSessionManager.navigate()` | Policy-checked *before* `loadUri` is ever called |
| Back/forward | Gecko history | History only contains policy-approved pages; any redirect they trigger re-enters the delegate |
| Downloads / external responses | `onExternalResponse` | Dropped. Downloads are disabled by design; user sees a notice |
| Non-HTTP(S) schemes | `onLoadRequest` via `UrlValidator` | `javascript:`, `data:`, `file:`, `fb://`, `market://`, … are denied. The sole exception is an exact Google Play Services device-phone-verification intent, reconstructed as an explicit component; all other intent URIs are blocked. |
| Camera / microphone | `MeetPermissionDelegate` (1.0.2) | Granted only on the allowlisted Meet host with the matching Android permission already granted; camera/mic sources only, never screen share. All other content permissions are denied. |
| Network failures, crashes | `onLoadError` / `onCrash` | Load halted; in-app error screen (no raw `about:neterror` leakage) |

## Stored data (1.0.2)

- History records approved pages only and never records
  `accounts.google.com` (sign-in state can appear in query strings).
- `android:allowBackup="false"`: history and settings stay on the device
  and are not included in cloud backup.
- Settings stores one durable UI choice (desktop site) in private
  `SharedPreferences`; no browsing URLs are written there.

## What is NOT claimed (honest limitations)

1. **Subresource completeness.** Top-level frames, redirects, pop-ups and
   known iframe loads are gated. GeckoView does not expose a full
   webRequest-style filter for *every* byte the engine fetches (service
   workers, speculative preconnections, WebRTC/STUN for Meet media). A
   determined page on an *allowed* host could still talk to that host's
   infrastructure. The allowlist keeps that infrastructure Google-only, but
   this is **not full network isolation**. For kiosk-grade containment, pair
   the app with device-level controls (managed profile / DNS filtering / VPN
   allowlist) — see `docs/RELEASE.md` deployment notes.
2. **Google service A/V.** Camera/mic capture is granted only on the
   allowlisted Meet host via `MeetPermissionDelegate`, and only when the
   matching Android permission is already granted. Screen sharing is never
   granted. Media still only flows to allowlisted Meet hosts.
3. **Search-query keywords.** The keyword layer applies uniformly, including
   to `www.google.com/search?q=…`. Searching for a social platform's *name*
   is therefore blocked on the results page. This is intentional (spec:
   keywords in query parameters) — users search with non-brand terms instead.
4. **Content meaning.** The policy gates *where* you can go, not *what*
   approved pages display (e.g. a Google Doc could contain a written-out
   instagram.com link — clicking it is still blocked on navigation).

## Auditing

- Logcat tag **`StudyBrowserPolicy`**: decisions log only a URL's scheme and
  host plus its category. Paths, queries and fragments are omitted because
  authentication URLs may contain sensitive state or tokens. Subresource
  blocks are logged at INFO.
- Policy code is pure JVM (`java.net` only, no Android APIs) so the entire
  suite runs as local unit tests: `:app:testDebugUnitTest`.

## Adding a dependency domain (strict procedure)

Google pages sometimes need a new host (fonts, APIs, previews). Never add a
broad wildcard. For each candidate host:

1. Reproduce the breakage, capture the exact blocked host from logcat.
2. Confirm the host is Google-controlled infrastructure (WHOIS/TLS cert,
   official docs) **and** required for an approved educational flow.
3. Add the narrowest entry to `config/AllowedDomains.kt` (exact host
   preferred; suffix rule only for per-user Google subdomains) with a dated
   justification comment.
4. Add a positive test in `DomainAllowlistTest` + an end-to-end case in
   `NavigationPolicyTest`.
5. Re-run the full suite and the `docs/TESTING.md` functionality checklist.

## Keyword-layer tuning

- `security/SocialMediaBlocklist.kt#KEYWORDS` — whole-token set, min length 3
  by construction. Single letters (`x`) and 2-letter codes (`qq`, `vk`) are
  enforced **only** as exact hosts to avoid false positives (`exchange`,
  `snapdragon` stay usable).
- Matching is lowercase + up-to-3× percent-decoded + tokenized on
  non-alphanumerics, so `%69nstagram`, `%2569nstagram` and `INSTAGRAM` are all
  caught, while substrings inside longer words are not.
- Narrow host exemption (`NavigationPolicy`): `accounts.google.com` skips the
  keyword layer because Google's own login state names other properties
  (`CheckCookie?checkedDomains=youtube`, `flowName=GlifWebSignIn`). No
  navigation can result from a parameter value; nested redirect targets
  (`continue`, `url`, …) are still re-validated, so an exempt-host redirect
  smuggling a social URL is still blocked as REDIRECT. No other host is
  exempt — the same token on `www.google.com` still blocks as KEYWORD.
- Google authentication hosts (`security/GoogleAuthHosts.kt`): the policy
  recognises the *class* of Google-owned sign-in / landing infrastructure
  (`accounts.google.com`, `login.google.com`, `gds.google.com`, `one.google.com`,
  `oauth.google.com`, `consent.google.com`, `ogs.google.com`, `security.google.com`,
  `passwords.google.com`, `identitytoolkit.google.com`, plus the root
  `google.com` and any future Google-owned label matching the same auth
  family). A host qualifies only when it is exactly `google.com` or ends
  with `.google.com` (exact domain boundary —
  `accounts.google.com.evil.com` does not match) AND has a known auth
  role. These hosts pass as `GOOGLE_AUTH_TRANSITION` even when they are
  not in the education allowlist, so Google login flows complete without
  needing to track every Google endpoint. The keyword layer is also
  skipped on those hosts (same reason as above). This never opens
  general-purpose Google traffic — search, mail, play, photos, youtube,
  etc. are still decided by the education allowlist.
- Redirect-chain extraction (`security/RedirectValidator.kt`) peels nested
  `continue`/`url`/`redirect`/… parameters **recursively** (up to a
  depth cap of 4, to prevent abusive chains from exhausting the
  extractor), so Google's multi-level-encoded login chains (`continue%253D…`,
  `continue%25253D…`, …) work without opening the door to arbitrary
  redirects.
