package com.lumera.app.assist

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.text.Normalizer
import java.util.Random
import kotlin.math.ceil

/**
 * The voice: Supertone's Supertonic 3 (code MIT, weights OpenRAIL-M), Swedish and English from
 * the same ten speakers, made on the box. A sentence starts to be heard after its first clause.
 */
internal class Mouth(dir: File, threads: Int, private val ear: LipEar?) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val opts = OrtSession.SessionOptions().apply { setIntraOpNumThreads(threads) }
    private fun open(dir: File, n: String) = env.createSession(File(dir, "$n.int8.onnx").path, opts)
    private val length = open(dir, "duration_predictor")
    private val words = open(dir, "text_encoder")
    private val paint = open(dir, "vector_estimator")
    private val sound = open(dir, "vocoder")
    private val ids = IntArray(65_536).also { ByteBuffer.wrap(File(dir, "unicode_indexer.bin").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(it) }
    private val styles = ByteBuffer.wrap(File(dir, "voice.bin").readBytes()).order(ByteOrder.LITTLE_ENDIAN).let { b -> b.position(48); b.slice().order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer() }
    private val random = Random(7)

    /** One of the ten (0-4 women, 5-9 men), with a [share] of another in it. */
    class Who(val of: FloatArray)

    private fun style(from: Int, n: Int) = FloatArray(n).also { val b = styles.duplicate(); b.position(from); b.get(it) }
    /** [n] numbers of [of] each, together. [pace]: how fast it talks is taken only from those it is something of. */
    private fun style(w: Who, from: Int, n: Int, pace: Boolean = false): FloatArray {
        val all = w.of.sumOf { it.coerceAtLeast(0f).toDouble() }.toFloat().coerceAtLeast(0.01f); val y = FloatArray(n)
        for (k in 0..9) { val much = w.of.getOrElse(k) { 0f }.let { if (pace) it.coerceAtLeast(0f) / all else it }; if (much != 0f) { val a = style(from + k * n, n); for (i in 0 until n) y[i] += a[i] * much } }
        return y
    }
    private fun t(x: FloatArray, vararg s: Long) = OnnxTensor.createTensor(env, FloatBuffer.wrap(x), s)
    private fun floats(r: OrtSession.Result) = (r.get(0) as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also { b.get(it) } }

    private fun clean(text: String, swedish: Boolean): String {
        var s = Normalizer.normalize(text, Normalizer.Form.NFKD).replace('–', '-').replace('’', '\'').replace('·', ',').replace('…', '.').replace(Regex("[\\[\\]|/#_\"“”]"), " ")
        s = s.replace(Regex(" +([,.!?])"), "$1").replace(Regex("\\s+"), " ").trim()
        if (s.lastOrNull() !in ".!?".toList()) s += "."
        val l = if (swedish) "sv" else "en"
        return "<$l>$s</$l>"
    }

    /**
     * [text] said by [voice] (of ten: 0-4 women, 5-9 men), 44.1 kHz, a part at a time to [heard] with how the lips go; false from it stops.
     * [small]: by somebody that many times smaller: said so much slower, and then played so much faster,
     * which lifts its voice and its mouth alike and leaves the pace as it was. Nothing else is done to it: to lay its
     * notes anew afterwards made it sing, and made it a machine (2.1 of 5 for how human it is, 4.2 without).
     */
    fun say(text: String, voice: Who, swedish: Boolean, small: Float = 1f, speed: Float = PACE, heard: (FloatArray, Lips?) -> Boolean) {
        val ear = ear
        for (part in parts(text, swedish)) {
            val began = System.nanoTime()
            val x = make(part, voice, swedish, speed / small, steps)
            // (a box with much else to do says it with fewer passes rather than late)
            val took = (System.nanoTime() - began) / 1e9f / (x.size / RATE.toFloat() / small).coerceAtLeast(0.3f); steps = if (took > 0.8f) FEW else if (took < 0.45f) MANY else steps
            val said = if (ear == null) null else runCatching { ear.hear(x, RATE, part, swedish) }.onFailure { android.util.Log.w("NeonVoice", "no lips", it) }.getOrNull()
            android.util.Log.i("NeonVoice", "said %.1f s in %.1f s, %d passes, %s".format(x.size / RATE.toFloat() / small, (System.nanoTime() - began) / 1e9f, steps, if (said == null) "no lips" else "${said.size} sounds on its lips"))
            // (the air before and after it is not waited for)
            val loud = x.maxOf { kotlin.math.abs(it) } * 0.02f; val a = (x.indexOfFirst { kotlin.math.abs(it) > loud } - RATE / 25).coerceAtLeast(0) / (RATE / 100); val b = minOf(x.size, x.indexOfLast { kotlin.math.abs(it) > loud } + RATE / 7)
            val y = x.copyOfRange(a * (RATE / 100), b.coerceAtLeast(a * (RATE / 100) + 1))
            val lips = said?.let { l -> ear?.lips(l.map { Lips.Said(it.sound, (it.from - a).coerceAtLeast(0), (it.to - a).coerceAtLeast(0)) }, y, RATE, small) }
            if (!heard(smaller(y, small), lips)) return
        }
    }
    private var steps = MANY

    /** [x] played [k] times as fast, with what would fold back over the top taken off first. */
    private fun smaller(x: FloatArray, k: Float): FloatArray {
        if (k < 1.01f) return x
        val half = (12 * k).toInt(); val cut = 0.94f / k
        return FloatArray((x.size / k).toInt()) { i ->
            val at = i * k.toDouble(); val from = at.toInt(); var s = 0.0; var w = 0.0
            for (j in from - half + 1..from + half) {
                val d = at - j; val g = (if (kotlin.math.abs(d) < 1e-6) 1.0 else kotlin.math.sin(Math.PI * d * cut) / (Math.PI * d * cut)) * (0.5 + 0.5 * kotlin.math.cos(Math.PI * d / (half + 1)))
                w += g; if (j in x.indices) s += g * x[j]
            }
            (s / w).toFloat()
        }
    }

    /** Sentence by sentence; a "Hej!" alone is too little to get the voice going, and goes with what comes after. */
    private fun parts(text: String, swedish: Boolean): List<String> {
        val out = ArrayList<String>()
        for (p in (if (swedish) text.replace("Bluey", "Blui") else text).split(Regex("(?<=[.!?])\\s+")).map { it.trim() }.filter { it.isNotEmpty() }) {
            val was = out.lastOrNull()
            if (was != null && was.length <= 8) out[out.lastIndex] = was.trimEnd('.', '!', '?') + ", " + p.replaceFirstChar { it.lowercase() } else out += p
        }
        return out
    }

    private fun make(text: String, voice: Who, swedish: Boolean, speed: Float, steps: Int): FloatArray {
        val code = clean(text, swedish).map { ids[it.code].toLong() }.filter { it >= 0 }.toLongArray()
        val n = code.size.toLong()
        OnnxTensor.createTensor(env, LongBuffer.wrap(code), longArrayOf(1, n)).use { id -> t(FloatArray(code.size) { 1f }, 1, 1, n).use { mask ->
            t(style(voice, 0, 50 * 256), 1, 50, 256).use { look -> t(style(voice, 10 * 50 * 256, 128, pace = true), 1, 8, 16).use { pace ->
                val seconds = length.run(mapOf("text_ids" to id, "style_dp" to pace, "text_mask" to mask)).use { floats(it)[0] } / speed
                val samples = (seconds * RATE).toInt()
                val steps44 = ceil(samples / CHUNK.toDouble()).toInt().coerceAtLeast(1); val w = steps44.toLong()
                words.run(mapOf("text_ids" to id, "style_ttl" to look, "text_mask" to mask)).use { text1 ->
                    val meaning = text1.get(0) as OnnxTensor
                    var x = FloatArray(144 * steps44) { random.nextGaussian().toFloat() }
                    t(FloatArray(steps44) { 1f }, 1, 1, w).use { lm -> t(floatArrayOf(steps.toFloat()), 1).use { total ->
                        for (i in 0 until steps) t(x, 1, 144, w).use { nx -> t(floatArrayOf(i.toFloat()), 1).use { at ->
                            x = paint.run(mapOf("noisy_latent" to nx, "text_emb" to meaning, "style_ttl" to look, "latent_mask" to lm, "text_mask" to mask, "current_step" to at, "total_step" to total)).use { floats(it) }
                        } }
                    } }
                    return t(x, 1, 144, w).use { z -> sound.run(mapOf("latent" to z)).use { floats(it) } }.let { if (it.size > samples) it.copyOf(samples) else it }
                }
            } }
        } }
    }

    override fun close() { length.close(); words.close(); paint.close(); sound.close(); opts.close() }

    companion object {
        const val RATE = 44_100
        private const val CHUNK = 3072
        private const val PACE = 0.98f
        /** How many passes a sentence is made in: the more, the more human, and the longer it takes. */
        private const val MANY = 10; private const val FEW = 6
    }
}
