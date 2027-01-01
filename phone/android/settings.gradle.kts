// On its own (`./gradlew -p phone/android assembleDebug`, which the phone workflow does in two
// minutes), or as :neonremote of the whole project, whose OS edition packs it for the box to hand out
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
    plugins {
        id("com.android.application") version "8.7.3"
        id("org.jetbrains.kotlin.android") version "2.0.21"
    }
}
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "neonremote"
