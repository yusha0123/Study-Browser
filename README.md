# Study Browser

A minimal, secure, whitelist-only educational browser for Android — powered by
**Mozilla GeckoView** (MPL 2.0), with an independent application identity
(`com.studybrowser.secure`, no Firefox branding).

Only explicitly approved Google educational services are reachable:

- Google Search · Forms · Classroom · Drive · Docs · Meet

Everything else — social media, unrelated Google services (Gmail, YouTube,
Play, Photos…), random sites, spoofed domains, non-HTTPS schemes — is blocked
by a centralized default-deny policy, with a dedicated blocked-page screen.

## Repository layout

```
app/                          Android application module
  src/main/java/com/studybrowser/secure/
    config/                   AllowedDomains, BlockedDomains (central lists)
    security/                 UrlValidator, DomainAllowlist,
                              SocialMediaBlocklist, NavigationPolicy,
                              RedirectValidator, SearchHelper
    browser/                  BrowserSessionManager, SecureNavigationDelegate,
                              BrowserHistory
    ui/browser/               BrowserActivity (toolbar, GeckoView, overlays)
    ui/history/               HistoryActivity
  src/test/…                  Automated security unit tests
docs/                         SETUP, SECURITY, TESTING, RELEASE guides
scripts/                      Windows build helpers
```

## Quick start (local debug run)

Prerequisites: Android Studio (recent), JDK 17–21 for Gradle, Android SDK
with API 35, and the `Medium_Phone_API_37.0`-style emulator (any API 35+
image with Play Store works).

```powershell
# 1. Point Gradle at JDK 21 (your PATH java may be newer and unsupported)
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot"

# 2. Build + run unit tests (no emulator needed)
.\gradlew.bat :app:testDebugUnitTest

# 3. Install the debug build on a running emulator
.\gradlew.bat :app:installDebug
```

Full walkthrough: [`docs/SETUP.md`](docs/SETUP.md).
Security model: [`docs/SECURITY.md`](docs/SECURITY.md).
Release signing: [`docs/RELEASE.md`](docs/RELEASE.md).

## Foundation & license

Browser engine: GeckoView `161.0.20261130185826` via Mozilla Maven
(`https://maven.mozilla.org/maven2/`), used as a versioned binary dependency —
no Firefox source is vendored. See [`LICENSE-NOTICE.md`](LICENSE-NOTICE.md)
for attribution and MPL-2.0 obligations.
