package io.github.jqssun.airplay

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

// Neon Tokyo OS: built against Android 16's SDK for an Android 12 box, where no local-network
// permission exists yet (it comes with a later Android), so the network is always allowed
@Suppress("UnusedReceiverParameter")
fun Context.hasLocalNetwork() = true

fun Context.appSettingsIntent() =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
