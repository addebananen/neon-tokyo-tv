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
internal class Mouth(dir: File, threads: Int) : AutoCloseable {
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

    private fun style(from: Int, n: Int) = FloatArray(n).also { val b = styles.duplicate(); b.position(from); b.get(it) }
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
     * [text] said by [voice] (0-4 women, 5-9 men), 44.1 kHz, a part at a time to [heard]; false from it stops.
     * [small]: by somebody that many times smaller: said so much slower, and then played so much faster,
     * which lifts its voice and its mouth alike and leaves the pace as it was.
     */
    fun say(text: String, voice: Int, swedish: Boolean, small: Float = 1f, speed: Float = 1.05f, steps: Int = 5, heard: (FloatArray) -> Boolean) {
        for (part in parts(text)) if (!heard(smaller(make(part, voice.coerceIn(0, 9), swedish, speed / small, steps), small))) return
    }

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

    private fun parts(text: String): List<String> = text.split(Regex("(?<=[.!?])\\s+")).map { it.trim() }.filter { it.isNotEmpty() }

    private fun make(text: String, voice: Int, swedish: Boolean, speed: Float, steps: Int): FloatArray {
        val code = clean(text, swedish).map { ids[it.code].toLong() }.filter { it >= 0 }.toLongArray()
        val n = code.size.toLong()
        OnnxTensor.createTensor(env, LongBuffer.wrap(code), longArrayOf(1, n)).use { id -> t(FloatArray(code.size) { 1f }, 1, 1, n).use { mask ->
            t(style(voice * 50 * 256, 50 * 256), 1, 50, 256).use { look -> t(style(10 * 50 * 256 + voice * 128, 128), 1, 8, 16).use { pace ->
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
    }
}
