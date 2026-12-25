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

    override fun onCreate() {
        super.onCreate()
        startupOptimizer.warmup()
        // The phone remote's page on the home network (Settings › Phone remote)
        com.lumera.app.remote_input.phone.PhoneRemote.init(this)
        // "Fortsätt på TV:n" from the phone: listens while the screen is on
        handoffReceiver.start()
        // Neon Tokyo OS on the box: Live TV recordings set for later go again as the app starts,
        // not only once Live TV is opened (speed round 12), off the main thread
        if (BuildConfig.NEON_OS) Thread { runCatching { com.lumera.app.livetv.LiveRecordings.init(this) } }.start()
    }

    override fun newImageLoader(): ImageLoader = imageLoader
}