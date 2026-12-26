package com.lumera.app.jam

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/** Where the instrument comes in and where the sound goes, as the panel names them. */
internal data class JamRoute(
    /** The cable's way in: a USB sound card, or a USB headset adapter with an iRig on it. */
    val input: AudioDeviceInfo?,
    /** Where it plays: the sound card's own output when it has one, otherwise [outKind]'s. */
    val output: AudioDeviceInfo?,
    val inName: String,
    val outName: String,
    val outKind: OutKind,
)

/** The kinds of output, each with what it means for playing along. */
internal enum class OutKind(val label: String) {
    Card("Sound card"),
    Tv("TV"),
    Analog("Analog out"),
    Optical("Optical"),
    Bluetooth("Bluetooth"),
    Other("Other speakers");

    /** Bluetooth's delay (150 ms and more) makes playing along impossible: the panel says so. */
    val tooSlow: Boolean get() = this == Bluetooth
}

internal object JamDevices {
    private val CARD_IN = setOf(AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY)
    private val WIRED_IN = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_LINE_ANALOG)

    private fun audio(context: Context) = context.getSystemService(AudioManager::class.java)

    private fun nameOf(d: AudioDeviceInfo): String {
        val n = d.productName?.toString()?.trim().orEmpty()
        // (Android names a plain USB card after its chip, or not at all)
        return when {
            n.isEmpty() || n.equals("USB-Audio", true) || n.equals("USB Audio Device", true) -> when (d.type) {
                AudioDeviceInfo.TYPE_USB_HEADSET -> "USB adapter"
                else -> "USB sound card"
            }
            else -> n
        }
    }

    /** The cable's way in, if one is plugged: a USB card or adapter first, a wired jack after. */
    fun input(context: Context): AudioDeviceInfo? {
        val ins = runCatching { audio(context).getDevices(AudioManager.GET_DEVICES_INPUTS).toList() }.getOrDefault(emptyList())
        return ins.firstOrNull { it.type in CARD_IN } ?: ins.firstOrNull { it.type in WIRED_IN }
    }

    /** The output that belongs to the same USB card as [input] (its headphone or line out). */
    private fun cardOutput(context: Context, input: AudioDeviceInfo?): AudioDeviceInfo? {
        if (input == null || input.type !in CARD_IN) return null
        val outs = runCatching { audio(context).getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
        val usb = outs.filter { it.type in CARD_IN }
        // (the same card shows the same name both ways; with one USB card there is no doubt)
        return usb.firstOrNull { it.productName == input.productName } ?: usb.singleOrNull()
    }

    private fun kindOf(d: AudioDeviceInfo?): OutKind = when (d?.type) {
        null -> OutKind.Tv
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> OutKind.Card
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, 29 /* HDMI eARC */ -> OutKind.Tv
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> OutKind.Analog
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> OutKind.Optical
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, 26 /* BLE headset */, 27 /* BLE speaker */ -> OutKind.Bluetooth
        else -> OutKind.Other
    }

    /**
     * The route for [want]: the sound card's own output by default (speakers on the card: the
     * least delay), or the TV, analog, optical or Bluetooth output picked in the panel.
     */
    fun route(context: Context, want: OutKind?): JamRoute {
        val input = input(context)
        val card = cardOutput(context, input)
        val outs = runCatching { audio(context).getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
        val output = when (want) {
            null, OutKind.Card -> card ?: outs.firstOrNull { kindOf(it) == OutKind.Tv }
            else -> outs.firstOrNull { kindOf(it) == want } ?: card
        }
        val kind = kindOf(output)
        val outName = when (kind) {
            OutKind.Card -> output?.let { nameOf(it) } ?: "Sound card"
            OutKind.Bluetooth -> output?.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth"
            else -> kind.label
        }
        return JamRoute(input, output, input?.let { nameOf(it) } ?: "", outName, kind)
    }

    /** The outputs there are to pick from now, in the panel's order. */
    fun outputs(context: Context): List<OutKind> {
        val outs = runCatching { audio(context).getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
        val kinds = outs.map { kindOf(it) }.toSet()
        return OutKind.values().filter { it in kinds || it == OutKind.Tv }
    }

    /** Calls [changed] on the main thread whenever a sound device comes or goes. */
    fun watch(context: Context, changed: (added: Boolean) -> Unit): AudioDeviceCallback {
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                if (added.any { it.isSource && (it.type in CARD_IN || it.type in WIRED_IN) }) changed(true)
            }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                if (removed.any { it.type in CARD_IN || it.type in WIRED_IN }) changed(false)
            }
        }
        runCatching { audio(context).registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper())) }
        return cb
    }
}
