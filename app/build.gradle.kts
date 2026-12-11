import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// ---------------------------------------------------------------------------
// Release signing: credentials are NEVER committed.
// Create `keystore.properties` in the project root (see RELEASE docs):
//   storeFile=C:\\secure\\study-browser-release.jks
//   storePassword=...
//   keyAlias=study-browser
//   keyPassword=...
// Debug builds use the standard Android debug key.
// ---------------------------------------------------------------------------
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties()
var hasReleaseKey = false
if (keystorePropsFile.exists()) {
    keystorePropsFile.inputStream().use { keystoreProps.load(it) }
    hasReleaseKey = keystoreProps.containsKey("storeFile")
}

android {
    namespace = "com.studybrowser.secure"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.studybrowser.secure"
        minSdk = 26
        targetSdk = 37
        versionCode = 4
        versionName = "1.0.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    // GeckoView ships ~130-190 MB of native code PER ABI (libxul.so alone is
    // ~148 MB). A universal APK bundles all three ABIs (~518 MB). Split APKs
    // give one installable file per device architecture instead.
    // Manual install: pick the APK matching the device
    // (`adb shell getprop ro.product.cpu.abi` — virtually all modern phones
    // are `arm64-v8a`). The emulator uses the `x86_64` APK.
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
            // Debug shares the production applicationId root but stays
            // installable side-by-side via the `.debug` suffix.
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseKey) {
                signingConfigs.getByName("release")
            } else {
                // Unsigned release: Gradle still produces the APK; signing is
                // applied explicitly during the documented release procedure.
                null
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Note (AGP 9 built-in Kotlin): no kotlinOptions block. The Kotlin
    // jvmTarget defaults to compileOptions.targetCompatibility (17).

    buildFeatures {
        viewBinding = false
    }
}

dependencies {
    // Open-source browser engine (MPL 2.0). Consumed as a versioned Maven
    // artifact from https://maven.mozilla.org/maven2/ — no Firefox source
    // is vendored into this repository.
    implementation(libs.geckoview)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.constraintlayout)
    implementation(libs.recyclerview)

    testImplementation(libs.junit)
}
