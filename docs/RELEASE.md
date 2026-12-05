# Manual release build & updates

> **Release history**
> - **v1.0.0 (`versionCode 1`) — 2026-12-05.** First release, signed with the
>   `study-browser` key in `C:\secure\study-browser-release.jks`.
>   Certificate fingerprints (verify these before every update release):
>   - SHA-256: `29:4E:76:54:5C:20:E2:96:26:6D:48:A0:CC:10:6E:BE:FB:F5:5B:7E:D3:39:1A:4A:BF:80:E6:82:FE:80:D5:1`
>   - SHA-1: `8F:0D:45:57:17:0D:66:05:6E:2F:84:FC:FE:E5:29:76`
>   APK: `app/build/outputs/apk/release/app-release.apk` (~518 MB, universal ABIs).

Debug builds come first (see `docs/SETUP.md`); this document covers the
signed release path only after local testing passes.

## 1. Versioning

`app/build.gradle.kts` → `defaultConfig`:

- `versionCode`: **monotonic integer**, +1 on every release (required for
  updates to install over the existing app).
- `versionName`: user-visible string, e.g. `"1.0.0"` → `"1.0.1"`.

## 2. Create the signing key ONCE (and back it up)

```powershell
# JDK 21 keytool:
& "C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot\bin\keytool.exe" `
  -genkeypair -alias study-browser -keyalg RSA -keysize 2048 -validity 9125 `
  -keystore C:\secure\study-browser-release.jks
```

- Store the `.jks` **outside** the repo (encrypted backup, e.g. password
  manager + offline copy). Losing it means you can never publish an update
  for the installed app — users would have to uninstall/reinstall.
- The same key signs **all** future releases (`applicationId` stays
  `com.studybrowser.secure`; package verification is never disabled).

## 3. Wire credentials (never commit them)

Create `keystore.properties` in the project root (git-ignored):

```properties
storeFile=C:\\secure\\study-browser-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=study-browser
keyPassword=YOUR_KEY_PASSWORD
```

The build only enables the `release` signing config when this file exists;
without it, `release` builds stay unsigned (installable only for inspection,
not for distribution).

## 4. Build the signed release APK

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot"
.\gradlew.bat :app:assembleRelease
# Output: app\build\outputs\apk\release\app-release.apk
```

Verify before distributing:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\build-tools\35.0.0\apksigner.bat" verify --print-certs app\build\outputs\apk\release\app-release.apk
```

## 5. Install / update on the target device

```powershell
adb install -r app\build\outputs\apk\release\app-release.apk
```

(`-r` reinstalls while keeping data; a signature mismatch here means the key
changed — stop and investigate, do not uninstall user data blindly.)

## 6. Update releases

1. Bump `versionCode` (+1) and set the new `versionName`.
2. Re-run the full unit suite + `docs/TESTING.md` checklist.
3. `.\gradlew.bat :app:assembleRelease` with the **same** keystore.
4. Confirm `adb install -r` upgrades the previous release in place.
