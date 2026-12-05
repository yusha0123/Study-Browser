# Open-source foundation & license notice

## Engine

Study Browser renders pages with **Mozilla GeckoView**, the standalone
browser engine extracted from Firefox, consumed as a versioned binary from
the official Mozilla Maven repository:

- Repository: `https://maven.mozilla.org/maven2/`
- Artifact: `org.mozilla.geckoview:geckoview:161.0.20261130185826`
- Upstream project: https://github.com/mozilla/geckoview
- Related component library (not vendored, used as API reference):
  https://github.com/mozilla-mobile/android-components

No Firefox application code is copied into this repository. The app is a
fully independent Android application (`com.studybrowser.secure`) that only
*links* the GeckoView engine, exactly as the official
[GeckoView quick-start](https://firefox-source-docs.mozilla.org/mobile/android/geckoview/consumer/geckoview-quick-start.html)
describes.

## License

- **GeckoView is licensed under the Mozilla Public License 2.0.**
  License text: http://mozilla.org/MPL/2.0/
- Study Browser's own code in this repository is an independent work that
  uses GeckoView through its public API (a "Larger Work" in MPL terms).
- Obligations honored:
  1. GeckoView is **not modified** — it is consumed unmodified from Mozilla's
     Maven repository, so no modified-source disclosure is triggered.
  2. This notice attributes the engine and states its license.
  3. If GeckoView is ever patched or forked, those changes will be published
     under MPL-2.0 alongside the release.
- The Study Browser name, icon artwork (`res/drawable/ic_launcher_foreground.xml`)
  and splash screen are original and contain **no Mozilla/Firefox branding**.

## Checking for engine updates

1. Browse https://maven.mozilla.org/maven2/org/mozilla/geckoview/geckoview/
   for the newest stable build.
2. Bump `geckoview` in `gradle/libs.versions.toml`.
3. Re-run the full security suite (`:app:testDebugUnitTest`) **and** the
   manual functionality checklist in `docs/TESTING.md` (login, Forms,
   Classroom, Drive, Docs, Meet) before shipping — engine updates can change
   subresource hosts or redirect flows.
