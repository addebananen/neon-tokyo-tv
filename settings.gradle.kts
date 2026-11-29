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
