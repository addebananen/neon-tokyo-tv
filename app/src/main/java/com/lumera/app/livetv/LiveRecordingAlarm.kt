package com.lumera.app.livetv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager

/**
 * Neon Tokyo OS on the box: a recording set for later is due (its alarm, a minute before it), or
 * the box has started. Sets the recordings going again by the wall clock, the box held awake for
 * the moment it takes; the recording keeps it awake itself from then on (speed round 12: set only
 * in memory, and only once Live TV had been opened, a recording was lost to an update or a sleep).
 */
class LiveRecordingAlarm : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!com.lumera.app.BuildConfig.NEON_OS) return
        if (intent.action != DUE && intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext
        val pending = goAsync()
        val awake = (app.getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NeonTokyo:recording-due")
            ?.apply { setReferenceCounted(false); acquire(20_000L) }
        Thread {
            try {
                LiveRecordings.wake(app)
            } catch (e: Exception) {
                android.util.Log.w("NeonRecord", "wake: ${e.message}")
            } finally {
                runCatching { if (awake?.isHeld == true) awake.release() }
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val DUE = "com.lumera.app.livetv.RECORDING_DUE"
    }
}
