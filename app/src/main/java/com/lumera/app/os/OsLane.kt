package com.lumera.app.os

import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock

/**
 * Neon Tokyo OS: a thread with a queue (the remote's keys, the phone's page, what is playing, the
 * glass) that outlives a fault in one of its messages. Android's own HandlerThread ends with it,
 * everything posted later goes unanswered, and the process Home lives in goes down; here, on the
 * box, that message is lost, the journal says so, and the queue goes on. One that keeps failing
 * ends as before (OsSurvive.again): the fresh process is the cure then.
 */
class OsLane(name: String, priority: Int = Process.THREAD_PRIORITY_DEFAULT) : HandlerThread(name, priority) {
    override fun onLooperPrepared() {
        if (!NeonOs.box) return
        val faults = ArrayDeque<Long>()
        while (true) {
            try {
                // (returns once the queue is told to quit; the thread's own loop then ends at once)
                Looper.loop()
                return
            } catch (e: Throwable) {
                if (!OsSurvive.again(faults, SystemClock.uptimeMillis(), e)) throw e
                OsHealth.caught("thread $name", e)
            }
        }
    }
}
