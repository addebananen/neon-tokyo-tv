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

/**
 * Which of the USB inputs is the instrument's. To Android everything with a microphone is the
 * same: a DualSense on its cable, a webcam, a voice remote's dongle and a Scarlett. Picking the
 * first of them put a game pad's microphone through the bass amp, live, the moment it was plugged in.
 */
internal object JamPick {
    /** A USB input as [JamDevices] sees it: [out] the card has a way out too, the rest what else the same USB device is. */
    data class In(val name: String, val out: Boolean, val camera: Boolean = false, val pad: Boolean = false, val keys: Boolean = false)

    private val INSTRUMENT = Regex("guitar|bass|rocksmith|irig|scarlett|focusrite|line ?6|instrument|jamman|hi-?z", RegexOption.IGNORE_CASE)

    /** May be an instrument's way in: not a game pad's, a camera's or (keys, and no way out) a voice remote's. */
    fun may(d: In): Boolean = !d.camera && !d.pad && !(d.keys && !d.out)

    /** Surely one, to play by itself when plugged in: a sound card with a way out, or a cable that says so. */
    fun sure(d: In): Boolean = may(d) && (d.out || INSTRUMENT.containsMatchIn(d.name))

    /** The one to play, or null: a sure one before a maybe, in the order they were plugged in. */
    fun <T> of(all: List<Pair<T, In>>): Pair<T, In>? = all.firstOrNull { sure(it.second) } ?: all.firstOrNull { may(it.second) }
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

    /** The cable's way in, if one is plugged: a USB card or adapter first ([JamPick]), a wired jack after. */
    fun input(context: Context): AudioDeviceInfo? = pick(context)?.first

    /** What is plugged in is an instrument's way in for sure (it may play by itself). */
    fun surelyInstrument(context: Context): Boolean = pick(context)?.second?.let { JamPick.sure(it) } ?: false

    private fun pick(context: Context): Pair<AudioDeviceInfo, JamPick.In>? {
        val ins = runCatching { audio(context).getDevices(AudioManager.GET_DEVICES_INPUTS).toList() }.getOrDefault(emptyList())
        val usb = ins.filter { it.type in CARD_IN }
        return (if (usb.isEmpty()) null else JamPick.of(describe(context, usb)))
            ?: ins.firstOrNull { it.type in WIRED_IN }?.let { it to JamPick.In(nameOf(it), out = true) }
    }

    /** The USB inputs with what else each one's device is, as the USB bus and the input devices know it. */
    private fun describe(context: Context, ins: List<AudioDeviceInfo>): List<Pair<AudioDeviceInfo, JamPick.In>> {
        val outs = runCatching { audio(context).getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.type in CARD_IN } }.getOrDefault(emptyList())
        val bus = runCatching { context.getSystemService(android.hardware.usb.UsbManager::class.java).deviceList.values.toList() }.getOrDefault(emptyList())
        val keys = runCatching { android.view.InputDevice.getDeviceIds().toList().mapNotNull { android.view.InputDevice.getDevice(it) } }.getOrDefault(emptyList())
        return ins.map { d ->
            val name = d.productName?.toString()?.trim().orEmpty()
            // (the same card shows the same address, or at least the same name, both ways)
            val out = outs.any { (card(d).isNotEmpty() && card(it) == card(d)) || (name.isNotEmpty() && it.productName?.toString()?.trim() == name) }
            // (Android puts "USB-Audio - " before the name the device gives itself)
            val usb = bus.firstOrNull { u -> u.productName?.trim()?.let { it.isNotEmpty() && name.contains(it, true) } == true }
            val same = keys.filter { k ->
                if (usb != null) k.vendorId == usb.vendorId && k.productId == usb.productId
                else name.isNotEmpty() && k.name.contains(name.substringAfter("USB-Audio - "), true)
            }
            d to JamPick.In(
                name, out,
                camera = usb != null && (0 until usb.interfaceCount).any { usb.getInterface(it).interfaceClass == android.hardware.usb.UsbConstants.USB_CLASS_VIDEO },
                pad = usb?.vendorId in PAD_MAKERS || same.any { it.supportsSource(android.view.InputDevice.SOURCE_GAMEPAD) || it.supportsSource(android.view.InputDevice.SOURCE_JOYSTICK) },
                keys = same.isNotEmpty(),
            )
        }
    }

    /** Sony, Microsoft, Nintendo, 8BitDo: known as pads before Android has their buttons ready. */
    private val PAD_MAKERS = setOf(0x054C, 0x045E, 0x057E, 0x2DC8)

    /** Which sound card it is, of "card=1;device=0;" ("" when Android doesn't say). */
    private fun card(d: AudioDeviceInfo): String = if (android.os.Build.VERSION.SDK_INT >= 28) d.address.substringBefore(";") else ""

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
