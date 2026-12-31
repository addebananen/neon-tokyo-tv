package com.lumera.app.os.share

import android.content.Context
import android.graphics.Bitmap
import android.view.Surface
import com.lumera.app.os.NeonOs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.lumera.app.os.prefsOf

/**
 * Neon Tokyo OS: screen sharing built into the box. A phone shares its screen the way it always
 * does (an iPhone's Screen Mirroring, its music and videos over AirPlay) and picks the box from the
 * list; no app on the phone or the box. The receiver (third_party/airplay) is in the OS build alone;
 * the Google TV app has none ([engine] is null there).
 */
object ScreenShare {
    private const val PREFS = "neon_screen_share"
    private const val KEY_ON = "on"

    /** What the box's receiver is doing; Off when there is none or it is turned off. */
    sealed interface State {
        data object Off : State
        /** On offer: phones list the box under [name]. */
        data class Ready(val name: String) : State
        /** A phone has picked the box; its picture or sound is on its way. */
        data class Connecting(val name: String) : State
        /** The phone's screen, [aspect] wide to high. */
        data class Mirroring(val aspect: Float) : State
        /** Music from the phone, with what it says is playing. */
        data class Music(
            val title: String,
            val artist: String,
            val album: String,
            val cover: Bitmap?,
            val positionMs: Long,
            val durationMs: Long,
            val playing: Boolean,
        ) : State
        /** A video the phone handed over (its link), played by the box itself. */
        data class Video(
            val aspect: Float,
            val title: String,
            val positionMs: Long,
            val durationMs: Long,
            val playing: Boolean,
            val buffering: Boolean,
        ) : State
    }

    /** One way of receiving (AirPlay in the OS build). */
    interface Engine {
        val state: StateFlow<State>
        fun start(context: Context, name: String)
        fun stop(context: Context)
        /** Where the phone's screen is drawn; null takes it away. */
        fun showMirror(surface: Surface?)
        /** Where a handed-over video is drawn; null takes it away. */
        fun showVideo(surface: Surface?)
        /** Lets the phone go; the box stays on offer. */
        fun letGo()
        fun playPause()
        fun seekBy(ms: Long)
        fun next()
        fun previous()
    }

    /** The receiver, in the OS build only. */
    val engine: Engine? get() = if (NeonOs.active) ShareEngines.airplay else null

    /** CI and screenshots: a state shown in place of the receiver's ("music", "mirror", "connecting"). */
    val demo = MutableStateFlow<State?>(null)

    /** When a key last never reached the phone; 0 never. */
    val missed = MutableStateFlow(0L)

    fun isOn(context: Context): Boolean =
        context.prefsOf(PREFS).getBoolean(KEY_ON, true)

    fun setOn(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
        if (on) ensure(context) else engine?.stop(context)
    }

    /**
     * The name phones list the box by: the name it was given in its settings, unless that is
     * only the model's, else "Neon Tokyo".
     */
    fun name(context: Context): String {
        val given = runCatching {
            android.provider.Settings.Global.getString(context.contentResolver, "device_name")
        }.getOrNull()?.trim().orEmpty()
        val model = android.os.Build.MODEL.orEmpty()
        return given.takeIf { it.isNotEmpty() && !it.equals(model, ignoreCase = true) && !it.startsWith("Ugoos", ignoreCase = true) }
            ?: "Neon Tokyo"
    }

    /** On offer whenever it is turned on (Home calls this as it comes up). */
    fun ensure(context: Context) {
        if (!NeonOs.active || !isOn(context)) return
        runCatching { engine?.start(context.applicationContext, name(context)) }
            .onFailure { android.util.Log.w("ScreenShare", "receiver did not start", it) }
    }
}
