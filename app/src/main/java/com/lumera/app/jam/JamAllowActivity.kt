package com.lumera.app.jam

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle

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
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        done(grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
    }

    private fun done(yes: Boolean) {
        if (yes) Jam.start(applicationContext, "allowed")
        finish()
        overridePendingTransition(0, 0)
    }

    companion object {
        fun ask(context: Context) {
            runCatching {
                context.startActivity(Intent(context, JamAllowActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
            }
        }
    }
}
