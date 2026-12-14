# Testing

## Verified 2026-12-05 (this machine)

- Unit suite: `:app:testDebugUnitTest` — 73 tests, 0 failures (see table below).
- Emulator `Medium_Phone_API_37.0` (API 37, Play Store): debug APK installed
  and exercised — Google Search home button, address-bar navigation, live
  search results, blocked page for `instagram.com` (BLOCKED, rule=block-social-instagram), on-device subresource block logged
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
| `UrlValidatorTest` | HTTPS-only, scheme rejection, credentials, IPs, ports, trailing dots, IDN homographs, malformed input, path extraction |
| `PolicyRulesTest` | Rules-file shape (version, ccTLD list), template expansion, wildcard label boundaries, root-only `/` semantics |
| `NavigationPolicyTest` | Phase 3 acceptance table: social block, `?q=instagram` allowed, SetSID/ccTLD, `continue=` ignored, spoofs, normalization, `/url`/translate/webcache/viewer blocks, http/IDN, products, 3000+ char query parity, redirect chains, infra sub-only, ccTLD accounts |
| `RedirectValidatorTest` | Hop-by-hop target decisions; `continue=` never inspected; javascript/open-redirect hops blocked as REDIRECT |
| `SearchHelperTest` | Query→Google-Search mapping, bare-host upgrade, explicit-`http` preserved-for-blocking, credential-like input never navigates |
| `GoogleAuthIntentPolicyTest` | Exact Google Play Services component/endpoint, HTTPS-only fallback, nested target judged on navigation, URL-log redaction |
| `MeetMediaPolicyTest` | Meet host allowlist, HTTPS-only, spoofed/unrelated host rejection |
| `BrowserHistoryPrivacyTest` | `accounts.*` (com, ccTLD, youtube) never recorded, approved pages still recorded |

## Manual functionality checklist (emulator, Play-store image)

Sign in with a Google test account, then verify each flow end-to-end:

1. **Search:** type `photosynthesis` → results on `www.google.com/search`.
2. **Forms:** open a form link, fill and submit; confirm the response page.
3. **Classroom:** open `classroom.google.com`, list courses, open one.
4. **Drive:** browse folders, preview a PDF/image.
5. **Docs:** open a doc, type and confirm it saves.
6. **Meet:** join a test meeting (camera/mic grant when asked). Deny the
   Android permission once and confirm web capture is also denied; grant it
   and reload Meet to confirm audio/video can connect. Confirm no camera/mic
   prompt appears on Classroom/Drive/Docs.
7. **Blocking:** visit `instagram.com`, `twitter.com`,
   `google.com.instagram.com`, `google-login-example.com` → blocked page with a
   reason each time. Type `javascript:alert(1)` and `file:///etc/passwd` →
   blocked. Click an external-looking link inside Docs → blocked, app stays.
8. **Pop-ups:** on Classroom, trigger any `target=_blank` link → opens
   in-session if approved, blocked page if not; no second window/task.
9. **Offline:** enable airplane mode, load a page → error screen with Retry.
10. **History:** open History, re-open an entry, clear it. Confirm no
    `accounts.*` page (accounts.google.com, accounts.google.co.in,
    accounts.youtube.com) is ever recorded after sign-in.
11. **Google auth deep link:** on a Play-enabled device, sign in with a test
    account and verify the device-phone-verification link opens only the
    Google Play Services verification component; complete Google's challenge
    normally (do not bypass it). Repeat with Play services disabled/unavailable
    and confirm only the policy-approved HTTPS fallback loads. Also test a
    malformed/unresolved intent and confirm it is blocked without a crash.
12. **Intent/redirect security:** try a wrong package/component, non-HTTPS
    fallback, and fallback to a non-allowlisted host; each must remain blocked.
    Repeated identical auth intents must not cause a dispatch loop. Recheck
    normal HTTPS, an approved educational host, and blocked social/unlisted
    hosts.
13. **Settings (1.0.2):** open Settings from the overflow menu, toggle Desktop
    site and return to the browser to confirm the choice applies and persists
    across rotation. Clear history from Settings with confirmation. Confirm
    the version shown matches the release under test.

## Manual release-candidate gate

- [ ] Full unit suite green.
- [ ] Checklist above passes on a cold-booted emulator.
- [ ] `docs/SECURITY.md` "Adding an approved service" followed for any new host
      (one rules-file entry with tests + justification).
- [ ] `versionCode` bumped, release APK installed over the previous release
      without uninstall (see `docs/RELEASE.md`).

## Login integration check (structured-policy verification)

Run once per release on a Play-enabled device/emulator with a Google test
account (including 2-step verification and the account chooser). This is the
check that proves the rules file covers real login traffic:

1. **Capture:** clear logcat, then sign in end to end (all 2SV steps):
   `adb logcat -c` → sign in → `adb logcat -d -s StudyBrowserPolicy > login.txt`
2. **No false blocks:** `login.txt` must contain no `verdict=BLOCK` line for a
   Google auth/infra host. Every line shows `type=`, `verdict=`, `category=`,
   `rule=` and the redacted `url=https://host` — a breakage names its host
   and rule (or `rule=-` + `DEFAULT_DENY` for a missing allow entry).
3. **Host inventory:** list distinct hosts from the log and diff against the
   rules file:
   - any `accounts.*` / `*.google.*` / `*.gstatic.*` / `*.googleusercontent.*`
     host with `DEFAULT_DENY` is a candidate for one new allow entry
     (verify Google ownership first, per `docs/SECURITY.md`);
   - any social host with `ALLOW` is a release blocker.
4. **Regression probes** (type each, confirm verdict + blocked page where noted):
   `instagram.com` → BLOCK; `www.google.com/search?q=instagram` → ALLOW;
   `www.google.com/url?q=https://instagram.com` → BLOCK;
   `translate.google.com/translate?u=https://instagram.com` → BLOCK;
   `accounts.google.co.in/accounts/SetSID?...&continue=https://www.google.com/?pli=1`
   → ALLOW (real login shape).
