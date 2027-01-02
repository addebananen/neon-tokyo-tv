package com.lumera.app.assist

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.util.Log
import java.io.File

/** The way to the ears and the mouth in their own process, and to their models. */
internal object VoiceLink {
    /** This edition can hear and speak. */
    const val CAN = true

    fun here(context: Context): Boolean = VoiceModels.here(context)
    fun fetch(context: Context, at: (Float) -> Unit): Boolean = VoiceModels.fetch(context, at)
    fun fits(context: Context): Boolean = VoiceModels.fits(context)
    fun forget(context: Context) = VoiceModels.forget(context)
    fun phrases(context: Context): List<String> = context.assets.open("assist/phrases.txt").bufferedReader().readLines()
    /** [context]: the overlay service's own, which the system lets hear and be heard at any time. */
    fun open(context: Context, hears: VoiceHears): VoiceEngine? = Engine(context, hears)

    private class Engine(private val context: Context, private val hears: VoiceHears) : VoiceEngine {
        private val main = Handler(Looper.getMainLooper())
        private var link: Messenger? = null
        private var bound = false
        private val waiting = ArrayDeque<Message>()
        /** What is said before the voice's own process is there ([FirstWords]). */
        private var first: FirstWords? = null
        private var wentAt = 0L
        private val back = Messenger(Handler(Looper.getMainLooper()) { m ->
            when (m.what) {
                VoiceService.LEVEL -> hears.level(m.arg1 / 1000f)
                VoiceService.PARTIAL -> hears.partial(m.data.getString("text").orEmpty())
                VoiceService.HEARD -> {
                    val sure = m.data.getFloatArray("sure") ?: FloatArray(0)
                    hears.heard(m.data.getStringArray("text").orEmpty().mapIndexed { i, t -> t to sure.getOrElse(i) { 0f } }, m.data.getString("free"))
                }
                VoiceService.SPOKE -> hears.spoke()
                VoiceService.LIPS -> m.data.getByteArray("lips")?.let { hears.lips(m.data.getInt("from") / Mouth.RATE.toFloat(), it) }
                VoiceService.CLOCK -> hears.clock(m.data.getLong("zero"))
                VoiceService.FAILED -> hears.failed(VoiceTrouble.entries[m.arg1.coerceIn(VoiceTrouble.entries.indices)])
            }
            true
        })
        private val idle = Runnable { rest() }

        private val wire = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                link = Messenger(service)
                if (events.isNotEmpty()) send(VoiceService.NAMES, data = told())
                while (true) send(waiting.removeFirstOrNull() ?: break)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                // (the process went, for want of memory or by a fault: the next press starts it again)
                Log.w("NeonVoice", "the voice went")
                link = null
                off()
                hears.failed(VoiceTrouble.Engine)
                // (ready again after a while, where there is room; not time after time should it fall each time)
                val now = android.os.SystemClock.elapsedRealtime()
                if (wentAt == 0L || now - wentAt > 30 * 60_000L) { wentAt = now; main.postDelayed({ if (link == null) Assist.warm() }, 60_000L) }
            }
        }

        private fun off() {
            if (bound) runCatching { context.unbindService(wire) }
            bound = false
            link = null
            first?.drop()
            first = null
        }

        private fun send(m: Message) {
            m.replyTo = back
            val l = link
            if (l == null) {
                waiting.addLast(m)
                if (!bound) bound = runCatching { context.bindService(Intent(context, VoiceService::class.java), wire, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT or Context.BIND_INCLUDE_CAPABILITIES) }.getOrDefault(false)
                if (!bound) { waiting.clear(); first?.drop(); first = null; main.post { hears.failed(VoiceTrouble.Engine) } }
            } else runCatching { l.send(m); if (m.what == VoiceService.LISTEN) first?.sent() }.onFailure { off(); hears.failed(VoiceTrouble.Engine) }
            main.removeCallbacks(idle)
            // (always ready: it stays until a game begins)
            if (!AssistPrefs.ready(context) || com.lumera.app.os.OsGames.inFront != null) main.postDelayed(idle, if (com.lumera.app.os.OsGames.inFront != null) IN_GAME_MS else STAYS_MS)
        }

        private fun send(what: Int, a: Int = 0, b: Int = 0, data: Bundle? = null) = send(Message.obtain(null, what, a, b).also { if (data != null) it.data = data })

        override fun warm() = send(VoiceService.WARM)
        override fun listen(hold: Boolean) {
            first?.drop()
            // (not there yet, and it takes a second or two: the words said meanwhile are heard here and handed over)
            first = if (link == null) FirstWords.begin(context) else null
            send(VoiceService.LISTEN, if (hold) 1 else 0, data = first?.let { f -> Bundle().apply { putParcelable(VoiceService.FIRST, f.out) } })
        }
        override fun tapped() { if (link != null) send(VoiceService.TAPPED) else waiting.addLast(Message.obtain(null, VoiceService.TAPPED)) }
        override fun stop() { first?.end(); if (link != null) send(VoiceService.STOP) else waiting.addLast(Message.obtain(null, VoiceService.STOP)) }
        override fun cancel() { first?.drop(); first = null; waiting.clear(); if (link != null) send(VoiceService.CANCEL) }
        override fun say(text: String, swedish: Boolean, voice: AssistVoice) = send(VoiceService.SAY, if (swedish) 1 else 0, 0, Bundle().apply { putString("text", text); putFloat("small", voice.small); putFloatArray("of", voice.of) })

        override fun names(all: Map<String, List<String>>) {
            val text = buildString { for ((k, l) in all) if (k != EVENT) for (n in l) append(k).append('\t').append(n.replace('\t', ' ').replace('\n', ' ')).append('\n') }
            // (what stands in the calendar is never written down in the open: it is told to the voice's own process, which keeps it in memory)
            val coming = all[EVENT].orEmpty()
            val new = coming != events
            events = coming
            val f = File(context.filesDir, VoiceService.NAMES_FILE)
            if (f.exists() && f.readText() == text) { if (new) main.post { if (link != null) send(VoiceService.NAMES, data = told()) }; return }
            val half = File(f.path + ".new")
            half.writeText(text)
            half.renameTo(f)
            main.post { if (link != null) send(VoiceService.NAMES, data = told()) }
        }
        @Volatile private var events: List<String> = emptyList()
        private fun told() = Bundle().apply { putStringArray(EVENT, events.toTypedArray()) }

        override fun rest() {
            main.removeCallbacks(idle)
            waiting.clear()
            off()
        }
    }

    private const val EVENT = "event"
    /** Nobody has talked for this long: the memory is given back. */
    private const val STAYS_MS = 10 * 60_000L
    /** And beside a game, which needs it more. */
    private const val IN_GAME_MS = 60_000L
}
