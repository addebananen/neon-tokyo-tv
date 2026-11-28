// Vendored from SmartTube's engine (GPL-3.0), see ../README.md. Only this build file is ours.
plugins {
    id("com.android.library")

}

android {
    namespace = "org.apache.commons.commonsio"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("../consumer-rules.pro")
    }

    buildTypes {
        release { isMinifyEnabled = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint { abortOnError = false }
}

dependencies {

}
