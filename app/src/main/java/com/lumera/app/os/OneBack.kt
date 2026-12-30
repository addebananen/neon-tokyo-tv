package com.lumera.app.os

import android.app.Activity
import android.view.KeyEvent

/**
 * Neon Tokyo OS: one press of Back is one step. Android goes back on the key's release, if it saw
 * the press go unused; and it remembers that press until a release reaches it. A list that closes
 * on the release itself (a film's sources) kept that release, so the press was still remembered
 * when the next Back came: the film took the press and closed, its page came up, and the release,
 * which nobody used there, took the page away too. Back from a film landed on the film app's home
 * whenever its sources had been looked at first (CI run 887). Each new press starts clean.
 */
object OneBack {
    /** Called with every key before the activity's own handling; never takes it. */
    fun begins(activity: Activity, e: KeyEvent): Boolean {
        if (NeonOs.active && e.keyCode == KeyEvent.KEYCODE_BACK && e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
            activity.window?.decorView?.keyDispatcherState?.reset()
        }
        return false
    }
}
