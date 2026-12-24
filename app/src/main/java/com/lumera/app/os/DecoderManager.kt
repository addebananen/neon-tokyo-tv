package com.lumera.app.os

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import androidx.annotation.RequiresApi
import android.util.Log
import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import java.io.File

/**
 * Neon Tokyo OS: which decoder plays what.
 *
 * Every film and YouTube stream goes to the box's hardware decoders first (Rockchip's c2.rk / OMX.rk
 * for AVC, HEVC, VP9, AV1 and Dolby Vision); Android's software decoders are kept only as the last
 * fallback, so a 4K stream never lands on the CPU by accident.
 *
 * At start the OS app also writes what the box can do (decoders, profiles, 4K60, HDR types the TV
 * reports) to Android/data/com.neontokyo.os/files/decoders.txt and logs it under "NeonDecoders",
 * so the day-1 script can compare it with the test-file results.
 */
@OptIn(UnstableApi::class)
object DecoderManager {
    private const val TAG = "NeonDecoders"
    private const val REPORT_AFTER_MS = 12_000L

    private val VIDEO = listOf(
        MediaFormat.MIMETYPE_VIDEO_AVC,
        MediaFormat.MIMETYPE_VIDEO_HEVC,
        MediaFormat.MIMETYPE_VIDEO_VP9,
        MediaFormat.MIMETYPE_VIDEO_AV1,
        MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION,
    )

    /** Software decoder names (Android's own), last in line. */
    fun isSoftware(name: String): Boolean {
        val n = name.lowercase()
        return n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.startsWith("omx.ffmpeg.") ||
            n.startsWith("c2.ffmpeg.") || n.contains(".sw.") || n.endsWith(".sw")
    }

    /** ExoPlayer's list, hardware first; order within each group is kept. */
    val selector = MediaCodecSelector { mimeType, secure, tunneling ->
        MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling)
            .sortedBy { if (isSoftware(it.name) || it.softwareOnly) 1 else 0 }
    }

    private val reported = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Writes the report on a background thread; safe to call at every start. */
    fun report(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        // (once per process: the box's decoders don't change between two Home screens)
        if (!reported.compareAndSet(false, true)) return
        val app = context.applicationContext
        Thread({
            runCatching {
                // (a report for box day, not for Home: well after Home's first frames, which the
                // codec questions competed with at every start)
                Thread.sleep(REPORT_AFTER_MS)
                val text = buildReport(app)
                text.lines().forEach { Log.i(TAG, it) }
                val dir = app.getExternalFilesDir(null) ?: app.filesDir
                File(dir, "decoders.txt").writeText(text)
            }.onFailure { Log.w(TAG, "report failed", it) }
        }, "neon-decoders").apply { priority = Thread.MIN_PRIORITY }.start()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun buildReport(context: Context): String = buildString {
        appendLine("Neon Tokyo OS decoders")
        val infos = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.filter { !it.isEncoder }
        for (mime in VIDEO) {
            val list = infos.filter { info -> info.supportedTypes.any { it.equals(mime, true) } }
            appendLine("$mime: ${if (list.isEmpty()) "none" else ""}")
            for (info in list) {
                val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull()
                val hw = if (info.isHardwareAccelerated && !isSoftware(info.name)) "hw" else "sw"
                val video = caps?.videoCapabilities
                val uhd60 = video?.let { runCatching { it.areSizeAndRateSupported(3840, 2160, 60.0) }.getOrNull() }
                val profiles = caps?.profileLevels?.map { profileName(mime, it.profile) }?.distinct()?.joinToString(",")
                val secure = caps?.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_SecurePlayback) == true
                val tunnel = caps?.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_TunneledPlayback) == true
                appendLine("  ${info.name} $hw 4K60=${uhd60 ?: "?"} secure=$secure tunnel=$tunnel profiles=[$profiles]")
            }
        }
        val display = runCatching {
            (context.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager)
                .getDisplay(Display.DEFAULT_DISPLAY)
        }.getOrNull()
        if (display != null) {
            val hdr = display.hdrCapabilities?.supportedHdrTypes?.joinToString(",") { hdrName(it) }
            appendLine("display hdr: [${hdr ?: ""}]")
            appendLine("display modes: " + display.supportedModes.joinToString(" ") {
                "${it.modeId}:${it.physicalWidth}x${it.physicalHeight}@${"%.3f".format(it.refreshRate)}"
            })
            appendLine("display now: ${display.mode.physicalWidth}x${display.mode.physicalHeight}@${display.mode.refreshRate}")
        }
        appendLine("hdmi owner: ${if (HdmiModeOwner.neonSwitches(context)) "neon" else "ugoos afr"}")
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun hdrName(type: Int): String = when (type) {
        Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "dolby-vision"
        Display.HdrCapabilities.HDR_TYPE_HDR10 -> "hdr10"
        Display.HdrCapabilities.HDR_TYPE_HLG -> "hlg"
        Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "hdr10+"
        else -> "type$type"
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun profileName(mime: String, p: Int): String = when (mime) {
        MediaFormat.MIMETYPE_VIDEO_AVC -> when (p) {
            MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline -> "baseline"
            MediaCodecInfo.CodecProfileLevel.AVCProfileConstrainedBaseline -> "cbaseline"
            MediaCodecInfo.CodecProfileLevel.AVCProfileMain -> "main"
            MediaCodecInfo.CodecProfileLevel.AVCProfileHigh -> "high"
            MediaCodecInfo.CodecProfileLevel.AVCProfileConstrainedHigh -> "chigh"
            MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10 -> "high10"
            else -> "p$p"
        }
        MediaFormat.MIMETYPE_VIDEO_HEVC -> when (p) {
            MediaCodecInfo.CodecProfileLevel.HEVCProfileMain -> "main"
            MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 -> "main10"
            MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 -> "hdr10"
            MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus -> "hdr10+"
            MediaCodecInfo.CodecProfileLevel.HEVCProfileMainStill -> "still"
            else -> "p$p"
        }
        MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION -> when (p) {
            MediaCodecInfo.CodecProfileLevel.DolbyVisionProfileDvheDtr -> "dv4"
            MediaCodecInfo.CodecProfileLevel.DolbyVisionProfileDvheStn -> "dv5"
            MediaCodecInfo.CodecProfileLevel.DolbyVisionProfileDvheDth -> "dv6"
            MediaCodecInfo.CodecProfileLevel.DolbyVisionProfileDvheDtb -> "dv7"
            MediaCodecInfo.CodecProfileLevel.DolbyVisionProfileDvheSt -> "dv8"
            MediaCodecInfo.CodecProfileLevel.DolbyVisionProfileDvavSe -> "dv9"
            else -> "p$p"
        }
        MediaFormat.MIMETYPE_VIDEO_VP9 -> when (p) {
            MediaCodecInfo.CodecProfileLevel.VP9Profile0 -> "p0"
            MediaCodecInfo.CodecProfileLevel.VP9Profile2 -> "p2"
            MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR -> "p2hdr"
            MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR10Plus -> "p2hdr10+"
            else -> "p$p"
        }
        MediaFormat.MIMETYPE_VIDEO_AV1 -> when (p) {
            MediaCodecInfo.CodecProfileLevel.AV1ProfileMain8 -> "main8"
            MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10 -> "main10"
            MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10 -> "hdr10"
            MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus -> "hdr10+"
            else -> "p$p"
        }
        else -> "p$p"
    }
}
