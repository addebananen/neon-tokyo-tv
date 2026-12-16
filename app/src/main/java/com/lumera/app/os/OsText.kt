package com.lumera.app.os

/**
 * The OS speaks English everywhere (Adrian, 2026-12-16); the Google TV app keeps its Swedish.
 * NeonOs.active is a build constant, so each call folds to one string.
 */
fun osEn(sv: String, en: String): String = if (NeonOs.active) en else sv
