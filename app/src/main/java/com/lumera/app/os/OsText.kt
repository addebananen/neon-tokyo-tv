package com.lumera.app.os

/**
 * The OS speaks English everywhere (Adrian, 2026-12-16); the Google TV app keeps its Swedish.
 * NeonOs.active is a build constant, so each call folds to one string.
 */
fun osEn(sv: String, en: String): String = if (NeonOs.active) en else sv

/**
 * One clock for the whole OS (critic 2026-12-17: Home said 16:44, the player 4:44 PM, YouTube 9:24):
 * 16:44 when the TV counts 24 hours, else 4:44 without AM/PM, as Home's big clock writes it.
 */
fun osClock(context: android.content.Context, millis: Long = System.currentTimeMillis()): String =
    java.text.SimpleDateFormat(
        if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm",
        java.util.Locale.getDefault(),
    ).format(java.util.Date(millis))
