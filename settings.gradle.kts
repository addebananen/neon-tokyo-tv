pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Lumera"
include(":app")
include(":playbackcore")
include(":assrender")
project(":assrender").projectDir = file("../assrender/assrender")

// SmartTube's YouTube engine (MediaServiceCore + SharedModules, GPL-3.0), behind Neon Tokyo's own
// YouTube screens; see third_party/smarttube/README.md
for (m in listOf("commons-io", "sharedutils", "mediaserviceinterfaces", "youtubeapi")) {
    include(":st-$m")
    project(":st-$m").projectDir = file("third_party/smarttube/$m")
}

// Neon Tokyo OS only: the AirPlay receiver built into the box (third_party/airplay, GPL-3.0, from
// jqssun/android-airplay-server over UxPlay), so the Google TV app builds exactly as before
if ((gradle.startParameter.projectProperties["ntEdition"] ?: providers.gradleProperty("ntEdition").orNull) == "os") {
    include(":airplay")
    project(":airplay").projectDir = file("third_party/airplay")
    // (and the phone's own small app, which the box hands out from its remote's page)
    include(":neonremote")
    project(":neonremote").projectDir = file("phone/android")
}
