package com.lumera.app

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import dagger.hilt.android.HiltAndroidApp
import org.acra.config.httpSender
import org.acra.config.toast
import org.acra.data.StringFormat
import org.acra.ktx.initAcra
import org.acra.sender.HttpSender
import javax.inject.Inject

@HiltAndroidApp
class LumeraApplication : Application(), ImageLoaderFactory {

    @Inject
    lateinit var imageLoader: ImageLoader

    @Inject
    lateinit var startupOptimizer: StartupOptimizer

    @Inject
    lateinit var handoffReceiver: com.lumera.app.handoff.HandoffReceiver

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // Which edition this process is (the Google TV app with the OS look on or off), before
        // anything, Hilt's graph and the content providers included, asks
        com.lumera.app.os.NeonOs.load(base)
        // Neon Tokyo OS: the voice's own process needs nothing of the app's
        if (voice) return
        // Neon Tokyo OS: come back to from a newer version, what that one laid ready for this one
        // is taken before anything reads a setting or opens the database
        com.lumera.app.os.OsHandover.take(base)
        // Neon Tokyo OS: newer emoji from the app's own font (a stand-in that does nothing in the
        // Google TV app); set before the content providers start, so androidx.startup keeps it
        com.lumera.app.os.emoji.OsEmoji.init(base)

        initAcra {
            buildConfigClass = BuildConfig::class.java
            reportFormat = StringFormat.JSON

            httpSender {
                uri = BuildConfig.ACRA_URL
                httpMethod = HttpSender.Method.POST
                basicAuthLogin = "acra"
                basicAuthPassword = BuildConfig.ACRA_TOKEN
            }

            toast {
                text = getString(R.string.acra_toast_text)
            }
        }
    }

    /** This is the process the assistant hears and speaks in, and nothing else. */
    private val voice by lazy { android.os.Build.VERSION.SDK_INT >= 28 && getProcessName().endsWith(":voice") }

    override fun onCreate() {
        super.onCreate()
        if (voice) return
        // Neon Tokyo OS: the box's health journal (crashes, freezes, why the process last ended)
        com.lumera.app.os.OsHealth.start(this)
        // Neon Tokyo OS: ACRA's report sender runs in a process of its own after a crash; it needs
        // none of the app's warm-up, servers or polling
        if (com.lumera.app.os.NeonOs.active && org.acra.ACRA.isACRASenderServiceProcess()) return
        // Neon Tokyo OS: the shared state workers write, made here and never by one of them mid-frame
        if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.OsStates.make()
        // Neon Tokyo OS: settings read in off the main thread before Home asks for them
        com.lumera.app.os.OsWarm.start(this)
        com.lumera.app.os.OsScreen.init(this)
        startupOptimizer.warmup()
        // The phone remote's page on the home network (Settings › Phone remote)
        com.lumera.app.remote_input.phone.PhoneRemote.init(this)
        // "Fortsätt på TV:n" from the phone: listens while the screen is on
        handoffReceiver.start()
        // Neon Tokyo OS: a premiere asked to be reminded of is looked for from the box's start, not
        // only once YouTube has been opened (it ends by itself when no reminder is left)
        if (com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.YtReminders.watch(this)
        // Neon Tokyo OS on the box: Live TV recordings set for later go again as the app starts,
        // not only once Live TV is opened (speed round 12), off the main thread
        if (BuildConfig.NEON_OS) Thread { runCatching { com.lumera.app.livetv.LiveRecordings.init(this) } }.start()
        // Neon Tokyo OS: the bass & guitar mode watches for a sound card from the start (after the
        // first frame, so it never slows the way in)
        if (com.lumera.app.os.NeonOs.box) {
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ com.lumera.app.jam.Jam.init(this) }, 1_500L)
            // Bass Dojo, the bass practice app, as an app of its own on Home
            com.lumera.app.dojo.DojoEntry.register()
        }
    }

    override fun newImageLoader(): ImageLoader = imageLoader
}