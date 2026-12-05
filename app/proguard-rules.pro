# Study Browser ProGuard rules.
# Keep GeckoView: it uses reflection/JNI that shrinking must not strip.
-keep class org.mozilla.geckoview.** { *; }
-keep interface org.mozilla.geckoview.** { *; }
-dontwarn org.mozilla.geckoview.**
