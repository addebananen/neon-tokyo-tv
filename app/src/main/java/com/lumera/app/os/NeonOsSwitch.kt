package com.lumera.app.os

import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * The Google TV app's switch between the Neon Tokyo OS look (NeonOs.lite) and the classic Neon
 * Tokyo. The choice is read once as a process starts, so every screen of a process agrees: turning
 * it saves the choice, brings Home up again in a new process and ends this one.
 */
object NeonOsSwitch {
    fun turn(context: Context, on: Boolean) {
        if (NeonOs.box) return
        val app = context.applicationContext
        NeonOs.setLook(app, on)
        Log.i("NeonOs", "OS look ${if (on) "on" else "off"}: starting again")
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(app.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val start = home.takeIf { app.packageManager.resolveActivity(it, 0) != null }
            ?: app.packageManager.getLaunchIntentForPackage(app.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        runCatching { start?.let { app.startActivity(it) } }
        // (a moment for the start to reach the system before this process goes)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            android.os.Process.killProcess(android.os.Process.myPid())
        }, 300L)
    }
}

/**
 * `adb shell am broadcast -n com.neontokyo.tv/com.lumera.app.os.NeonOsLookReceiver --ez on false`:
 * the Google TV app's OS look saved off (or on) for the next start, and the app's process ended so
 * the next activity starts with it (the CI's classic smoke test). DUMP-protected in the manifest.
 */
class NeonOsLookReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (NeonOs.box || !intent.hasExtra("on")) return
        val on = intent.getBooleanExtra("on", true)
        NeonOs.setLook(context.applicationContext, on)
        Log.i("NeonOs", "OS look saved ${if (on) "on" else "off"} from adb; the process ends")
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            android.os.Process.killProcess(android.os.Process.myPid())
        }, 200L)
    }
}
