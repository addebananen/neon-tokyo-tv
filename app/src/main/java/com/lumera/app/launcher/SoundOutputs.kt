package com.lumera.app.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Where the TV itself sends its sound when no Bluetooth device has it. */
enum class WiredOutput { Speakers, Hdmi }

/**
 * The TV's own ways out for its sound: its speakers, and a sound system on HDMI (a soundbar, a
 * receiver, an amplifier on ARC or eARC). [hdmiName] is the name the sound system gives over HDMI,
 * when it is on and says one; [inUse] is where the sound goes now, when no Bluetooth device has it.
 */
data class WiredSound(val hdmiName: String?, val hdmiOn: Boolean, val earc: Boolean, val inUse: WiredOutput)

/**
 * Reads the TV's sound outputs and switches between them. Android lets no app choose the TV's own
 * output, so a switch opens the TV's sound settings and the settings hand ([SettingsHand]) presses
 * the choice there, as it presses Connect on the Bluetooth page.
 */
object SoundOutputs {
    private const val TAG = "SoundOutputs"

    /** The names the hand looks for, sent as the job's name. */
    internal const val SPEAKERS = "speakers"
    internal const val HDMI = "hdmi"

    private val HDMI_TYPES: Set<Int> = buildSet {
        add(AudioDeviceInfo.TYPE_HDMI_ARC)
        if (Build.VERSION.SDK_INT >= 31) add(AudioDeviceInfo.TYPE_HDMI_EARC)
    }

    /** What the TV has now. Reads the output in use with a moment of silence, so never on the main thread. */
    suspend fun read(context: Context): WiredSound = withContext(Dispatchers.IO) {
        val audio = context.getSystemService(AudioManager::class.java)
        val outs = runCatching { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
        val hdmi = outs.firstOrNull { it.type in HDMI_TYPES }
        val name = hdmi?.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() && !GENERIC.containsMatchIn(it) }
        val routed = routedType(context)
        val inUse = when {
            routed == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> WiredOutput.Speakers
            routed != null && routed in HDMI_TYPES -> WiredOutput.Hdmi
            // Unknown (or a Bluetooth device has it): a sound system that is on usually has the sound
            hdmi != null -> WiredOutput.Hdmi
            else -> WiredOutput.Speakers
        }
        WiredSound(name, hdmi != null, Build.VERSION.SDK_INT >= 31 && hdmi?.type == AudioDeviceInfo.TYPE_HDMI_EARC, inUse)
    }

    /** What a sound system that says no name of its own shows as ("HDMI", "TV", the TV's own model). */
    private val GENERIC = Regex("""^(hdmi|arc|earc|tv|audio|speaker|android)\b""", RegexOption.IGNORE_CASE)

    /**
     * Where Android routes media sound right now: a short silent track is opened and asked, the one
     * way an app may see it. Null when the TV doesn't say.
     */
    private suspend fun routedType(context: Context): Int? {
        val rate = 48_000
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096))
                .build()
        }.getOrNull() ?: return null
        return try {
            track.setVolume(0f)
            track.play()
            val silence = ShortArray(rate / 10 * 2)
            track.write(silence, 0, silence.size, AudioTrack.WRITE_NON_BLOCKING)
            var type: Int? = null
            for (i in 0 until 6) {
                delay(50)
                type = track.routedDevice?.type
                if (type != null) break
            }
            type
        } catch (e: Exception) {
            Log.w(TAG, "Could not see where the sound goes", e)
            null
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }

    /**
     * Sends the TV's sound to [to]: the TV's sound page opens and the hand presses the choice there.
     * [back] returns to the app beneath when done, rather than going Home. False when the page
     * didn't open; without a hand it stays open for the remote, with a word of what to pick.
     */
    fun switch(context: Context, to: WiredOutput, back: Boolean = false): Boolean {
        val name = if (to == WiredOutput.Speakers) SPEAKERS else HDMI
        val helped = BluetoothHelper.request(context, name, BluetoothHelper.Task.Output, back)
        val opened = runCatching { context.startActivity(settingsIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!opened) {
            BluetoothHelper.cancel()
            return false
        }
        if (!helped) {
            val pick = if (to == WiredOutput.Speakers) "TV speakers" else "the HDMI sound system (ARC)"
            Toast.makeText(context, "Pick $pick under Audio output", Toast.LENGTH_LONG).show()
        }
        return true
    }

    /** The TV's sound page, or its settings at the top when it doesn't answer the standard link. */
    fun settingsIntent(context: Context): Intent {
        val sound = Intent(Settings.ACTION_SOUND_SETTINGS)
        val answers = context.packageManager.resolveActivity(sound, 0)?.activityInfo
        return if (answers != null && answers.exported && answers.permission == null) sound else Intent(Settings.ACTION_SETTINGS)
    }

    /** A TV, where the HDMI sound system is worth offering even while it is off. */
    fun isTv(context: Context): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}
