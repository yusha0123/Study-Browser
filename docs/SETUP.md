# Local development & debugging (Android Studio + emulator)

## 1. Prerequisites

| Tool | Required version / notes |
|---|---|
| Android Studio | Recent stable that supports AGP 9.1+ (the project uses AGP 9.1.1 + API 37) |
| JDK for Gradle | **17–21**. The machine's default `java` may be newer (e.g. 26) — Gradle/AGP will fail on it. Use the Adoptium JDK 21 at `C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot` |
| Android SDK | API 37 platform + build-tools (GeckoView 161's transitive androidx libraries require compiling against API 37; AGP 9.1+) |
| Emulator image | Any API 35+ x86_64 image **with Google Play Store** (needed for Google sign-in testing). The existing `Medium_Phone_API_37.0` AVD is suitable |
| Gradle | **9.3.1**, via the checked-in wrapper (`gradlew.bat`) — no manual install needed |
| Kotlin | **No separate plugin**: AGP 9 provides built-in Kotlin. The root build pins KGP `2.4.21` via a `buildscript` classpath so the compiler matches the `kotlin-stdlib` pulled in transitively by AndroidX/GeckoView |

### SDK platform note (this machine)

The SDK here contains the API-37 platform under the directory name
`android-37.0` (final API 37, `IsBaseSdk=true`). AGP resolves
`compileSdk = 37` to a directory literally named `android-37`, so a copy
was made: `platforms/android-37` (identical contents). On a fresh machine,
prefer installing the plain **"Android API 37"** platform from the SDK
Manager instead of copying.

## 2. SDK location

The build locates the SDK via, in order: `local.properties` → `ANDROID_HOME` →
`ANDROID_SDK_ROOT` → default `~\AppData\Local\Android\Sdk`. Copy the example:

```powershell
Copy-Item local.properties.example local.properties
# then edit sdk.dir to your SDK path
```

(`local.properties` is git-ignored — it is machine-specific.)

## 3. JDK selection (important on this machine)

`java -version` on PATH reports JDK 26, which AGP 8.6 does not support. Before
every CLI build, either:

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot"
```

or set `org.gradle.java.home` in `~/.gradle/gradle.properties`. Android Studio
itself uses its bundled JBR, so IDE syncs are unaffected — this only matters
for `gradlew` on the command line.

## 4. Open, sync, run

1. Android Studio → **Open** → select the `Study-Browser` folder.
2. Let Gradle sync finish (first sync downloads GeckoView ~240 MB + AndroidX —
   allow several minutes on first run).
3. Device Manager → start `Medium_Phone_API_37.0` (cold boot if Play services
   act stale).
4. Run configuration `app` → **Run** (or CLI below). The app opens on the
   Study Home screen with six approved-service buttons.

## 5. CLI builds (PowerShell)

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot"

# Unit tests (JVM only — no emulator needed, fast)
.\gradlew.bat :app:testDebugUnitTest

# Debug APK + install on the running emulator
.\gradlew.bat :app:installDebug

# Debug APK file location afterwards:
#   app\build\outputs\apk\debug\app-debug.apk
```

Helper scripts in `scripts/` set `JAVA_HOME` for you:
`scripts\build-debug.ps1`, `scripts\run-tests.ps1`.

## 6. Debugging

- **Security decisions:** filter logcat with tag `StudyBrowserPolicy`. Top-level
  navigation, redirect hops, blocked subresources, popups and downloads log
  only the scheme and host, not URL paths or query parameters (which can carry
  authentication state).
- **GeckoView rendering/network:** filter `GeckoView` / `GeckoSession` tags;
  `about:config`-style internals are not exposed in this app by design.
- Breakpoints: standard — `NavigationPolicy.decide()` is pure JVM code and
  the best place to break on policy behavior.
- If pages render blank: check that the emulator has network access and that
  Play services are up to date (Meet/Classroom login needs them).

## 7. Emulator configuration used for testing

- Device: Medium Phone (1080×2400, 420 dpi, 6 cores, 2 GB RAM)
- System image: API 37.0 (Android 16-era) x86_64 **with Play Store**
- `hw.gpu.mode=auto`, cold-boot before release-candidate testing
- Sign into a Google test account once, then exercise: Search → Forms (open +
  submit a sample form) → Classroom → Drive → Docs edit → Meet join.

## 8. Troubleshooting

| Symptom | Fix |
|---|---|
| `Unsupported class file major version 66/67` or "invalid Java version" | `JAVA_HOME` points at JDK 26+. Point it at JDK 21 (section 3) |
| `SDK location not found` | Create `local.properties` (section 2) or set `ANDROID_HOME` |
| Sync downloads stall on `geckoview-*.aar` | Retry — the artifact is ~240 MB; check proxy/VPN if it repeatedly fails |
| `INSTALL_FAILED` on emulator | Wipe emulator data (cold boot) and `.\gradlew.bat :app:uninstallAll` first |
| Google sign-in loops | Update Play services inside the emulator; confirm `accounts.google.com` traffic is allowed (logcat tag above) |
| A Google page looks broken (missing styles/files) | Read `docs/SECURITY.md` §"Adding a dependency domain" — find the blocked host in logcat, justify it, add to `AllowedDomains`, re-test |
