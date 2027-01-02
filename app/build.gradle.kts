import java.util.Properties
import javax.inject.Inject

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    // Apply the Compose Compiler plugin
    alias(libs.plugins.kotlin.compose)

    id("kotlin-kapt")
    id("com.google.dagger.hilt.android")

}

// Read ACRA config from local.properties (keeps secrets out of version control)
val localProperties = Properties().apply {
    val localPropsFile = rootProject.file("local.properties")
    if (localPropsFile.exists()) load(localPropsFile.inputStream())
}
val acraUrl: String = localProperties.getProperty("acra.url", "")
val acraToken: String = localProperties.getProperty("acra.token", "")
val tmdbApiKey: String = localProperties.getProperty("tmdb.api_key", "")
val traktClientId: String = localProperties.getProperty("TRAKT_CLIENT_ID", "")
val traktClientSecret: String = localProperties.getProperty("TRAKT_CLIENT_SECRET", "")

android {
    namespace = "com.lumera.app"
    compileSdk = 36

    // Neon Tokyo OS only: its own assets (the neon tube font for the film start), so the Google TV
    // app's APK stays exactly as it was
    if ((project.findProperty("ntEdition") as String?) == "os") {
        sourceSets["main"].assets.srcDir("src/os/assets")
        // and its own startup profile on top of the shared one: the OS's services, root shell
        // and remote bridge start with Home too (the speed critic, round 6)
        sourceSets["main"].baselineProfiles.srcDir("src/os/baselineProfiles")
        // The fonts lie in the APK as they are, so Android maps them from the file: the emoji font
        // (10 MB) unpacked stood on the Java heap for good (the speed critic, round 21)
        androidResources { noCompress += "ttf" }
        // the bass & guitar mode's sound engine (native/neon-jam, built by the CI into here)
        sourceSets["main"].jniLibs.srcDir("src/os/jniLibs")
    }
    // The few classes that touch the OS's own modules (the AirPlay receiver) in src/os/java; the
    // Google TV app gets src/tv/java's stand-ins that say there is none
    sourceSets["main"].java.srcDir(if ((project.findProperty("ntEdition") as String?) == "os") "src/os/java" else "src/tv/java")
    // Adrian's four live wallpapers: the SK3's 4K films (10-40 MB each) in src/os/res; the Google TV
    // app gets src/tv/res's lighter 1080p copies of the same names (2-7 MB each, its own TV decodes
    // them on the video plane like Ice Lake)
    sourceSets["main"].res.srcDir(if ((project.findProperty("ntEdition") as String?) == "os") "src/os/res" else "src/tv/res")

    defaultConfig {
        // -PntEdition=os builds Neon Tokyo OS, the Ugoos SK3 edition: its own app (com.neontokyo.os),
        // its own name and update channel. The default is the Google TV app, unchanged.
        val neonOs = (project.findProperty("ntEdition") as String?) == "os"
        applicationId = if (neonOs) "com.neontokyo.os" else "com.neontokyo.tv"
        buildConfigField("boolean", "NEON_OS", "$neonOs")
        if (neonOs) resValue("string", "app_name", "Neon Tokyo OS")
        // Neon Tokyo OS: Home comes up with no starting window of the TV app's skyline (it flashed
        // for a frame between an app and Home's zoom out of it); the Google TV app wears the OS
        // too now (NeonOs.lite), so both start the same way
        resValue("bool", "nt_home_no_preview", "true")
        resValue("bool", "nt_films_no_preview", "$neonOs")
        resValue("color", "nt_home_cover", "#FF040A14")
        // Neon Tokyo OS: the bass & guitar mode and Bass Dojo (com.lumera.app.jam, .dojo) exist only there
        resValue("bool", "nt_os_jam", "$neonOs")
        minSdk = 26
        targetSdk = 34
        // CI passes -PntVersionCode / -PntVersionName so every build is a new, updatable release
        versionCode = (project.findProperty("ntVersionCode") as String?)?.toInt() ?: 9
        versionName = (project.findProperty("ntVersionName") as String?) ?: "0.1.8-beta"

        // GitHub repository for auto-update system
        buildConfigField("String", "GITHUB_OWNER", "\"addebananen\"")
        buildConfigField("String", "GITHUB_REPO", "\"neon-tokyo-tv\"")

        // ACRA crash reporting (loaded from local.properties)
        buildConfigField("String", "ACRA_URL", "\"$acraUrl\"")
        buildConfigField("String", "ACRA_TOKEN", "\"$acraToken\"")

        // TMDB API (loaded from local.properties)
        buildConfigField("String", "TMDB_API_KEY", "\"$tmdbApiKey\"")

        // Trakt API (loaded from local.properties)
        buildConfigField("String", "TRAKT_CLIENT_ID", "\"$traktClientId\"")
        buildConfigField("String", "TRAKT_CLIENT_SECRET", "\"$traktClientSecret\"")

        // Identifies the wallpaper provider to Projectivy Launcher; the test build gets its own
        resValue("string", "nt_wallpaper_provider_uuid", "0bf66a9d-66d0-4d92-8e47-a5a463086130")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        ndk {
            // (the SK3 runs 64-bit apps: the 32-bit copies, 74 MB of torrent engine alone, went along
            // in every update of the OS and were never used)
            abiFilters += if (neonOs) listOf("arm64-v8a") else listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    // Release signing comes from CI secrets; without them, release builds fall back to the debug key
    val releaseKeystore = System.getenv("SIGNING_KEYSTORE_PATH")
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".test"
            resValue("string", "app_name", "Neon Tokyo Test")
            resValue("string", "nt_wallpaper_provider_uuid", "06da0f93-beab-4095-86e4-46289fd5e2bc")
        }
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Neon Tokyo OS: names kept, so every crash, ANR, freeze and StrictMode stack from the
            // box or the CI reads as it is (the repository is public; R8 still shrinks and optimises)
            // (the app's own code: kept whole for the Google TV app, names and fields kept but
            // optimised for the OS; see proguard-tv.pro and proguard-os.pro)
            if ((project.findProperty("ntEdition") as String?) == "os") proguardFile("proguard-os.pro") else proguardFile("proguard-tv.pro")
            // (a build only the CI's emulators walk: see proguard-quick.pro)
            if ((project.findProperty("ntQuick") as String?) == "true") proguardFile("proguard-quick.pro")
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
        // Projectivy's wallpaper provider interface
        aidl = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

/**
 * The phone remote's page (web/remote, the same files Neon Tokyo Web serves) with the web app's
 * fonts and icon, packed into the app's assets under phone-remote/ for the TV to serve.
 */
abstract class PhoneRemoteAssets : DefaultTask() {
    @get:InputDirectory
    abstract val webDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun copy() {
        val web = webDir.get()
        files.sync {
            from(web.dir("remote")) { into("phone-remote") }
            from(web.dir("fonts")) {
                include("kanit_semibold_italic.woff2", "outfit_regular.woff2", "outfit_medium.woff2")
                into("phone-remote/fonts")
            }
            from(web.dir("icons")) {
                include("apple-touch-icon.png", "favicon-32.png")
                into("phone-remote/icons")
            }
            into(outputDir)
        }
    }
}

val phoneRemoteAssets = tasks.register<PhoneRemoteAssets>("phoneRemoteAssets") {
    webDir.set(rootProject.layout.projectDirectory.dir("web"))
}

/**
 * Neon Tokyo OS only: Neon Remote, the phone's own small app (phone/android), packed beside the
 * remote's page for the box to hand out (phone-remote/app/neon-remote.apk, see PhoneRemoteServer).
 */
abstract class PhoneApp : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val built: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun copy() {
        files.sync {
            from(built) { include("**/*.apk"); eachFile { path = "phone-remote/app/neon-remote.apk" } }
            includeEmptyDirs = false
            into(outputDir)
        }
        check(outputDir.file("phone-remote/app/neon-remote.apk").get().asFile.isFile) { "Neon Remote's APK is missing" }
    }
}

val phoneApp = tasks.register<PhoneApp>("phoneApp") {
    if ((project.findProperty("ntEdition") as String?) == "os") {
        dependsOn(":neonremote:assembleRelease")
        built.from(rootProject.layout.projectDirectory.dir("phone/android/build/outputs/apk/release"))
    }
}

/**
 * The Google TV app wearing the OS (NeonOs.lite, the TCL edition): the OS's own assets it uses too,
 * its fonts (the film start's neon tube), its interface sounds, the room's "What should we watch?"
 * page and Deep Blue's looks, without what only the SK3 runs: the film's depth atlas for the GPU
 * relight (6 MB), the games' drop page and Bass Dojo.
 */
abstract class OsLiteAssets : DefaultTask() {
    @get:InputDirectory
    abstract val osAssets: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun copy() {
        files.sync {
            from(osAssets) {
                exclude("tide/depth.bin*", "game_drop.html", "capture_share.html", "os/version.sh", "dojo/**")
            }
            into(outputDir)
        }
    }
}

/**
 * Neon Tokyo OS: the film app's database as this version knows it (Room's own description, written
 * by its compiler), in the APK as assets/db-schema.json: a newer version reads it to hand its
 * database over when the box goes back to this one (OsDowngrade).
 */
abstract class OsDbSchema : DefaultTask() {
    @get:InputDirectory
    abstract val schemas: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val json = schemas.get().asFile.walkTopDown().filter { it.extension == "json" }.maxByOrNull { it.nameWithoutExtension.toIntOrNull() ?: 0 }
            ?: error("Room wrote no schema: a version without one can't be gone back to with its data")
        val out = outputDir.get().asFile.apply { deleteRecursively(); mkdirs() }
        json.copyTo(File(out, "db-schema.json"))
    }
}

val roomSchemas = layout.buildDirectory.dir("roomSchemas")
val osDbSchema = tasks.register<OsDbSchema>("osDbSchema") {
    schemas.set(roomSchemas)
    dependsOn("kaptReleaseKotlin")
}
kapt {
    arguments { arg("room.schemaLocation", roomSchemas.get().asFile.path) }
}
// (told of as the compiler's own output, so a build that takes the compiler's work from the cache has it too)
tasks.matching { it.name == "kaptReleaseKotlin" }.configureEach { outputs.dir(roomSchemas) }

val osLiteAssets = tasks.register<OsLiteAssets>("osLiteAssets") {
    osAssets.set(layout.projectDirectory.dir("src/os/assets"))
}

/**
 * Neon Tokyo OS only: looking for nearby controllers to pair (the Games tab's pairing sheet) asks
 * BLUETOOTH_SCAN, never used for a location; Instant replay (the Games tab's clips) records the
 * screen from a foreground service, after Android's own "Start now", and asks for that service and
 * the see-through activity that asks. They are added to the OS app's merged manifest alone, so
 * the Google TV app's manifest stays exactly as it was.
 */
abstract class OsManifestPermissions : DefaultTask() {
    @get:InputFile
    abstract val mergedManifest: RegularFileProperty

    @get:OutputFile
    abstract val updatedManifest: RegularFileProperty

    @TaskAction
    fun add() {
        val text = mergedManifest.get().asFile.readText()
        val scan = "<uses-permission android:name=\"android.permission.BLUETOOTH_SCAN\" android:usesPermissionFlags=\"neverForLocation\" />"
        var out = if ("android.permission.BLUETOOTH_SCAN" in text) text else text.replaceFirst("<application", "$scan\n\n    <application")
        check("android.permission.BLUETOOTH_SCAN" in out) { "the OS manifest has no <application> to put BLUETOOTH_SCAN before" }
        // Instant replay: the recording service and the activity that asks Android for the screen
        val projection = "<uses-permission android:name=\"android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION\" />"
        if ("FOREGROUND_SERVICE_MEDIA_PROJECTION" !in out) out = out.replaceFirst("<application", "$projection\n\n    <application")
        // The bass & guitar mode keeps the sound card's input open while other apps play
        val microphone = "<uses-permission android:name=\"android.permission.FOREGROUND_SERVICE_MICROPHONE\" />"
        if ("FOREGROUND_SERVICE_MICROPHONE" !in out) out = out.replaceFirst("<application", "$microphone\n\n    <application")
        // Settings › System › Restart (a privileged permission: tools/sk3/magisk/build.sh whitelists
        // every android.permission the APK asks for)
        val reboot = "<uses-permission android:name=\"android.permission.REBOOT\" />"
        if ("android.permission.REBOOT" !in out) out = out.replaceFirst("<application", "$reboot\n\n    <application")
        val replay = """
        <activity
            android:name="com.lumera.app.overlay.ReplayConsentActivity"
            android:exported="false"
            android:excludeFromRecents="true"
            android:taskAffinity=""
            android:theme="@android:style/Theme.Translucent.NoTitleBar" />
        <service
            android:name="com.lumera.app.overlay.ReplayService"
            android:exported="false"
            android:foregroundServiceType="mediaProjection" />
"""
        if ("ReplayService" !in out) out = out.replaceFirst("</application>", "$replay    </application>")
        check("com.lumera.app.overlay.ReplayService" in out) { "the OS manifest has no </application> to put Instant replay's service in" }
        // As the box's Home, the OS keeps the shortcuts apps ask for (Moonlight's games), for the Games tab
        val pin = """
        <activity
            android:name="com.lumera.app.launcher.PinConfirmActivity"
            android:exported="true"
            android:excludeFromRecents="true"
            android:noHistory="true"
            android:taskAffinity=""
            android:theme="@android:style/Theme.Translucent.NoTitleBar">
            <intent-filter>
                <action android:name="android.content.pm.action.CONFIRM_PIN_SHORTCUT" />
            </intent-filter>
        </activity>
"""
        if ("PinConfirmActivity" !in out) out = out.replaceFirst("</application>", "$pin    </application>")
        // Screen sharing: what a phone shows when it picks the box (AirPlay), over whatever was on
        val share = """
        <activity
            android:name="com.lumera.app.launcher.ScreenShareActivity"
            android:exported="false"
            android:launchMode="singleTask"
            android:taskAffinity="com.neontokyo.os.share"
            android:excludeFromRecents="true"
            android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboard|keyboardHidden|navigation"
            android:theme="@android:style/Theme.Black.NoTitleBar.Fullscreen" />
"""
        if ("ScreenShareActivity" !in out) out = out.replaceFirst("</application>", "$share    </application>")
        // The emoji font is loaded when OsEmoji says so, not by androidx.startup half a second into
        // Home's first frames
        out = out.replace(Regex("<meta-data\\s+android:name=\"androidx\\.emoji2\\.text\\.EmojiCompatInitializer\"\\s+android:value=\"androidx\\.startup\"\\s*/>"), "")
        check("EmojiCompatInitializer" !in out) { "the OS manifest still starts the emoji font by itself" }
        // The film app is kept through a keyboard, a remote or a screen size that comes and goes, as
        // Home and YouTube are: Android made it anew in the middle of a film when a remote with
        // letter keys woke up (the speed critic, round 17)
        val films = Regex("<activity\\s[^>]*android:name=\"com\\.lumera\\.app\\.MainActivity\"[^>]*>").find(out)?.value
        check(films != null) { "the OS manifest has no MainActivity to keep through a change of keyboard" }
        if ("configChanges" !in films) out = out.replace(
            films,
            films.replace(
                "android:name=\"com.lumera.app.MainActivity\"",
                "android:name=\"com.lumera.app.MainActivity\"\n            " +
                    "android:configChanges=\"keyboard|keyboardHidden|navigation|uiMode|screenSize|smallestScreenSize|screenLayout|orientation|density\""
            )
        )
        // A page sent from the phone opens in the TV app that takes its links (Netflix, SVT Play):
        // Android 11+ shows the app which apps take web links only when it says it looks for them
        val webLinks = """
        <!-- neontokyo-os-web-links -->
        <intent>
            <action android:name="android.intent.action.VIEW" />
            <category android:name="android.intent.category.BROWSABLE" />
            <data android:scheme="https" />
        </intent>
"""
        if ("neontokyo-os-web-links" !in out) {
            check("</queries>" in out) { "the OS manifest has no <queries> to add web links to" }
            out = out.replaceFirst("</queries>", "$webLinks    </queries>")
        }
        // Live TV recordings set for later: an alarm wakes the box a minute before (exact, as a
        // recorder's start has to be) and the box's start sets them going again (speed round 12)
        val exact = "<uses-permission android:name=\"android.permission.USE_EXACT_ALARM\" />\n" +
            "    <uses-permission android:name=\"android.permission.SCHEDULE_EXACT_ALARM\" android:maxSdkVersion=\"32\" />"
        if ("USE_EXACT_ALARM" !in out) out = out.replaceFirst("<application", "$exact\n\n    <application")
        val alarm = """
        <receiver
            android:name="com.lumera.app.livetv.LiveRecordingAlarm"
            android:exported="false">
            <intent-filter>
                <action android:name="android.intent.action.BOOT_COMPLETED" />
            </intent-filter>
        </receiver>
"""
        if ("LiveRecordingAlarm" !in out) out = out.replaceFirst("</application>", "$alarm    </application>")
        check("com.lumera.app.livetv.LiveRecordingAlarm" in out) { "the OS manifest has no </application> to put the recording alarm in" }
        updatedManifest.get().asFile.writeText(out)
    }
}

/**
 * Neon Tokyo OS: a FocusRequester asked while its control isn't on the screen (a card scrolled
 * away, a list that came back empty, a sheet closing) throws, and on the box that took Home and the
 * film playing down with it; about a hundred places ask with no guard, in every app. Each call in
 * the app's own classes goes through OsFocus instead, which drops the ask and says so in the
 * journal. A call already inside a try keeps its throw: the code round it may count on it.
 */
abstract class FocusGuard : com.android.build.api.instrumentation.AsmClassVisitorFactory<com.android.build.api.instrumentation.InstrumentationParameters.None> {
    override fun isInstrumentable(classData: com.android.build.api.instrumentation.ClassData): Boolean =
        classData.className.startsWith("com.lumera.app.") && classData.className != "com.lumera.app.os.OsFocus" &&
            !classData.className.startsWith("com.lumera.app.os.OsDialog") && !classData.className.startsWith("com.lumera.app.os.OsPress")

    override fun createClassVisitor(
        classContext: com.android.build.api.instrumentation.ClassContext,
        nextClassVisitor: org.objectweb.asm.ClassVisitor
    ): org.objectweb.asm.ClassVisitor = Classes(nextClassVisitor)

    class Classes(next: org.objectweb.asm.ClassVisitor) : org.objectweb.asm.ClassVisitor(org.objectweb.asm.Opcodes.ASM9, next) {
        override fun visitMethod(access: Int, name: String?, descriptor: String?, signature: String?, exceptions: Array<out String>?): org.objectweb.asm.MethodVisitor? =
            super.visitMethod(access, name, descriptor, signature, exceptions)?.let { Calls(it) }
    }

    class Calls(next: org.objectweb.asm.MethodVisitor) : org.objectweb.asm.MethodVisitor(org.objectweb.asm.Opcodes.ASM9, next) {
        private companion object {
            const val CLICKABLE = "androidx/compose/foundation/ClickableKt"
            const val M = "Landroidx/compose/ui/Modifier;"
            const val SOURCED = "(${M}Landroidx/compose/foundation/interaction/MutableInteractionSource;Landroidx/compose/foundation/Indication;ZLjava/lang/String;Landroidx/compose/ui/semantics/Role;Lkotlin/jvm/functions/Function0;"
            const val PLAIN = "(${M}ZLjava/lang/String;Landroidx/compose/ui/semantics/Role;Landroidx/compose/foundation/interaction/MutableInteractionSource;Lkotlin/jvm/functions/Function0;"
            /** Every `clickable` of the app gives under the thumb as OK goes down (os/OsPress.kt), by its name and parameters. */
            val PRESSES = mapOf(
                "clickable-O2vRcR0" + SOURCED + ")" + M to ("clickable" to SOURCED + ")" + M),
                "clickable-O2vRcR0\$default" + SOURCED + "ILjava/lang/Object;)" + M to ("clickableDefault" to SOURCED + "ILjava/lang/Object;)" + M),
                "clickable-oSLSa3U" + PLAIN + ")" + M to ("clickablePlain" to PLAIN + ")" + M),
                "clickable-oSLSa3U\$default" + PLAIN + "ILjava/lang/Object;)" + M to ("clickablePlainDefault" to PLAIN + "ILjava/lang/Object;)" + M),
            )
            const val DIALOG = "(Lkotlin/jvm/functions/Function0;Landroidx/compose/ui/window/DialogProperties;Lkotlin/jvm/functions/Function2;Landroidx/compose/runtime/Composer;II)V"
        }

        // (a class reader names every try before the first instruction)
        private val tries = ArrayList<Pair<org.objectweb.asm.Label, org.objectweb.asm.Label>>()
        private val open = ArrayList<Pair<org.objectweb.asm.Label, org.objectweb.asm.Label>>()

        override fun visitTryCatchBlock(start: org.objectweb.asm.Label, end: org.objectweb.asm.Label, handler: org.objectweb.asm.Label, type: String?) {
            // (no type: a finally, which throws on)
            if (type != null) tries += start to end
            super.visitTryCatchBlock(start, end, handler, type)
        }

        override fun visitLabel(label: org.objectweb.asm.Label) {
            open.removeAll { it.second === label }
            open += tries.filter { it.first === label }
            super.visitLabel(label)
        }

        override fun visitMethodInsn(opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean) {
            if (open.isEmpty() && owner == "androidx/compose/ui/focus/FocusRequester" && name == "requestFocus" && descriptor == "()V") {
                super.visitMethodInsn(org.objectweb.asm.Opcodes.INVOKESTATIC, "com/lumera/app/os/OsFocus", "request", "(Landroidx/compose/ui/focus/FocusRequester;)V", false)
            } else if (owner == "androidx/compose/ui/window/AndroidDialog_androidKt" && name == "Dialog" && descriptor == DIALOG) {
                // (a sheet's window has its own way for the keys, past the activity's: OsDialog guards it)
                super.visitMethodInsn(org.objectweb.asm.Opcodes.INVOKESTATIC, "com/lumera/app/os/OsDialogKt", "OsDialog", DIALOG, false)
            } else {
                val press = if (owner == CLICKABLE) PRESSES[name + descriptor] else null
                if (press != null) super.visitMethodInsn(org.objectweb.asm.Opcodes.INVOKESTATIC, "com/lumera/app/os/OsPressKt", press.first, press.second, false)
                else super.visitMethodInsn(opcode, owner, name, descriptor, isInterface)
            }
        }
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(phoneRemoteAssets, PhoneRemoteAssets::outputDir)
        // The Google TV app: the OS's light assets for its TCL edition (NeonOs.lite)
        if ((project.findProperty("ntEdition") as String?) != "os") {
            variant.sources.assets?.addGeneratedSourceDirectory(osLiteAssets, OsLiteAssets::outputDir)
        }
        if ((project.findProperty("ntEdition") as String?) == "os" && variant.name == "release") {
            variant.sources.assets?.addGeneratedSourceDirectory(osDbSchema, OsDbSchema::outputDir)
            variant.sources.assets?.addGeneratedSourceDirectory(phoneApp, PhoneApp::outputDir)
        }
        // (both apps: a button answers as OK goes down, and a focus asked of what isn't there is let go)
        run {
            variant.instrumentation.transformClassesWith(FocusGuard::class.java, com.android.build.api.instrumentation.InstrumentationScope.PROJECT) {}
            variant.instrumentation.setAsmFramesComputationMode(com.android.build.api.instrumentation.FramesComputationMode.COPY_FRAMES)
        }
        if ((project.findProperty("ntEdition") as String?) == "os") {
            val name = "osPermissions" + variant.name.replaceFirstChar { it.uppercase() }
            val task = project.tasks.register<OsManifestPermissions>(name)
            variant.artifacts.use(task)
                .wiredWithFiles(OsManifestPermissions::mergedManifest, OsManifestPermissions::updatedManifest)
                .toTransform(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST)
        }
    }
}

// Compose Compiler configuration for optimal performance
composeCompiler {
    // Enable strong skipping mode for more efficient recomposition
    // Skips recomposition when parameters are stable even if equals() isn't overridden
    enableStrongSkippingMode = true

    // Enable intrinsic remember optimization
    enableIntrinsicRemember = true

    // Stability configuration: tells the compiler which classes are effectively immutable
    // so it can skip recomposition when their instances haven't changed
    stabilityConfigurationFile = project.layout.projectDirectory.file("compose_stability_config.conf")
}

dependencies {
    // 0. ASS/SSA subtitle renderer
    implementation(project(":assrender"))

    // 1. Android TV UI (Compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)


    implementation(libs.androidx.tv.foundation)
    implementation(libs.androidx.tv.material)

    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    // YouTube mode: SmartTube's engine (third_party/smarttube) under Neon Tokyo's own screens
    implementation(project(":st-youtubeapi"))
    implementation(project(":st-sharedutils"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-rx2:1.8.1")

    // 2. Networking
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // 4. Image Loading
    implementation("io.coil-kt:coil-compose:2.7.0")
    // SHL's team badges are SVG
    implementation("io.coil-kt:coil-svg:2.7.0")

    // 5. Database
    implementation("androidx.room:room-runtime:2.7.0")
    implementation("androidx.room:room-ktx:2.7.0")
    implementation(libs.androidx.compose.animation.core)
    kapt("androidx.room:room-compiler:2.7.0")

    // 6. Dependency Injection
    implementation("com.google.dagger:hilt-android:2.51.1")
    kapt("com.google.dagger:hilt-android-compiler:2.51.1")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // 7. Video Player
    implementation(project(":playbackcore"))
    implementation(files("../playbackcore/libs/lib-exoplayer-release.aar"))
    // Neon Tokyo OS: screen sharing from iPhones and iPads (AirPlay), built into the box
    if ((project.findProperty("ntEdition") as String?) == "os") implementation(project(":airplay"))
    // Neon Tokyo OS: today's emoji in its own font (the box's Android 11 draws newer ones as boxes)
    if ((project.findProperty("ntEdition") as String?) == "os") implementation("androidx.emoji2:emoji2-bundled:1.5.0")
    // Neon Tokyo OS: what the assistant hears and speaks with (its models are fetched on the box)
    if ((project.findProperty("ntEdition") as String?) == "os") implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    implementation(files("../playbackcore/libs/lib-decoder-av1-release.aar"))
    implementation(files("../playbackcore/libs/lib-decoder-ffmpeg-release.aar"))
    implementation(files("../playbackcore/libs/lib-decoder-iamf-release.aar"))
    implementation(files("../playbackcore/libs/lib-decoder-mpegh-release.aar"))
    // Shrinks videos sent from a phone on the TV's own encoder; ExoPlayer itself is the AAR above
    implementation("androidx.media3:media3-transformer:1.10.0-beta01") {
        exclude(group = "androidx.media3", module = "media3-exoplayer")
    }
    implementation("androidx.media3:media3-effect:1.10.0-beta01")
    // The quick-start header cache (SimpleCache's index)
    implementation("androidx.media3:media3-database:1.10.0-beta01")

    // 8. Testing & Debugging
    testImplementation("junit:junit:4.13.2")
    // (what Home keeps as JSON, written and read by the real thing: android.jar's own is empty in unit tests)
    testImplementation("org.json:json:20240303")
    // (the database handed to an older version, written and read by a real SQLite)
    testImplementation("org.xerial:sqlite-jdbc:3.46.1.3")
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    implementation("androidx.compose.material3:material3:1.2.0")
    implementation("androidx.compose.material:material-icons-extended")

    // OkHttp is already available via Retrofit, but declare explicitly for TorrServer API
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Party mode: phones and TV meet on public MQTT brokers
    implementation("org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5")

    // --- LOCAL WEB SERVER (used by remote input hub) ---
    implementation("org.nanohttpd:nanohttpd:2.3.1")

    // --- QR CODE GENERATION ---
    implementation("com.google.zxing:core:3.5.2")

    // --- ENCRYPTED SHARED PREFERENCES ---
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // --- CRASH REPORTING (ACRA) ---
    implementation("ch.acra:acra-http:5.11.4")
    implementation("ch.acra:acra-toast:5.11.4")

    // Shizuku: an app the owner installs and starts once on the TV, then grants access to; it lets
    // Neon ask it to (re)start the Siri Remote bridge as the shell user, so no PC is needed.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

}
