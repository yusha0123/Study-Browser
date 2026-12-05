# Testing

## Verified 2026-12-05 (this machine)

- Unit suite: **91 tests, 0 failures** (`:app:testDebugUnitTest`).
- Emulator `Medium_Phone_API_37.0` (API 37, Play Store): debug APK installed
  and exercised — Google Search home button, address-bar navigation, live
  search results, blocked page for `instagram.com` (KEYWORD) and
  `youtube.com` (DENYLIST_DOMAIN), on-device subresource block logged
  (`ep2.adtrafficquality.google`, DEFAULT_DENY), history record + clear.
- Release path: `:app:assembleRelease` succeeds unsigned (R8 + resource
  shrinking on); signed-APK procedure in `docs/RELEASE.md` is documented
  but the key itself is (correctly) not created here.

## Automated security tests (run on every change)

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot"
.\gradlew.bat :app:testDebugUnitTest
# report: app\build\reports\tests\testDebugUnitTest\index.html
```

| File | Covers |
|---|---|
| `UrlValidatorTest` | HTTPS-only, scheme rejection, credentials, IPs, ports, trailing dots, IDN homographs, malformed input |
| `DomainAllowlistTest` | Six entry points, auth/static deps, suffix scoping, lookalike & unrelated-Google rejection |
| `SocialMediaBlocklistTest` | All ~28 required platforms + shorteners/CDNs, subdomain matching, keyword scan incl. double-encoding, boundary-awareness (`exchange`/`snapdragon` safe) |
| `NavigationPolicyTest` | The full required accept/block table, redirects, pop-ups/new tabs, external intents, IPs, Forms-auth flows |
| `RedirectValidatorTest` | Nested-URL extraction (`continue`, `url`, schemeless hosts), redirect allow/block |
| `SearchHelperTest` | Query→Google-Search mapping, bare-host upgrade, explicit-`http` preserved-for-blocking, credential-like input never navigates |

## Manual functionality checklist (emulator, Play-store image)

Sign in with a Google test account, then verify each flow end-to-end:

1. **Search:** type `photosynthesis` → results on `www.google.com/search`.
2. **Forms:** open a form link, fill and submit; confirm the response page.
3. **Classroom:** open `classroom.google.com`, list courses, open one.
4. **Drive:** browse folders, preview a PDF/image.
5. **Docs:** open a doc, type and confirm it saves.
6. **Meet:** join a test meeting (camera/mic grant when asked).
7. **Blocking:** visit `instagram.com`, `youtube.com`, `twitter.com`,
   `google.com.instagram.com`, `google-login-example.com` → blocked page with a
   reason each time. Type `javascript:alert(1)` and `file:///etc/passwd` →
   blocked. Click an external-looking link inside Docs → blocked, app stays.
8. **Pop-ups:** on Classroom, trigger any `target=_blank` link → opens
   in-session if approved, blocked page if not; no second window/task.
9. **Offline:** enable airplane mode, load a page → error screen with Retry.
10. **History:** open History, re-open an entry, clear it.

## Manual release-candidate gate

- [ ] Full unit suite green.
- [ ] Checklist above passes on a cold-booted emulator.
- [ ] `docs/SECURITY.md` "Adding a dependency domain" followed for any new host
      (with tests + justification comment).
- [ ] `versionCode` bumped, release APK installed over the previous release
      without uninstall (see `docs/RELEASE.md`).
