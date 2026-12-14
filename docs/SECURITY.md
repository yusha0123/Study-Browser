# Security architecture

## Layers (defense in depth)

```
address bar / link / redirect / popup / iframe / download
        │  (1) UrlValidator ..... HTTPS-only (plus listed internal schemes),
        │                         normalized host, no userinfo/IP/bad ports.
        │                         Returns scheme/host/path ONLY — query and
        │                         fragment are unrepresentable downstream.
        ▼  (2) PolicyEngine ...... explicit block rules (reason: BLOCKED)
        ▼  (3) PolicyEngine ...... explicit allow rules (reason: ALLOWED)
        ▼  (4) PolicyEngine ...... default-deny: unknown ⇒ blocked (reason: DEFAULT_DENY)
        ▼  GeckoView loads the page
```

There is no keyword layer. Decisions use the structured URL (scheme, host,
port, pathname) only. `?q=instagram` cannot block search; `continue=<social>`
cannot allow or block the current request — the nested target is judged when
(and if) the browser actually navigates to it.

Every layer fails closed: any parse error, unknown shape, uninitialized
policy, or exception means *block*, never *allow*.

## Rules file (single source of truth)

All allow/block rules live in **`app/src/main/assets/policy_rules.json`**
(versioned, with `googleBaseDomains` ccTLD list, `blockRules`, `allowRules`).
No hosts, paths, or keywords are scattered in code. Each rule is
`{ id, hosts, paths, resourceTypes }`:

- **hosts**: exact (`accounts.google.com`) or subdomain wildcard
  (`*.google.com` = one-or-more labels with a dot boundary; never matches
  `evilgoogle.com` or `google.com.evil.com`). `{googleBase}` expands to every
  entry in `googleBaseDomains` (google.com, google.co.in, google.co.uk, … —
  40+ country domains, not a hardcoded one).
- **paths**: `any`, or boundary-aware prefixes (`/search` matches `/search`
  and `/search/…`, never `/searchfoo`). A lone `/` matches the exact root
  only, so a www.google rule for `/` does not open `/maps`.
- **resourceTypes**: `any`, `top` (main frame, redirect hop, popup), or `sub`
  (iframe, script, XHR, font, image).

Evaluation: explicit block → explicit allow → default deny. First matching
rule wins; its `id` is logged with the redacted URL (see Auditing).

Key rule groups:

- **Social (block)**: one rule per platform (`block-social-instagram`, …),
  exact + wildcard hosts. Host-based only — no query/path keyword matching.
  (YouTube is no longer in this group — see allow-youtube below.)
- **Open-redirect/proxy (block)**: `google.com/url`, `google.com/amp/*`,
  `translate.google.com`/`translate.goog`, `webcache.googleusercontent.com`,
  `docs.google.com/viewer`, `sites.google.com`, unapproved Google services
  (mail, photos, maps, news, shopping). These are the one place where path
  rules matter — they close proxy-style escapes through allowed hosts.
- **Product (allow, any path, top+sub)**: classroom, docs, drive, meet,
  forms (+forms.gle), calendar, youtube (+youtu.be, youtube-nocookie).
- **Search (allow)**: `www.{googleBase}` top-level restricted to
  `/`, `/search`, `/accounts/`, `/recaptcha/`; subresources unrestricted
  (so the page can load what it needs without opening top-level `/maps`).
- **Auth (allow, any path)**: `accounts.{googleBase}` (+accounts.youtube.com
  SetSID frames), myaccount, login/one/gds/oauth/consent/ogs/security/
  passwords/identitytoolkit/clientauth (+landing: edu/workspace/app).
- **Infra (allow, subresource-only)**: apis, www/content/fonts.googleapis,
  `*.gstatic`, `*.googleusercontent` (webcache blocked above takes
  precedence), clients[0-6].google.com, play.google.com/log, plus YouTube
  playback infra (`*.googlevideo.com`, `*.ytimg.com`, youtubei.googleapis.com).

## Enforcement points (GeckoView wiring)

All in `browser/SecureNavigationDelegate.kt`, the single delegate registered
as Navigation + Content + Progress delegate on the one `GeckoSession`:

| Surface | Callback | Behavior |
|---|---|---|
| Main-frame navigation | `onLoadRequest` | Full policy as `TOP`; DENY + blocked page |
| Redirect hops | `onLoadRequest(isRedirect)` | Target re-decided as a fresh `TOP` request (`RedirectValidator` → `decideRedirect`); failures report `REDIRECT`. `continue=`/`url=` params are never inspected |
| Sub-frames / iframes / subresources | `onSubframeLoadRequest` | Same policy as `SUB` (infra rules apply here); blocked silently, logged |
| Pop-ups, `target=_blank`, `window.open` | `onNewSession` | New sessions are **never created**. Allowed URLs reload in the current session (deferred past the callback, per API contract); disallowed ones show the blocked page |
| Address bar, home buttons, history | `BrowserSessionManager.navigate()` | Policy loads from assets at session setup; input checked as `TOP` *before* `loadUri` is ever called |
| Back/forward | Gecko history | History only contains policy-approved pages; any redirect they trigger re-enters the delegate |
| Downloads / external responses | `onExternalResponse` | Dropped. Downloads are disabled by design; user sees a notice |
| Non-HTTP(S) schemes | `onLoadRequest` via `UrlValidator` | `http:`, `javascript:`, `data:`, `blob:`, `file:`, `fb://`, `market://`, … are denied. Internal `about:blank`, `moz-extension:`, `resource:` are allowed explicitly. The sole external exception is the exact Google Play Services device-phone-verification intent; all other intent URIs are blocked |
| Camera / microphone | `MeetPermissionDelegate` (1.0.2) | Granted only on the allowlisted Meet host with the matching Android permission already granted; camera/mic sources only, never screen share. All other content permissions are denied |
| Network failures, crashes | `onLoadError` / `onCrash` | Load halted; in-app error screen (no raw `about:neterror` leakage) |

## Stored data (1.0.2)

- History records approved pages only and never records any `accounts.*`
  host (accounts.google.com, accounts.google.co.in, accounts.youtube.com —
  sign-in state can appear in query strings).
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
   infrastructure. The rules keep that infrastructure Google-only, but this
   is **not full network isolation**. For kiosk-grade containment, pair
   the app with device-level controls (managed profile / DNS filtering / VPN
   allowlist) — see `docs/RELEASE.md` deployment notes.
2. **Google service A/V.** Camera/mic capture is granted only on the
   allowlisted Meet host via `MeetPermissionDelegate`, and only when the
   matching Android permission is already granted. Screen sharing is never
   granted. Media still only flows to allowlisted Meet hosts.
3. **Content meaning.** The policy gates *where* you can go, not *what*
   approved pages display (e.g. a Google Doc could contain a written-out
   instagram.com link — clicking it is still blocked on navigation).
4. **Unverified hosts.** The rules cover hosts observed in login/product
   flows plus the documented infra set. If Google introduces a genuinely new
   auth/infra host (new label, new ccTLD), it fails closed until added to
   `policy_rules.json` — the login checklist in `docs/TESTING.md` catches
   this, and the fix is one rules-file entry (see below).

## Auditing

- Logcat tag **`StudyBrowserPolicy`**: every decision logs the request type
  (`TOP`/`SUB`), verdict, category, matched `ruleId`, and the redacted URL
  (`scheme://host` — paths, queries, fragments omitted; auth URLs may carry
  secrets). Example:
  `decide type=TOP verdict=BLOCK category=BLOCKED rule=block-social-instagram url=https://instagram.com`
- Policy code is pure JVM (`java.net` only, no Android APIs) so the entire
  suite runs as local unit tests: `:app:testDebugUnitTest`.

## Adding an approved service (one rules-file entry)

1. Reproduce the breakage, capture the exact blocked host from logcat
   (`rule=-` with `DEFAULT_DENY`).
2. Confirm the host is Google-controlled infrastructure (WHOIS/TLS cert,
   official docs) **and** required for an approved educational flow.
3. Add the narrowest entry to `app/src/main/assets/policy_rules.json`:
   exact host preferred; `*.` wildcard only for per-user/per-document
   Google subdomains; `top` vs `sub` per the resource table above; `paths`
   narrowed when the host serves mixed content (see www.google).
4. Add a positive test in `NavigationPolicyTest` + a shape test in
   `PolicyRulesTest` if new syntax is used.
5. Re-run the full suite and the `docs/TESTING.md` functionality checklist.
