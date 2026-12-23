package com.lumera.app.os.share

import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Neon Tokyo OS: Android phones' screen mirroring (Miracast: Samsung's Smart View, Xiaomi's and
 * OnePlus' Cast) through the receiver the SK3's firmware already has, Rockchip's "WifiDisplay"
 * (com.rockchip.wfd, a system app). Only a system app may tell Wi-Fi Direct that the box is a
 * screen (CONFIGURE_WIFI_DISPLAY is signature-only), so the box is offered to Android phones while
 * that receiver's own screen is open: the screen-sharing page opens it on OK.
 * (Its one exported way in, checked in the firmware: .WifiDisplayActivity, MAIN/LAUNCHER; its
 * service is not exported.) Untested on the box until it arrives.
 */
object RockchipWfd {
    private const val TAG = "ScreenShare"
    const val PACKAGE = "com.rockchip.wfd"
    private const val ACTIVITY = "com.rockchip.wfd.WifiDisplayActivity"

    fun available(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess

    /** Opens the receiver for Android phones; false where the box has none. */
    fun open(context: Context): Boolean {
        if (!available(context)) return false
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_MAIN).setClassName(PACKAGE, ACTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Log.i(TAG, "Android receiver opened")
            true
        }.onFailure { Log.w(TAG, "Android receiver didn't open: ${it.message}") }.getOrDefault(false)
    }
}
