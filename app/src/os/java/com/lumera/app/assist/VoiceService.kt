package com.lumera.app.assist

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * The ears and the mouth in a process of their own (":voice"): a gigabyte of model beside Home's
 * own memory, not in it, and gone with the process when nobody has talked for a while. Nothing
 * that is heard is kept or leaves the box.
 *
 * It listens from the moment of the press, also while it is still getting ready; what was said
 * before it was ready is read as soon as it is.
 */
class VoiceService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val mind = Executors.newSingleThreadExecutor { r -> Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT); r.run() }, "voice-mind") }
    private val throat = HandlerThread("voice-mouth", Process.THREAD_PRIORITY_DEFAULT).apply { start() }
    private val throatH by lazy { Handler(throat.looper) }
    private var to: Messenger? = null

    /** Ahead of other work only while somebody waits for it: opening the models (and the threads that start there, for good) is nobody's hurry, and ran beside Home's own drawing. */
    private inline fun prompt(work: () -> Unit) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
        try { work() } finally { Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT) }
    }

    @Volatile private var ears: Ears? = null
    @Volatile private var mouth: Mouth? = null
    @Volatile private var lm: SpeechLm? = null
    private val cue: FloatArray by lazy {
        val b = ByteBuffer.wrap(assets.open("assist/cue.pcm").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        FloatArray(b.remaining()) { b.get(it) / 32768f }
    }

    /** Which listening this is: one that was given up says nothing more. */
    @Volatile private var turn = 0
    @Volatile private var stopped = false
    @Volatile private var saying = 0

    private val inbox = Messenger(Handler(Looper.getMainLooper()) { m ->
        m.replyTo?.let { to = it }
        when (m.what) {
            WARM -> warm()
            LISTEN -> listen(m.arg1 == 1, @Suppress("DEPRECATION") m.peekData()?.getParcelable(FIRST))
            STOP -> stopped = true
            TAPPED -> holding = false
            CANCEL -> { turn++; saying++ }
            SAY -> say(m.data.getString("text").orEmpty(), m.arg1 == 1, m.data.getFloatArray("of") ?: FloatArray(10).also { it[2] = 1f }, m.data.getFloat("small", 1f))
            NAMES -> { val e = m.data.getStringArray("event")?.toList().orEmpty(); mind.execute { events = e; learn() } }
        }
        true
    })

    override fun onBind(intent: Intent?): IBinder = inbox.binder

    override fun onUnbind(intent: Intent?): Boolean {
        // (the whole process goes: the models' memory comes back at once, not when the system feels like it)
        turn++
        saying++
        main.postDelayed({ Process.killProcess(Process.myPid()) }, 150)
        return false
    }

    private fun tell(what: Int, arg: Int = 0, fill: Bundle.() -> Unit = {}) {
        val m = Message.obtain(null, what, arg, 0)
        m.data = Bundle().apply(fill)
        runCatching { to?.send(m) }
    }

    private fun warm() {
        mind.execute { ready() }
        throatH.post { voice() }
    }

    private fun ready(): Ears? = ears ?: runCatching {
        val t = SystemClock.elapsedRealtime()
        val e = Ears(File(VoiceModels.dir(this), "ears"), THREADS)
        ears = e
        Log.i(TAG, "ears ready in ${SystemClock.elapsedRealtime() - t} ms")
        if (lm == null) learn()
        e
    }.onFailure { Log.e(TAG, "the ears would not open", it) }.getOrNull()

    /** What each sound is like in these voices (assist/lips.bin, learned from them): without it the mouth goes by how loud it is. */
    private fun lipEar() = runCatching { assets.open("assist/lips.bin").use { s -> val b = java.nio.ByteBuffer.wrap(s.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer(); LipEar(FloatArray(b.remaining()).also { b.get(it) }) } }.onFailure { Log.w(TAG, "no lips", it) }.getOrNull()

    private fun voice(): Mouth? = mouth ?: runCatching { Mouth(File(VoiceModels.dir(this), "mouth"), 2, lipEar()).also { mouth = it } }.onFailure { Log.e(TAG, "the mouth would not open", it) }.getOrNull()

    /** The ways to say things, with the box's own names in them: under a second. */
    private fun learn() {
        runCatching {
            val t = SystemClock.elapsedRealtime()
            val own = names(File(filesDir, NAMES_FILE).takeIf { it.exists() }?.readLines().orEmpty() + events.map { "event\t$it" })
            val said = names(assets.open("assist/words.txt").bufferedReader().readLines().filter { it.isNotBlank() && it[0] != '#' }.flatMap { l -> l.substringAfter(": ").split(';').map { l.substringBefore(':') + "\t" + it } })
            val all = (own.keys + said.keys).associateWith { k -> (own[k].orEmpty() + said[k].orEmpty()).distinct() }
            lm = SpeechLm(SpeechText(assets.open("assist/phrases.txt").bufferedReader().readLines(), all).lines())
            Log.i(TAG, "learned ${all.values.sumOf { it.size }} names in ${SystemClock.elapsedRealtime() - t} ms")
        }.onFailure { Log.w(TAG, "could not learn the names", it) }
    }

    /** What stands in the calendar, told when it is there ([VoiceLink]); never in a file. */
    private var events: List<String> = emptyList()

    private fun names(lines: List<String>) = lines.filter { '\t' in it }.groupBy({ it.substringBefore('\t') }, { it.substringAfter('\t') })

    private fun listen(hold: Boolean, first: ParcelFileDescriptor?) {
        val me = ++turn
        saying++
        stopped = false
        holding = hold
        unfinished = false
        mind.execute { ready() }
        thread(name = "voice-ear") { try { hear(me, first) } finally { runCatching { first?.close() } } }
    }

    @SuppressLint("MissingPermission")
    /** The button is held: it listens until it is let go, however long one thinks. */
    @Volatile private var holding = false
    /** What was read so far ends in a word that leads on ("sätt en timer på ..."): it waits a little longer. */
    @Volatile private var unfinished = false

    /** [first]: the sound of this listening from its first word, heard where the button was pressed ([FirstWords]); null: heard here. */
    private fun hear(me: Int, first: ParcelFileDescriptor?) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val fake = File(filesDir, TEST_FILE).takeIf { it.exists() }
        if (fake == null && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return fail(me, VoiceTrouble.NotAllowed)
        val sound = FloatArray(RATE * MOST_S)
        var size = 0
        val end = Ending()
        val step = RATE / 10
        // (the CI has no microphone to speak into: a sound file in its place)
        var from: (ShortArray) -> Int
        var rec: AudioRecord? = null
        fun open(): AudioRecord? = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE))
                .also { it.startRecording() }.takeIf { it.recordingState == AudioRecord.RECORDSTATE_RECORDING }
        }.getOrNull()
        // (true while it comes from there: it ends where that ends, also when the button is let go)
        var piped = false
        if (fake != null) {
            runCatching { first?.close() }
            val b = ByteBuffer.wrap(fake.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            from = { s -> Thread.sleep(100); val n = minOf(s.size, b.remaining()); b.get(s, 0, n); s.fill(0, n); s.size }
        } else if (first != null) {
            piped = true
            val i = FileInputStream(first.fileDescriptor)
            val b = ByteArray(step * 2)
            from = { s ->
                var n = 0
                while (n < s.size * 2) { val k = runCatching { i.read(b, n, s.size * 2 - n) }.getOrDefault(-1); if (k <= 0) break; n += k }
                ByteBuffer.wrap(b, 0, n / 2 * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(s, 0, n / 2)
                n / 2
            }
        } else {
            val r = open() ?: return fail(me, VoiceTrouble.NoMicrophone)
            rec = r
            from = { s -> r.read(s, 0, s.size) }
        }
        // what has been read so far: its sound, and how much of the recording it is of
        var read: Ears.Heard? = null
        var readTo = 0
        var busy = false
        var askedAt = 0
        val lock = Object()
        fun look(partial: Boolean) {
            val n = size
            synchronized(lock) { busy = true }
            askedAt = n
            mind.execute {
                if (turn == me) {
                    val e = ready()
                    if (e != null) prompt {
                        val h = e.hear(sound, n, cue)
                        if (partial && turn == me) {
                            val text = e.read(h, lm, 3).firstOrNull()?.text
                            unfinished = text != null && Repairs.leadsOn(text)
                            if (turn == me && !text.isNullOrBlank()) tell(PARTIAL) { putString("text", text) }
                        }
                        synchronized(lock) { read = h; readTo = n }
                    }
                }
                synchronized(lock) { busy = false; lock.notifyAll() }
            }
        }
        val buf = ShortArray(step)
        try {
            var early = -1
            while (turn == me && size + step <= sound.size) {
                var n = from(buf)
                // (the microphone would not open there: here, then)
                if (n <= 0 && piped && size == 0) { piped = false; val r = open() ?: return fail(me, VoiceTrouble.NoMicrophone); rec = r; from = { s -> r.read(s, 0, s.size) }; n = from(buf) }
                if (n <= 0) { if (size == 0) return fail(me, VoiceTrouble.NoMicrophone); break }
                for (i in 0 until n) sound[size + i] = buf[i] / 32768f
                val level = end.step(sound, size, size + n)
                size += n
                tell(LEVEL, (level * 1000).toInt())
                if (stopped && !piped) break
                // (held, but the remote never said that it was let go: three seconds of quiet are enough)
                if (if (holding) end.began && end.silence >= 30 else end.over && (!end.began || !unfinished || end.silence >= 17)) break
                val idle = synchronized(lock) { !busy }
                // (two tenths of quiet: read already, so that the answer is there when it is sure that one has stopped)
                if (idle && end.began && end.silence == 2 && early != size) { early = size; look(true) }
                else if (idle && end.began && ears != null && size - askedAt > RATE * 6 / 10) look(true)
            }
        } finally { rec?.runCatching { stop(); release() } }
        if (turn != me) return
        if (!end.began && !(holding && end.top > 0.01f)) { tell(HEARD) { putStringArray("text", emptyArray()); putFloatArray("sure", FloatArray(0)) }; return }
        // (read already to where one went quiet: nothing more to hear)
        val spokenTo = size - end.silence * step
        synchronized(lock) { while (busy) lock.wait(50) }
        mind.execute {
            if (turn != me) return@execute
            val t = SystemClock.elapsedRealtime()
            val e = ready() ?: return@execute fail(me, VoiceTrouble.Engine)
            prompt {
                val h = synchronized(lock) { read?.takeIf { readTo >= spokenTo + step } } ?: e.hear(sound, size, cue)
                val best = e.read(h, lm)
                val free = e.read(h, null, 2).firstOrNull()?.text
                Log.i(TAG, "read ${size / (RATE / 1000)} ms of sound in ${SystemClock.elapsedRealtime() - t} ms")
                if (turn == me) tell(HEARD) {
                    putStringArray("text", best.map { it.text }.toTypedArray())
                    putFloatArray("sure", best.map { it.sure }.toFloatArray())
                    putString("free", free)
                }
            }
        }
    }

    private fun fail(me: Int, why: VoiceTrouble) { Log.w(TAG, "no ears: $why"); if (turn == me) tell(FAILED, why.ordinal) }

    private fun say(text: String, swedish: Boolean, who: FloatArray, small: Float) {
        val me = ++saying
        throatH.post {
            if (saying != me) return@post
            val m = voice()
            if (m == null) { tell(SPOKE); return@post }
            var track: AudioTrack? = null
            var wrote = 0
            var clock: Thread? = null
            val t = SystemClock.elapsedRealtime()
            Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
            runCatching {
                m.say(text, Mouth.Who(who), swedish, small) { x, lips ->
                    if (saying != me) return@say false
                    val out = track ?: AudioTrack.Builder()
                        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(AudioFormat.Builder().setSampleRate(Mouth.RATE).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(Mouth.RATE * 4).setTransferMode(AudioTrack.MODE_STREAM).build().also { it.play(); track = it; Log.i(TAG, "speaks after ${SystemClock.elapsedRealtime() - t} ms") }
                    if (lips != null) tell(LIPS) { putByteArray("lips", lips.pack()); putInt("from", wrote) }
                    if (clock == null) clock = clock(out, me)
                    var at = 0
                    while (at < x.size && saying == me) { val n = out.write(x, at, minOf(4410, x.size - at), AudioTrack.WRITE_BLOCKING); if (n <= 0) break; at += n; wrote += n }
                    saying == me
                }
                // (said to the end before it is called said)
                val until = SystemClock.elapsedRealtime() + 2_000
                while (saying == me && (track?.playbackHeadPosition ?: wrote) < wrote && SystemClock.elapsedRealtime() < until) Thread.sleep(20)
            }.onFailure { Log.w(TAG, "could not say it", it) }
            clock?.interrupt(); runCatching { clock?.join(200) }
            track?.runCatching { if (saying != me) pause(); stop(); release() }
            Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
            if (saying == me) tell(SPOKE)
        }
    }

    /** Tells when the first of [out] was heard, as near as the box knows it, and again should that move: the mouth goes by it. */
    private fun clock(out: AudioTrack, me: Int) = Thread({
        val at = AudioTimestamp(); var told = 0L; val since = System.nanoTime()
        runCatching {
            while (saying == me && !Thread.interrupted()) {
                val sure = out.getTimestamp(at) && at.framePosition > 0
                val head = out.playbackHeadPosition
                val zero = if (sure) at.nanoTime - at.framePosition * 1_000_000_000L / Mouth.RATE
                    // (a box that does not say: by what it has taken, and the time that takes to come out)
                    else if (head > 0 && System.nanoTime() - since > 250_000_000L) System.nanoTime() - head * 1_000_000_000L / Mouth.RATE + 40_000_000L else 0L
                if (zero != 0L && (told == 0L || kotlin.math.abs(zero - told) > 7_000_000L)) { told = zero; tell(CLOCK) { putLong("zero", zero) } }
                Thread.sleep(if (told == 0L) 8L else 40L)
            }
        }
    }, "neon-lips").apply { priority = Thread.MAX_PRIORITY; start() }

    internal companion object {
        const val WARM = 1
        const val LISTEN = 2
        const val STOP = 3
        const val TAPPED = 17
        const val CANCEL = 4
        const val SAY = 5
        const val NAMES = 6
        const val LEVEL = 11
        const val PARTIAL = 12
        const val HEARD = 13
        const val SPOKE = 14
        const val FAILED = 15
        const val LIPS = 18
        const val CLOCK = 19
        const val NAMES_FILE = "assist-names.tsv"
        /** The pipe of [FirstWords] in a [LISTEN]. */
        const val FIRST = "first"
        const val TEST_FILE = "assist-test.pcm"
        private const val RATE = 16_000
        private const val MOST_S = 16
        private const val THREADS = 4
        private const val TAG = "NeonVoice"
    }
}
