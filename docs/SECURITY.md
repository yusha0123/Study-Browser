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
| Non-HTTP(S) schemes | `onLoadRequest` via `UrlValidator` | `javascript:`, `data:`, `file:`, `intent:`, `fb://`, `market://`, … all denied — the app **never** fires an external `ACTION_VIEW` intent |
| Network failures, crashes | `onLoadError` / `onCrash` | Load halted; in-app error screen (no raw `about:neterror` leakage) |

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
2. **Google service A/V.** Camera/mic permissions are requested for Meet, but
   content permission prompts use GeckoView defaults; if Meet media fails on a
   given device, that is a documented limitation, not a policy hole (media
   still only flows to allowlisted Meet hosts).
3. **Search-query keywords.** The keyword layer applies uniformly, including
   to `www.google.com/search?q=…`. Searching for a social platform's *name*
   is therefore blocked on the results page. This is intentional (spec:
   keywords in query parameters) — users search with non-brand terms instead.
4. **Content meaning.** The policy gates *where* you can go, not *what*
   approved pages display (e.g. a Google Doc could contain a written-out
   instagram.com link — clicking it is still blocked on navigation).

## Auditing

- Logcat tag **`StudyBrowserPolicy`**: every decision logs
  `url + category + reason`. Subresource blocks are logged at INFO.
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
