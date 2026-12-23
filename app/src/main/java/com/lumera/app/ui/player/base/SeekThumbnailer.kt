package com.lumera.app.ui.player.base

import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The little pictures over the progress bar while seeking. Addons don't hand out preview
 * images, so they are taken from the film itself: a second, quiet reader opens the same file,
 * jumps to the keyframe nearest the spot and decodes that one frame with Android's software
 * decoder (never the TV's hardware decoder, which the film itself is using), shrunk to a
 * thumbnail. One frame at a time on a low-priority thread; pictures are kept per 10 seconds,
 * so going back and forth over the same stretch is instant.
 *
 * The reader closes after a minute without seeking and gives up for good on a file it can't
 * read, so a bad source never costs more than one try.
 */
class SeekThumbnailer(
    private val url: String,
    private val headers: Map<String, String>,
    /** HDR films come out flat from the decoder; this lifts them to look right on the bubble. */
    private val hdr: Boolean
) {
    private val executor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "seek-thumbnails").apply { priority = Thread.MIN_PRIORITY; isDaemon = true }
    }
    private val frames = LruCache<Long, Bitmap>(48)

    private val _version = MutableStateFlow(0)
    /** Goes up each time a new picture is ready. */
    val version: StateFlow<Int> = _version.asStateFlow()

    @Volatile private var wantedBucket = -1L
    private var saidFirst = false
    private var saidMiss = false
    @Volatile private var running = false
    @Volatile private var closed = false
    @Volatile var broken = false
        private set

    private var extractor: MediaExtractor? = null
    private var codec: MediaCodec? = null
    private var idleClose: ScheduledFuture<*>? = null

    /** Asks for the picture at [positionMs]; [frameFor] has it once [version] moves. */
    fun request(positionMs: Long) {
        if (closed || broken) return
        val bucket = positionMs.coerceAtLeast(0L) / BUCKET_MS
        if (frames.get(bucket) != null) return
        wantedBucket = bucket
        if (running) return
        running = true
        executor.execute { work() }
    }

    /** The picture for [positionMs], or the nearest one a few buckets either side; null while none is near. */
    fun frameFor(positionMs: Long): Bitmap? {
        val bucket = positionMs.coerceAtLeast(0L) / BUCKET_MS
        real(bucket)?.let { return it }
        for (d in 1..NEAR_BUCKETS) {
            real(bucket + d)?.let { return it }
            if (bucket - d >= 0) real(bucket - d)?.let { return it }
        }
        return null
    }

    private fun real(bucket: Long): Bitmap? = frames.get(bucket)?.takeUnless { isPlaceholder(it) }

    /** The picture of [positionMs]'s own 10 s, never a neighbour's (a film's scenes strip); null while none. */
    fun frameAt(positionMs: Long): Bitmap? = real(positionMs.coerceAtLeast(0L) / BUCKET_MS)

    /** Whether [positionMs]'s 10 s has been tried, with a picture or without one. */
    fun tried(positionMs: Long): Boolean = closed || broken || frames.get(positionMs.coerceAtLeast(0L) / BUCKET_MS) != null

    fun close() {
        closed = true
        runCatching {
            executor.execute { closeReader() }
            executor.shutdown()
        }
    }

    private fun work() {
        try {
            idleClose?.cancel(false)
            while (!closed && !broken) {
                val bucket = wantedBucket
                if (bucket < 0 || frames.get(bucket) != null) break
                val started = SystemClock.elapsedRealtime()
                val bitmap = grab(bucket * BUCKET_MS * 1000L + BUCKET_MS * 500L)
                if (bitmap != null) {
                    frames.put(bucket, bitmap)
                    _version.update { it + 1 }
                    if (DEBUG) Log.d(TAG, "Frame ${bucket * 10}s in ${SystemClock.elapsedRealtime() - started} ms")
                    // (once a source: the CI's player pass reads it)
                    if (!saidFirst) {
                        saidFirst = true
                        Log.i(TAG, "first picture ${bucket * 10}s in ${SystemClock.elapsedRealtime() - started} ms")
                    }
                } else if (extractor == null) {
                    break
                } else {
                    // This spot would not decode: don't ask for it again
                    frames.put(bucket, EMPTY)
                    if (!saidMiss) {
                        saidMiss = true
                        Log.i(TAG, "no picture at ${bucket * 10}s after ${SystemClock.elapsedRealtime() - started} ms")
                    }
                }
                if (wantedBucket == bucket) break
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Seek pictures off for this source", t)
            broken = true
            closeReader()
        } finally {
            running = false
            if (!closed) {
                runCatching {
                    idleClose = executor.schedule({ closeReader() }, IDLE_CLOSE_S, TimeUnit.SECONDS)
                    // A request that came in while this one finished
                    val bucket = wantedBucket
                    if (!broken && bucket >= 0 && frames.get(bucket) == null && !running) {
                        running = true
                        executor.execute { work() }
                    }
                }
            }
        }
    }

    private fun open(): Boolean {
        if (extractor != null) return true
        val ex = MediaExtractor()
        try {
            ex.setDataSource(url, headers)
        } catch (t: Throwable) {
            ex.release()
            throw t
        }
        val track = (0 until ex.trackCount).firstOrNull {
            ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
        }
        if (track == null) {
            ex.release()
            broken = true
            Log.i(TAG, "off: no picture track in this source")
            return false
        }
        ex.selectTrack(track)
        val format = ex.getTrackFormat(track)
        var mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
        var decoder = softwareDecoder(mime)
        if (decoder == null && mime == MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION) {
            // Dolby Vision profile 8 carries an HEVC picture underneath
            mime = MediaFormat.MIMETYPE_VIDEO_HEVC
            format.setString(MediaFormat.KEY_MIME, mime)
            format.removeKeySafe(MediaFormat.KEY_PROFILE)
            format.removeKeySafe(MediaFormat.KEY_LEVEL)
            decoder = softwareDecoder(mime)
        }
        if (decoder == null) {
            ex.release()
            broken = true
            Log.i(TAG, "off: no software decoder for $mime")
            return false
        }
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        val c = MediaCodec.createByCodecName(decoder)
        try {
            c.configure(format, null, null, 0)
            c.start()
        } catch (t: Throwable) {
            runCatching { c.release() }
            ex.release()
            throw t
        }
        extractor = ex
        codec = c
        return true
    }

    private fun grab(timeUs: Long): Bitmap? {
        if (!open()) return null
        val ex = extractor ?: return null
        val c = codec ?: return null
        c.flush()
        ex.seekTo(timeUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val info = MediaCodec.BufferInfo()
        val deadline = SystemClock.elapsedRealtime() + GRAB_TIMEOUT_MS
        var inputDone = false
        var fed = 0
        while (SystemClock.elapsedRealtime() < deadline && !closed) {
            if (!inputDone) {
                val inIndex = c.dequeueInputBuffer(8_000)
                if (inIndex >= 0) {
                    val buffer = c.getInputBuffer(inIndex)
                    val size = if (buffer != null && fed < MAX_SAMPLES) ex.readSampleData(buffer, 0) else -1
                    if (size < 0) {
                        c.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        c.queueInputBuffer(inIndex, 0, size, ex.sampleTime.coerceAtLeast(0L), 0)
                        ex.advance()
                        fed++
                    }
                }
            }
            val outIndex = c.dequeueOutputBuffer(info, 8_000)
            if (outIndex >= 0) {
                val ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                val bitmap = if (info.size > 0) {
                    val image = runCatching { c.getOutputImage(outIndex) }.getOrNull()
                    try {
                        image?.let { toBitmap(it) }
                    } finally {
                        image?.close()
                    }
                } else null
                c.releaseOutputBuffer(outIndex, false)
                if (bitmap != null) return bitmap
                if (ended) return null
            }
        }
        return null
    }

    /** The decoded frame, shrunk to the bubble's size; reads only the pixels it needs. */
    private fun toBitmap(image: Image): Bitmap? {
        val planes = image.planes
        if (planes.size < 3) return null
        val crop = image.cropRect
        val srcW = crop.width().takeIf { it > 0 } ?: image.width
        val srcH = crop.height().takeIf { it > 0 } ?: image.height
        if (srcW <= 0 || srcH <= 0) return null
        val outW = OUT_WIDTH
        val outH = (outW * srcH / srcW.toFloat()).roundToInt().coerceIn(120, 300)
        val y = planes[0]
        val u = planes[1]
        val v = planes[2]
        val yBuf = y.buffer
        val uBuf = u.buffer
        val vBuf = v.buffer
        // Ten-bit frames keep each sample in two bytes, the top eight in the second
        val wide = image.format != ImageFormat.YUV_420_888 && y.pixelStride >= 2
        val hi = if (wide) 1 else 0
        val pixels = IntArray(outW * outH)
        val lift = if (hdr) HDR_LIFT else null
        for (oy in 0 until outH) {
            val sy = crop.top + oy * srcH / outH
            val yRow = sy * y.rowStride
            val cRow = sy / 2
            for (ox in 0 until outW) {
                val sx = crop.left + ox * srcW / outW
                val luma = (yBuf.get(yRow + sx * y.pixelStride + hi).toInt() and 0xFF) - 16
                val cb = (uBuf.get(cRow * u.rowStride + (sx / 2) * u.pixelStride + hi).toInt() and 0xFF) - 128
                val cr = (vBuf.get(cRow * v.rowStride + (sx / 2) * v.pixelStride + hi).toInt() and 0xFF) - 128
                // BT.709, as films are mastered
                val l = 1.164f * luma
                var r = l + 1.793f * cr
                var g = l - 0.213f * cb - 0.533f * cr
                var b = l + 2.112f * cb
                if (lift != null) {
                    r = lift[r.toInt().coerceIn(0, 255)].toFloat()
                    g = lift[g.toInt().coerceIn(0, 255)].toFloat()
                    b = lift[b.toInt().coerceIn(0, 255)].toFloat()
                    val grey = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    r = grey + (r - grey) * 1.25f
                    g = grey + (g - grey) * 1.25f
                    b = grey + (b - grey) * 1.25f
                }
                pixels[oy * outW + ox] = (0xFF shl 24) or
                    (r.toInt().coerceIn(0, 255) shl 16) or
                    (g.toInt().coerceIn(0, 255) shl 8) or
                    b.toInt().coerceIn(0, 255)
            }
        }
        // 16-bit colour: half the memory, and a thumbnail this small can't tell the difference
        return Bitmap.createBitmap(pixels, outW, outH, Bitmap.Config.RGB_565)
    }

    private fun closeReader() {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { extractor?.release() }
        codec = null
        extractor = null
    }

    private fun MediaFormat.removeKeySafe(key: String) {
        if (Build.VERSION.SDK_INT >= 29 && containsKey(key)) removeKey(key)
    }

    companion object {
        private const val TAG = "SeekThumbnailer"
        private const val DEBUG = false
        const val BUCKET_MS = 10_000L
        private const val NEAR_BUCKETS = 3
        private const val OUT_WIDTH = 384
        private const val GRAB_TIMEOUT_MS = 7_000L
        private const val MAX_SAMPLES = 120
        private const val IDLE_CLOSE_S = 60L

        /** Stands in for a spot that would not decode, so it isn't asked for again. */
        private val EMPTY: Bitmap by lazy { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) }

        fun isPlaceholder(bitmap: Bitmap?): Boolean = bitmap == null || bitmap.width <= 1

        private val HDR_LIFT: IntArray by lazy {
            IntArray(256) { (255.0 * (it / 255.0).pow(0.62)).roundToInt().coerceIn(0, 255) }
        }

        private val decoders = HashMap<String, String?>()

        /** Android's own software decoder for [mime], or null when the TV has none. */
        @Synchronized
        fun softwareDecoder(mime: String): String? = decoders.getOrPut(mime) {
            runCatching {
                val all = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                    .filter { info -> !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) } }
                val androids = { info: MediaCodecInfo -> info.name.startsWith("OMX.google.") || info.name.startsWith("c2.android.") }
                // Android's own first; then the same codecs where the maker lists them as its own
                // (an Android TV image declares OMX.google.* in its vendor list, so isVendor is
                // true for them there: Scenes found no decoder at all on it, CI run 543); then any
                // software-only one
                val pick = if (Build.VERSION.SDK_INT >= 29) {
                    all.firstOrNull { it.isSoftwareOnly && !it.isVendor }
                        ?: all.firstOrNull { androids(it) }
                        ?: all.firstOrNull { it.isSoftwareOnly }
                } else all.firstOrNull { androids(it) }
                pick?.name.also { Log.i(TAG, "decoder for $mime: ${it ?: "none"} (of ${all.joinToString { c -> c.name }})") }
            }.getOrNull()
        }
    }
}
