package com.lumera.app.ui.player.os

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Neon Tokyo OS: a subtitle file that came while the film plays (from a phone), read whole and shown
 * beside it by the film's own clock. The player can only be given a file by opening the film again,
 * which stood still for a second or more (speed critic, rounds 29 to 31). Text with times only (SRT,
 * VTT, TTML); others go the player's own way. Main thread, but for the reading.
 */
@OptIn(UnstableApi::class)
internal class SideSubtitles(
    private val scope: CoroutineScope,
    /** Where the film is, the words' own delay taken off, in ms; null while it has no place. */
    private val at: () -> Long?,
    private val show: (List<Cue>) -> Unit
) {
    class Line(val fromUs: Long, val toUs: Long, val cues: List<Cue>)

    private val files = HashMap<String, List<Line>>()
    private var clock: Job? = null
    private var shown: List<Line> = emptyList()

    /** The file whose words are on now. */
    var on: String? = null
        private set

    fun has(id: String): Boolean = files.containsKey(id)

    /** Reads [path] as [mime] and keeps it as [id]; how many lines it holds, 0 when it can't be read so. */
    suspend fun read(id: String, path: String, mime: String): Int {
        val lines = withContext(Dispatchers.IO) { runCatching { linesOf(File(path), mime) }.getOrDefault(emptyList()) }
        if (lines.isNotEmpty()) files[id] = lines
        return lines.size
    }

    fun turnOn(id: String) {
        val lines = files[id] ?: return
        turnOff()
        on = id
        clock = scope.launch(Dispatchers.Main) {
            while (isActive) {
                at()?.let { ms ->
                    val now = linesAt(lines, ms * 1000L)
                    if (now != shown) { shown = now; show(now.flatMap { it.cues }) }
                }
                delay(EVERY_MS)
            }
        }
    }

    /** The player cleared the words (a seek, its own text track put off): they are written again. */
    fun again() { shown = emptyList() }

    fun turnOff() {
        clock?.cancel()
        clock = null
        if (on != null && shown.isNotEmpty()) show(emptyList())
        shown = emptyList()
        on = null
    }

    /** Another film or another source: none of this is its. */
    fun forget() { turnOff(); files.clear() }

    companion object {
        private const val EVERY_MS = 50L
        private const val MOST_BYTES = 5_000_000L

        internal fun linesAt(lines: List<Line>, us: Long): List<Line> = lines.filter { us >= it.fromUs && us < it.toUs }

        private fun linesOf(file: File, mime: String): List<Line> {
            if (file.length() !in 1..MOST_BYTES) return emptyList()
            val format = Format.Builder().setSampleMimeType(mime).build()
            val bytes = readable(file.readBytes())
            val out = ArrayList<Line>()
            DefaultSubtitleParserFactory().create(format).parse(bytes, SubtitleParser.OutputOptions.allCues()) { c ->
                if (c.startTimeUs != C.TIME_UNSET) out += Line(c.startTimeUs, c.endTimeUs, c.cues)
            }
            return ended(out.sortedBy { it.fromUs })
        }

        /** One with no end of its own stands until the next begins. */
        internal fun ended(lines: List<Line>): List<Line> = lines.mapIndexed { i, l ->
            if (l.toUs == C.TIME_UNSET || l.toUs <= l.fromUs) Line(l.fromUs, lines.getOrNull(i + 1)?.fromUs ?: Long.MAX_VALUE, l.cues) else l
        }.filter { it.cues.isNotEmpty() }

        /** Written in Windows' old letters (many Swedish files are), it is made into what the reader takes. */
        internal fun readable(bytes: ByteArray): ByteArray {
            if (bytes.size >= 2 && (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() || bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())) return bytes
            val whole = runCatching {
                Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes))
            }.isSuccess
            return if (whole) bytes else String(bytes, Charset.forName("windows-1252")).toByteArray(Charsets.UTF_8)
        }
    }
}
