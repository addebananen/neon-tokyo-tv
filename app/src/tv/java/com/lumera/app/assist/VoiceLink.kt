package com.lumera.app.assist

import android.content.Context

/** The Google TV app neither hears nor speaks: the voice is Neon Tokyo OS's own (src/os/java). */
internal object VoiceLink {
    const val CAN = false
    fun here(@Suppress("UNUSED_PARAMETER") context: Context): Boolean = false
    fun fetch(@Suppress("UNUSED_PARAMETER") context: Context, @Suppress("UNUSED_PARAMETER") at: (Float) -> Unit): Boolean = false
    fun fits(@Suppress("UNUSED_PARAMETER") context: Context): Boolean = false
    fun forget(@Suppress("UNUSED_PARAMETER") context: Context) = Unit
    fun phrases(@Suppress("UNUSED_PARAMETER") context: Context): List<String> = emptyList()
    fun open(@Suppress("UNUSED_PARAMETER") context: Context, @Suppress("UNUSED_PARAMETER") hears: VoiceHears): VoiceEngine? = null
}
