package com.lumera.app.jam

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log

/**
 * Keeps the bass playing while you are in YouTube or anywhere else: a foreground service for the
 * sound card's input (Android lets an app hear a microphone, a cable included, only so).
 */
class JamService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            Jam.stop("notification")
            stopSelf()
            return START_NOT_STICKY
        }
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Bass & guitar", NotificationManager.IMPORTANCE_LOW))
        }
        val note = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentTitle(if (Jam.guitar) "Guitar is live" else "Bass is live")
            .setContentText(Jam.current?.name ?: "")
            .setOngoing(true)
            .build()
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= 30) startForeground(ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(ID, note)
        }.onFailure { Log.w("NeonJam", "no foreground", it) }.isSuccess
        if (!ok) {
            // (Android 14 can refuse a microphone service started from the background: said,
            // never a silent bass)
            Jam.serviceFailed()
            stopSelf()
            return START_NOT_STICKY
        }
        Jam.engineUp { up -> if (!up) stopSelf() }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        // the system ended the service: the card stops too (never live with the input taken away)
        if (Jam.live && !Jam.simulated) Jam.stop("service ended")
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "neon_jam"
        private const val ID = 0x4A41
        private const val STOP = "com.neontokyo.os.JAM_STOP"

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, JamService::class.java)) }
                .onFailure { Log.w("NeonJam", "the service didn't start", it); Jam.serviceFailed() }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, JamService::class.java)) }
        }
    }
}
