pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // All module repositories are declared centrally so the allowlist of
    // artifact sources stays explicit and auditable.
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Mozilla Maven: sole source of the GeckoView browser engine.
        // See https://maven.mozilla.org/maven2/
        maven("https://maven.mozilla.org/maven2/")
    }
}

rootProject.name = "Study Browser"
include(":app")
