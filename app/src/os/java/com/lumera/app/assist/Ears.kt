package com.lumera.app.assist

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.LongBuffer
import kotlin.math.exp
import kotlin.math.ln

/**
 * The ears: NVIDIA's Parakeet TDT 0.6b v3 (CC-BY-4.0), which knows 25 languages at once, run on
 * the box, with a way of writing down what it hears that is our own. On its own the model settles
 * on one language a sentence and bends the other into it; here several readings are followed side
 * by side, and each is weighed by what it sounds like and by what one may say to this box
 * ([SpeechLm]), in either language or both. The heavy part (the sound itself) is done once.
 */
internal class Ears(dir: File, threads: Int) : AutoCloseable {
    /** One reading of what was said; [sure] per letter, higher when it fits both sound and sense, [sense] how much of it is what one says to the box. */
    data class Reading(val text: String, val sure: Float, val sense: Float)

    private val env = OrtEnvironment.getEnvironment()
    private val wide = OrtSession.SessionOptions().apply { setIntraOpNumThreads(threads); setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT); addConfigEntry("session.use_mmap", "1") }
    private val one = OrtSession.SessionOptions().apply { setIntraOpNumThreads(1) }
    private val encoder = env.createSession(File(dir, "encoder.int8.onnx").path, wide)
    private val decoder = env.createSession(File(dir, "decoder.int8.onnx").path, one)
    private val joiner = env.createSession(File(dir, "joiner.int8.onnx").path, one)
    private val blank: Int
    private val pieces: Array<String?>

    init {
        val lines = File(dir, "tokens.txt").readLines()
        blank = lines.size - 1
        pieces = arrayOfNulls(lines.size)
        lines.forEach { l ->
            val t = l.substringBeforeLast(' ')
            if (!t.startsWith("<")) pieces[l.substringAfterLast(' ').toInt()] = t.replace('▁', ' ').lowercase().replace('’', '\'').filter { it.isLetterOrDigit() || it == ' ' || it == '\'' || it == ':' }
        }
    }

    private class State(val g: FloatArray, val a: FloatArray, val b: FloatArray)
    private class Path(val text: String, val sound: Float, val sense: Float, var state: State?) { var total = 0f }

    private fun tensor(x: FloatArray, vararg shape: Long) = OnnxTensor.createTensor(env, FloatBuffer.wrap(x), shape)

    private fun next(token: Int, s: State?): State {
        val a = s?.a ?: FloatArray(1280); val b = s?.b ?: FloatArray(1280)
        OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(token)), longArrayOf(1, 1)).use { t ->
            OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(1)), longArrayOf(1)).use { n ->
                tensor(a, 2, 1, 640).use { ta -> tensor(b, 2, 1, 640).use { tb ->
                    decoder.run(mapOf("targets" to t, "target_length" to n, "states.1" to ta, "onnx::Slice_3" to tb)).use { r -> return State(floats(r, 0), floats(r, 2), floats(r, 3)) }
                } }
            }
        }
    }

    private fun floats(r: OrtSession.Result, i: Int): FloatArray = (r.get(i) as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also { b.get(it) } }

    /** What the sound holds, 80 ms a step: done once, read as many times as one likes. */
    class Heard internal constructor(internal val steps: Array<FloatArray>)

    /**
     * [cue]: a word of Swedish heard first and never written down. An ear that has just heard
     * Swedish does not take "sätt på" for "set poor".
     */
    fun hear(sound: FloatArray, length: Int = sound.size, cue: FloatArray? = null): Heard {
        val x = if (cue == null) sound else cue.copyOf(cue.size + length).also { sound.copyInto(it, cue.size, 0, length) }
        val size = length + (cue?.size ?: 0); val skip = (cue?.size ?: 0) / STEP
        val t = Mel.frames(size).toLong()
        tensor(Mel.of(x, size), 1, Mel.BANDS.toLong(), t).use { m ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(t)), longArrayOf(1)).use { n ->
                encoder.run(mapOf("audio_signal" to m, "length" to n)).use { r ->
                    val out = r.get(0) as OnnxTensor
                    val steps = out.info.shape[2].toInt(); val all = floats(r, 0)
                    return Heard(Array(maxOf(0, steps - skip)) { s -> FloatArray(WIDTH) { all[it * steps + s + skip] } })
                }
            }
        }
    }

    /** The likeliest readings, best first. Without [sense] it writes what it hears, as the model would. */
    fun read(heard: Heard, sense: SpeechLm?, wideness: Int = 6): List<Reading> {
        val end = heard.steps.size
        val at = Array(end + 6) { HashMap<String, Path>() }
        val done = HashMap<String, Path>()
        fun put(t: Int, p: Path) {
            p.total = p.sound + SENSE * p.sense + LETTER * p.text.length
            val m = if (t >= end) done else at[t]
            val o = m[p.text]
            if (o == null || p.total > o.total) m[p.text] = p
        }
        put(0, Path("^", 0f, 0f, next(blank, null)))
        val score = FloatArray(blank + 1); val dur = FloatArray(5)
        for (t in 0 until end) {
            var now = at[t].values.sortedByDescending { it.total }.take(wideness)
            at[t].clear()
            var round = 0
            while (now.isNotEmpty() && round++ < 5) {
                val n = now.size
                val e = FloatArray(n * WIDTH); val g = FloatArray(n * 640)
                now.forEachIndexed { i, p -> heard.steps[t].copyInto(e, i * WIDTH); p.state!!.g.copyInto(g, i * 640) }
                val out = tensor(e, n.toLong(), WIDTH.toLong(), 1).use { te -> tensor(g, n.toLong(), 640, 1).use { tg -> joiner.run(mapOf("encoder_outputs" to te, "decoder_outputs" to tg)).use { floats(it, 0) } } }
                class New(val p: Path, val from: Path, val token: Int, val step: Int)
                val made = ArrayList<New>()
                now.forEachIndexed { i, h ->
                    val o = i * (blank + 6)
                    logs(out, o, blank + 1, score); logs(out, o + blank + 1, 5, dur)
                    val longer = (1..4).sortedByDescending { dur[it] }.take(2)
                    for (d in longer) put(t + d, Path(h.text, h.sound + score[blank] - BLANK + dur[d], h.sense, h.state))
                    // (plain silence, or the tail of a word already written: nothing else to try)
                    if (score[blank] > -0.0005f) return@forEachIndexed
                    val steps = (0..4).sortedByDescending { dur[it] }.take(2)
                    for (k in best(score, blank)) {
                        val piece = pieces[k] ?: continue
                        if (score[k] < -12f) continue
                        var text = h.text; var l = 0f
                        for (c in if (text.length == 1) piece.trimStart() else piece) {
                            if (c == ' ' && text.endsWith(' ')) continue
                            if (sense != null) l += sense.score(text, c)
                            text += c
                        }
                        for (d in steps) made += New(Path(text, h.sound + score[k] + dur[d], h.sense + l, null).also { it.total = it.sound + SENSE * it.sense + LETTER * it.text.length }, h, k, d)
                    }
                }
                made.sortByDescending { it.p.total }
                val stay = ArrayList<Path>()
                val known = HashMap<Pair<Path, Int>, State>()
                for (m in made.take(wideness * 2)) {
                    m.p.state = known.getOrPut(m.from to m.token) { next(m.token, m.from.state) }
                    if (m.step == 0) stay += m.p else put(t + m.step, m.p)
                }
                now = stay.take(wideness)
            }
        }
        return done.values.map { p ->
            val s = p.text.trimEnd()
            val total = p.sound + SENSE * (p.sense + (sense?.score(s, '$') ?: 0f)) + LETTER * p.text.length
            Reading(s.drop(1).trim(), total / maxOf(6, s.length), p.sense / maxOf(6, s.length)) to total
        }.sortedByDescending { it.second }.map { it.first }.distinctBy { it.text }.take(6)
    }

    private fun logs(x: FloatArray, from: Int, n: Int, out: FloatArray) {
        var top = Float.NEGATIVE_INFINITY
        for (i in 0 until n) if (x[from + i] > top) top = x[from + i]
        var s = 0.0
        for (i in 0 until n) { val d = x[from + i] - top; if (d > -20f) s += exp(d.toDouble()) }
        val l = ln(s).toFloat() + top
        for (i in 0 until n) out[i] = x[from + i] - l
    }

    private val idx = IntArray(EACH)
    /** The [EACH] likeliest pieces. */
    private fun best(s: FloatArray, n: Int): IntArray {
        idx.fill(-1)
        for (i in 0 until n) {
            val v = s[i]
            val last = idx[EACH - 1]
            if (last >= 0 && v <= s[last]) continue
            var k = EACH - 1
            while (k > 0 && (idx[k - 1] < 0 || s[idx[k - 1]] < v)) { idx[k] = idx[k - 1]; k-- }
            idx[k] = i
        }
        return idx.copyOf()
    }

    override fun close() { encoder.close(); decoder.close(); joiner.close(); wide.close(); one.close() }

    private companion object {
        const val WIDTH = 1024
        const val STEP = 1280
        const val EACH = 8
        // (found by ear on 240 sentences, near and with a film on: how much sense counts against
        // sound, what a letter more is worth, and what a step of silence costs)
        const val SENSE = 0.3f
        const val LETTER = 0.3f
        const val BLANK = 3f
    }
}
