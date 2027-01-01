// Neon Remote for Android: the TV's own remote page, and what the TV plays on the phone's lock
// screen. Plain Android and nothing else, so it is small enough for the box to carry with it.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.neontokyo.remote"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.neontokyo.remote"
        minSdk = 26
        // (32, not newer: then the card's buttons are the notification's own on every Android, so
        // the remote button can open the app. For 33 and on, Android builds them from the session,
        // whose buttons may only be told to a service, which may not open a screen)
        targetSdk = 32
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "0.2.0-dev"
    }
    val keystore = System.getenv("SIGNING_KEYSTORE_PATH")
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("SIGNING_STORE_PASSWORD")
            keyAlias = System.getenv("SIGNING_KEY_ALIAS")
            keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // (sideloaded from the TV at home: target 32 on purpose, see above)
    lint { abortOnError = false; checkReleaseBuilds = false }
}
