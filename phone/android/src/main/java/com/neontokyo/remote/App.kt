package com.neontokyo.remote

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Notes.make(this)
    }
}

/** The phone started again, or the app is new: the card follows the TV again without being opened. */
class Awake : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) CardService.follow(context)
    }
}
