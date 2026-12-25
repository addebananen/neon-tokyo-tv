package com.lumera.app.data.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import android.widget.Toast

/** Hears back from the update's install session: shows the TV's confirm screen, or why it failed. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { runCatching { context.startActivity(it) } }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> {
                // (our own update, not an app put on for the owner: the Updates page starts over)
                if (intent.getStringExtra(EXTRA_LABEL) == null) runCatching { com.lumera.app.launcher.homeUpdates(context).installEnded() }
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Log.w("UpdateInstall", "Install failed ($status): $message")
                if (status != PackageInstaller.STATUS_FAILURE_ABORTED) {
                    val label = intent.getStringExtra(EXTRA_LABEL)
                    Toast.makeText(context, if (label != null) "$label could not be installed" else "The update could not be installed", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    companion object {
        /** What is being installed, for the failure note, when it is not Neon Tokyo's own update. */
        const val EXTRA_LABEL = "label"
    }
}
