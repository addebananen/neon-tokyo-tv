// Vendored from SmartTube's engine (GPL-3.0), see ../README.md. Only this build file is ours.
plugins {
    id("com.android.library")

}

android {
    namespace = "com.liskovsoft.mediaserviceinterfaces"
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
    implementation(project(":st-sharedutils"))
    implementation("io.reactivex.rxjava2:rxandroid:2.1.1")
    implementation("io.reactivex.rxjava2:rxjava:2.2.21")
    implementation("androidx.annotation:annotation:1.9.1")
}
