package com.lumera.app.assist

import android.app.Service
import android.content.Intent
import android.os.IBinder

/** Never runs here: the manifest names it for both editions, and it is off in the Google TV app. */
class VoiceService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}
