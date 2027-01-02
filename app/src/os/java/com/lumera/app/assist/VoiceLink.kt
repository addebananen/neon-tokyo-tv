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
    fun forget(context: Context) = VoiceModels.forget(context)
    fun phrases(context: Context): List<String> = context.assets.open("assist/phrases.txt").bufferedReader().readLines()
    /** [context]: the overlay service's own, which the system lets hear and be heard at any time. */
    fun open(context: Context, hears: VoiceHears): VoiceEngine? = Engine(context, hears)

    private class Engine(private val context: Context, private val hears: VoiceHears) : VoiceEngine {
        private val main = Handler(Looper.getMainLooper())
        private var link: Messenger? = null
        private var bound = false
        private val waiting = ArrayDeque<Message>()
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
                while (true) send(waiting.removeFirstOrNull() ?: break)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                // (the process went, for want of memory or by a fault: the next press starts it again)
                Log.w("NeonVoice", "the voice went")
                link = null
                off()
                hears.failed(VoiceTrouble.Engine)
            }
        }

        private fun off() {
            if (bound) runCatching { context.unbindService(wire) }
            bound = false
            link = null
        }

        private fun send(m: Message) {
            m.replyTo = back
            val l = link
            if (l == null) {
                waiting.addLast(m)
                if (!bound) bound = runCatching { context.bindService(Intent(context, VoiceService::class.java), wire, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT or Context.BIND_INCLUDE_CAPABILITIES) }.getOrDefault(false)
                if (!bound) { waiting.clear(); main.post { hears.failed(VoiceTrouble.Engine) } }
            } else runCatching { l.send(m) }.onFailure { off(); hears.failed(VoiceTrouble.Engine) }
            main.removeCallbacks(idle)
            // (always ready: it stays until a game begins)
            if (!AssistPrefs.ready(context) || com.lumera.app.os.OsGames.inFront != null) main.postDelayed(idle, STAYS_MS)
        }

        private fun send(what: Int, a: Int = 0, b: Int = 0, data: Bundle? = null) = send(Message.obtain(null, what, a, b).also { if (data != null) it.data = data })

        override fun warm() = send(VoiceService.WARM)
        override fun listen(hold: Boolean) = send(VoiceService.LISTEN, if (hold) 1 else 0)
        override fun tapped() { if (link != null) send(VoiceService.TAPPED) else waiting.addLast(Message.obtain(null, VoiceService.TAPPED)) }
        override fun stop() { if (link != null) send(VoiceService.STOP) else waiting.addLast(Message.obtain(null, VoiceService.STOP)) }
        override fun cancel() { waiting.clear(); if (link != null) send(VoiceService.CANCEL) }
        override fun say(text: String, swedish: Boolean, voice: AssistVoice) = send(VoiceService.SAY, if (swedish) 1 else 0, voice.speaker, Bundle().apply { putString("text", text); putFloat("small", voice.small); putInt("with", voice.with); putFloat("share", voice.share) })

        override fun names(all: Map<String, List<String>>) {
            val text = buildString { for ((k, l) in all) for (n in l) append(k).append('\t').append(n.replace('\t', ' ').replace('\n', ' ')).append('\n') }
            val f = File(context.filesDir, VoiceService.NAMES_FILE)
            if (f.exists() && f.readText() == text) return
            val half = File(f.path + ".new")
            half.writeText(text)
            half.renameTo(f)
            main.post { if (link != null) send(VoiceService.NAMES) }
        }

        override fun rest() {
            main.removeCallbacks(idle)
            waiting.clear()
            off()
        }
    }

    /** Nobody has talked for this long: the memory is given back. */
    private const val STAYS_MS = 10 * 60_000L
}
