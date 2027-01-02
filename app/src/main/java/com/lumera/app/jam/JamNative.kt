package com.lumera.app.jam

import android.util.Log

/**
 * The bass and guitar engine (native/neon-jam, Rust): AAudio full duplex from the sound card's
 * input to its output through the amp and pedals, a safety chain no sound gets past, the tuner
 * and the note starts the practice app scores. Only in Neon Tokyo OS's APK: [available] says
 * whether the library is there.
 */
internal object JamNative {
    /** Whether the engine's library loaded (never in the Google TV app, which has none). */
    val available: Boolean by lazy {
        runCatching { System.loadLibrary("neon_jam") }.onFailure { Log.w("NeonJam", "no engine: ${it.message}") }.isSuccess
    }

    @JvmStatic external fun nativeCreate(): Long
    @JvmStatic external fun nativeDestroy(h: Long)
    /** 0 when playing; negative otherwise, with the reason in [nativeLastError]. */
    @JvmStatic external fun nativeStart(h: Long, inDevice: Int, outDevice: Int, sampleRate: Int, exclusive: Boolean): Int
    @JvmStatic external fun nativeStartSim(h: Long, sampleRate: Int)
    @JvmStatic external fun nativeStop(h: Long)
    @JvmStatic external fun nativeSongFeedShort(h: Long, data: ShortArray, n: Int, channels: Int, sampleRate: Int)
    @JvmStatic external fun nativeSongFeedFloat(h: Long, data: FloatArray, n: Int, channels: Int, sampleRate: Int)
    @JvmStatic external fun nativeSongLook(h: Long, out: FloatArray)
    /** [keepKey]: only the chords' switch went off (the same song most likely goes on). */
    @JvmStatic external fun nativeSongReset(h: Long, keepKey: Boolean)
    @JvmStatic external fun nativeSongDemo(h: Long, on: Boolean)
    @JvmStatic external fun nativePluckPitch(h: Long, onset: Long, minHz: Float, maxHz: Float, out: FloatArray)
    /** Keeps [len] frames of the bass as it sounds from engine frame [from] on; false when there is no room for them. */
    @JvmStatic external fun nativeTapeRecord(h: Long, from: Long, len: Int): Boolean
    @JvmStatic external fun nativeTapeRead(h: Long, out: ShortArray): Int
    @JvmStatic external fun nativeTapeLoad(h: Long, data: ShortArray, n: Int): Int
    /** Plays what is loaded, its first sample on engine frame [from], under the same ceiling as everything. */
    @JvmStatic external fun nativeTapePlay(h: Long, from: Long, gain: Float)
    @JvmStatic external fun nativeTapeStop(h: Long)
    @JvmStatic external fun nativeLastError(h: Long): String?
    @JvmStatic external fun nativeSetParam(h: Long, i: Int, v: Float)
    @JvmStatic external fun nativeSetAll(h: Long, vals: FloatArray)
    @JvmStatic external fun nativeGetAll(h: Long, out: FloatArray)
    @JvmStatic external fun nativeParamCount(): Int
    @JvmStatic external fun nativeParamSpec(i: Int, out: FloatArray)
    @JvmStatic external fun nativePresetCount(guitar: Boolean): Int
    /** "key\tname\twhat" */
    @JvmStatic external fun nativePresetInfo(guitar: Boolean, i: Int): String?
    @JvmStatic external fun nativeApplyPreset(h: Long, guitar: Boolean, i: Int)
    @JvmStatic external fun nativeMeters(h: Long, out: FloatArray)
    @JvmStatic external fun nativeCounters(h: Long, out: LongArray)
    @JvmStatic external fun nativeState(h: Long): Int
    @JvmStatic external fun nativeFrame(h: Long): Long
    @JvmStatic external fun nativeSampleRate(h: Long): Float
    /** [hz, midi, clarity, rms] */
    @JvmStatic external fun nativeTuner(h: Long, minHz: Float, maxHz: Float, out: FloatArray)
    /** Note starts after cursor[0] (which moves on): their frames and loudness in dB; returns how many. */
    @JvmStatic external fun nativeOnsets(h: Long, cursor: LongArray, frames: LongArray, dbs: FloatArray): Int
    /** [on, anchor frame, its beat, frames per beat, beats per bar] */
    @JvmStatic external fun nativeGrid(h: Long, out: DoubleArray)
    @JvmStatic external fun nativeRestartClick(h: Long)
    /** The drummer: [mood, notes heard, frames per beat, the first beat's frame, kicks (bits), the bar he came in on]. */
    @JvmStatic external fun nativeDrummer(h: Long, out: DoubleArray)
    @JvmStatic external fun nativeTestNote(h: Long, midi: Float, atFrame: Long): Boolean
    @JvmStatic external fun nativeTestClear(h: Long)
    @JvmStatic external fun nativeRoundTrip(h: Long): Int
    /** [input ms, output ms, buffer frames, burst frames], -1 where unknown. */
    @JvmStatic external fun nativeMeasure(h: Long, out: FloatArray)
    /** [rate, in ch, out ch, burst, buffer, in excl, out excl, in float, out float, in id, out id, low latency] */
    @JvmStatic external fun nativeDeviceInfo(h: Long, out: IntArray)
    @JvmStatic external fun nativeCurve(h: Long, freqs: FloatArray, out: FloatArray)
}

/** The engine's settings, by the numbers in native/neon-jam/src/params.rs. */
internal object JamP {
    const val INSTRUMENT = 0
    const val IN_GAIN_DB = 1
    const val IN_CHANNEL = 2
    const val LEVEL_DB = 3
    const val MONITOR = 4
    const val CEILING_DB = 5
    const val SPEAKERS = 6
    const val MUTE = 7
    const val TEST_SOURCE = 8
    const val METRO_ON = 9
    const val METRO_BPM = 10
    const val METRO_LEVEL_DB = 11
    const val METRO_BEATS = 12
    const val PRESET_VOL_DB = 13
    const val DRUMMER_ON = 14
    const val DRUMMER_LEVEL_DB = 15
    const val DRUMMER_TURNS = 16
    const val DRUMMER_AFTER_MS = 17
    const val GATE_ON = 20
    const val GATE_THR_DB = 21
    const val COMP_ON = 22
    const val COMP_AMT = 23
    const val OCT_ON = 24
    const val OCT_SUB = 25
    const val OCT_DRY = 26
    const val DRIVE_ON = 27
    const val DRIVE_TYPE = 28
    const val DRIVE_AMT = 29
    const val DRIVE_TONE = 30
    const val DRIVE_LEVEL_DB = 31
    const val AMP_ON = 32
    const val AMP_MODEL = 33
    const val AMP_GAIN = 34
    const val AMP_BASS = 35
    const val AMP_MID = 36
    const val AMP_TREBLE = 37
    const val AMP_PRESENCE = 38
    const val CAB_ON = 39
    const val CAB_TONE = 40
    const val CHORUS_ON = 41
    const val CHORUS_RATE = 42
    const val CHORUS_DEPTH = 43
    const val CHORUS_MIX = 44
    const val DELAY_ON = 45
    const val DELAY_MS = 46
    const val DELAY_FB = 47
    const val DELAY_MIX = 48
    const val REVERB_ON = 49
    const val REVERB_TYPE = 50
    const val REVERB_SIZE = 51
    const val REVERB_MIX = 52
    const val COUNT = 53

    // meters (engine.rs M_*)
    const val M_IN_PEAK = 0
    const val M_OUT_PEAK = 1
    const val M_IN_RMS_DB = 2
    const val M_OUT_RMS_DB = 3
    const val M_LIMIT_DB = 4
    const val M_COMP_DB = 5
    const val M_GATE = 6
    const val M_DUCK_DB = 7
    const val M_CPU = 8
    const val M_COUNT = 9

    // counters (engine.rs C_*)
    const val C_HOWL = 0
    const val C_BAD = 1
    const val C_CLAMPED = 2
    const val C_IN_CLIP = 3
    const val C_XRUNS = 4
    const val C_BLOCKS = 5
    const val C_ONSETS = 6
    const val C_DRIFT = 7
    const val C_COUNT = 8

    // state flags (engine.rs S_*)
    const val S_RUNNING = 1
    const val S_SIMULATED = 2
    const val S_DISCONNECTED = 4
    const val S_EXCLUSIVE = 8
    const val S_ERROR = 16
}
