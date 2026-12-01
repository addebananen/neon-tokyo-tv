package com.lumera.app.control

/** What a number key on the remote does, over any app. */
enum class Shortcut(val label: String) {
    Sound("Sound & Bluetooth"),
    Equalizer("Equalizer"),
    Sleep("Sleep Timer"),
    Profiles("Profiles"),
    Wifi("Wi-Fi"),
    Quiet("Do Not Disturb"),
    Picture("Picture diagnostics"),
    Gaming("Gaming HUD"),
    Screensaver("Screensaver"),
    Control("Control Center")
}

object Shortcuts {
    /** 1 to 9, then 0: the order they sit on the remote. */
    val KEYS: Map<Int, Shortcut> = mapOf(
        1 to Shortcut.Sound,
        2 to Shortcut.Equalizer,
        3 to Shortcut.Sleep,
        4 to Shortcut.Profiles,
        5 to Shortcut.Wifi,
        6 to Shortcut.Quiet,
        7 to Shortcut.Picture,
        8 to Shortcut.Gaming,
        9 to Shortcut.Screensaver,
        0 to Shortcut.Control
    )

    /** Apps where the number keys pick a channel, so they stay theirs. */
    val CHANNEL_APPS = setOf(
        "com.tcl.tv", "com.android.tv", "com.google.android.tv", "com.mediatek.wwtv.tvcenter",
        // IPTV players, where the numbers pick channels
        "ar.tvplayer.tv", "ar.tvplayer.tvplus", "com.nst.iptvsmarterstvbox", "com.perfect.player",
        "ru.iptvremote.android.iptv", "com.ottplay.ottplay", "se.hedekonsult.sparkle"
    )

    fun of(digit: Int): Shortcut? = KEYS[digit]

    /** The list page a shortcut opens, or null when it does something at once instead. */
    fun page(s: Shortcut): CcPage? = when (s) {
        Shortcut.Sound -> CcPage.Audio
        Shortcut.Equalizer -> CcPage.Eq
        Shortcut.Sleep -> CcPage.Sleep
        Shortcut.Profiles -> CcPage.Profiles
        Shortcut.Wifi -> CcPage.Wifi
        Shortcut.Control -> CcPage.Main
        else -> null
    }
}
