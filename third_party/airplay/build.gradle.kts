// The AirPlay receiver built into Neon Tokyo OS (iPhone and iPad screen mirroring, music and video
// to the box with no app on either side). From jqssun/android-airplay-server (GPL-3.0, like this
// app), which wraps the UxPlay receiver; see README.md. Only the OS edition depends on it.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.jqssun.airplay"
    compileSdk = 36
    ndkVersion = "27.0.12077973"

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_shared"
                arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
            }
        }
        ndk {
            // the SK3 (arm64), and x86_64 for the emulator the OS is tested on
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    buildFeatures {
        prefab = true
    }

    buildTypes {
        release { isMinifyEnabled = false }
    }
    lint { abortOnError = false }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

// UxPlay, libplist, openssl-cmake and FFmpeg at fixed commits (fetch.sh), then upstream's UxPlay
// patches, before CMake looks at them
tasks.register<Exec>("fetchAirplaySources") {
    workingDir = projectDir
    commandLine("bash", "fetch.sh")
}
tasks.configureEach {
    if (name.startsWith("configureCMake")) dependsOn("fetchAirplaySources")
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")
    implementation("androidx.media:media:1.7.0")
    // (the same media3 as the app's own player)
    implementation("androidx.media3:media3-common:1.10.0-beta01")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.google.oboe:oboe:1.9.3")
}
