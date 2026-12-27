package com.lumera.app.jam

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings

/**
 * Android's own question, once: may the bass mode hear the cable input (to Android a sound card's
 * input is a microphone). A see-through activity that asks and goes; on yes the bass starts.
 */
class JamAllowActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            done(true)
            return
        }
        askedAt = SystemClock.uptimeMillis()
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    private var askedAt = 0L

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val yes = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        // Android said no by itself, with no question on the screen ("don't ask again" earlier):
        // the app's own page in Settings, where the cable input can still be allowed
        val unasked = SystemClock.uptimeMillis() - askedAt < 350L
        if (!yes && grantResults.isNotEmpty() && unasked && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            JamWidgets.banner("Allow the cable input", "Permissions › Microphone, then play again", holdMs = 6_000L)
            back = false
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        done(yes)
    }

    private fun done(yes: Boolean) {
        if (yes) Jam.start(applicationContext, "allowed")
        finish()
        overridePendingTransition(0, 0)
        // the panel it was asked from comes back with the answer
        if (back) { back = false; JamPanel.open(applicationContext) }
    }

    companion object {
        /** The panel was open: it covers every window and takes every key, so it steps aside for the question. */
        private var back = false

        fun ask(context: Context) {
            back = JamPanel.isOpen
            if (back) JamPanel.close()
            runCatching {
                context.startActivity(Intent(context, JamAllowActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
            }
        }
    }
}
