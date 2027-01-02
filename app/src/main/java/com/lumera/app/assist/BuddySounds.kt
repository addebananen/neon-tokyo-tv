package com.lumera.app.assist

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.lumera.app.launcher.HomeSounds
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsSounds
import kotlin.math.roundToInt

/**
 * Plays what it does ([BuddyScore]) as it does it. Made on a thread of its own the first time and
 * kept; one that is late begins where the movement is by then, so the two never part. It is silent
 * while it listens, keeps down while it speaks, and goes by the same switches as the system's other
 * sounds and its own ([AssistPrefs.sounds]).
 */
internal object BuddySounds {
    private const val TAG = "NeonAssist"
    private const val KEPT = 20
    /** At its loudest, of what the box is set to. */
    private const val LOUD = 0.42f

    private val hand by lazy { Handler(HandlerThread("buddy-sounds", Process.THREAD_PRIORITY_AUDIO).apply { start() }.looper) }
    private val made = object : LinkedHashMap<String, ShortArray>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, ShortArray>?) = size > KEPT }
    private var on: AudioTrack? = null
    @Volatile private var turn = 0

    private fun may(c: Context) = NeonOs.active && HomeSounds.enabled(c) && AssistPrefs.sounds(c) && (OsSounds.trying ?: OsSounds.voice).gain > 0f

    fun play(c: Context, v: AssistVoice, act: Act, speaks: Boolean) { if (Assist.hears) return hush(); start(c, "${v.name}|${act.name}", speaks) { BuddyScore.of(act, v.kin().tempo, v.hum) } }
    fun play(c: Context, v: AssistVoice, trip: TripKind) = start(c, "${v.name}|trip|${trip.name}", false) { BuddyScore.of(trip, v.hum) }

    /** At once silent: somebody is to be heard. */
    fun hush() { turn++; hand.post { stop() } }

    /** It began to speak, or is done: what still sounds goes down under the voice. */
    fun under(speaks: Boolean) { hand.post { runCatching { on?.setVolume(level(speaks)) } } }
    private fun level(speaks: Boolean) = LOUD * (OsSounds.trying ?: OsSounds.voice).gain * if (speaks) 0.45f else 1f

    /** Those that come most often, made before they are asked for. */
    fun warm(v: AssistVoice) { hand.postDelayed({ for (a in listOf(Act.Leave, Act.Nod, Act.Done, Act.Lost, Act.Timer, Act.LightsOut, Act.LightsOn)) runCatching { make("${v.name}|${a.name}") { BuddyScore.of(a, v.kin().tempo, v.hum) } } }, 4_000L) }

    private fun make(key: String, write: () -> FloatArray?): ShortArray? = made[key] ?: write()?.let { x -> ShortArray(x.size) { (x[it] * 32_000f).roundToInt().toShort() } }?.also { made[key] = it }

    private fun start(c: Context, key: String, speaks: Boolean, write: () -> FloatArray?) {
        val me = ++turn; val at = SystemClock.elapsedRealtime()
        if (!may(c)) return
        hand.post {
            if (turn != me) return@post
            stop()
            runCatching {
                val x = make(key, write) ?: return@post
                val from = ((SystemClock.elapsedRealtime() - at) * BuddyScore.RATE / 1000).toInt(); if (turn != me || from > x.size - 2_000) return@post
                val t = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(BuddyScore.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(x.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
                on = t
                t.write(x, 0, x.size); if (from > 400) t.playbackHeadPosition = from
                t.setVolume(level(speaks))
                t.play()
                hand.postDelayed({ if (on === t) stop() }, (x.size - from) * 1000L / BuddyScore.RATE + 300L)
            }.onFailure { Log.w(TAG, "no sound for it", it); stop() }
        }
    }

    private fun stop() { val t = on ?: return; on = null; runCatching { t.setVolume(0f); t.pause(); t.flush() }; runCatching { t.release() } }
}
