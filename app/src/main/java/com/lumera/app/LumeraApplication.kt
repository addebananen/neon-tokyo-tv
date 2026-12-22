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
        // Neon Tokyo OS: the bass & guitar mode watches for a sound card from the start (after the
        // first frame, so it never slows the way in)
        if (com.lumera.app.os.NeonOs.active) {
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ com.lumera.app.jam.Jam.init(this) }, 1_500L)
            // Bass Dojo, the bass practice app, as an app of its own on Home
            com.lumera.app.dojo.DojoEntry.register()
        }
    }

    override fun newImageLoader(): ImageLoader = imageLoader
}