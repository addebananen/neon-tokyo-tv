package com.lumera.app.ui.profiles

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.Log
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.lumera.app.R
import com.lumera.app.launcher.HomeProfile
import com.lumera.app.launcher.HomeProfiles
import com.lumera.app.launcher.faceColours
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Neon Tokyo OS: the box knows who lives here, so the film app never asks. Everyone with a Home has
 * a film profile with the same name and picture, made the first time it is needed, and the one whose
 * Home it is now is the one watching. It welcomed the household a second time, "Create profile", over
 * a film a phone had just sent (whole-OS critic round 67).
 */
internal object OsHousehold {
    private const val PREFS = "os_household"

    /** A film profile made for (or found for) a Home: what it took from it, to follow when that changes. */
    data class Tie(val film: Int, val name: String, val photo: String, val avatar: String)

    /** One side's people, as far as the choice below needs them. */
    data class One(val id: String, val name: String)

    data class Plan(
        /** The film profile watching now; null with [make] holding the one to be made for it, or to ask. */
        val sign: Int?,
        /** The Homes to make a film profile for. */
        val make: List<String>
    )

    /**
     * Who watches as [active]'s Home is the one on. A film profile tied to it, else one of the same
     * name. None: one is made, unless the film app already has people of its own who were never the
     * box's (they are asked, as before). One taken away by hand is not made again behind one's back.
     */
    fun plan(homes: List<One>, active: String, films: Map<Int, String>, ties: Map<String, Int>): Plan {
        fun film(h: One): Int? = ties[h.id]?.takeIf { it in films }
            ?: films.entries.firstOrNull { it.value.trim().equals(h.name.trim(), ignoreCase = true) && it.key !in ties.values }?.key
        val mine = films.isEmpty() || ties.isNotEmpty()
        return Plan(
            sign = homes.firstOrNull { it.id == active }?.let(::film),
            make = if (!mine) emptyList() else homes.filter { film(it) == null && (films.isEmpty() || it.id !in ties) }.map { it.id }
        )
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun ties(context: Context): Map<String, Tie> = prefs(context).all.mapNotNull { (id, v) ->
        runCatching { JSONObject(v as String).let { id to Tie(it.getInt("film"), it.getString("name"), it.getString("photo"), it.getString("avatar")) } }.getOrNull()
    }.toMap()

    fun tie(context: Context, home: String, t: Tie) {
        prefs(context).edit().putString(home, JSONObject().put("film", t.film).put("name", t.name).put("photo", t.photo).put("avatar", t.avatar).toString()).apply()
    }

    /** [home]'s face as Home draws it: their photo, else their letter on their colours. Off the main thread. */
    fun face(context: Context, home: HomeProfile): String? {
        home.photo?.let { File(it) }?.takeIf { it.isFile }?.let { f -> runCatching { ProfilePhotos.save(context, f.readBytes()) }.getOrNull()?.let { return it } }
        val size = 512
        val at = HomeProfiles.get(context).profiles.value.indexOfFirst { it.id == home.id }.coerceAtLeast(0)
        val (light, deep) = faceColours(at)
        val picture = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), light.toArgb(), deep.toArgb(), Shader.TileMode.CLAMP) })
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = size * 0.46f
            textAlign = Paint.Align.CENTER
            typeface = runCatching { ResourcesCompat.getFont(context, R.font.outfit_semibold) }.getOrNull()
        }
        canvas.drawText(
            home.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "\u2022",
            size / 2f, size / 2f - (ink.ascent() + ink.descent()) / 2f, ink
        )
        val bytes = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        picture.recycle()
        return ProfilePhotos.save(context, bytes).also { if (it == null) Log.i("NeonProfiles", "no face could be drawn for a Home") }
    }
}

/**
 * The very first start, while the rows' catalogs come: after a moment the row they will stand in, as
 * card backs where its posters come, and its words where the row's name will be. (The words stood
 * alone in the middle of an empty room: whole-OS critic round 69.)
 */
@androidx.compose.runtime.Composable
internal fun OsHouseholdWait() {
    val shown = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) { shown.animateTo(1f, androidx.compose.animation.core.tween(400, delayMillis = 900)) }
    val breath = com.lumera.app.os.rememberOsBreath()
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }) {
        androidx.compose.material3.Text(
            "Setting out your films",
            fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 18.sp,
            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.78f),
            modifier = androidx.compose.ui.Modifier.offset(x = 120.dp, y = 247.dp)
        )
        com.lumera.app.os.OsGhostPosters(
            breath, count = 6, gap = 24.dp, width = 126.dp, tall = 189.dp, captions = false,
            modifier = androidx.compose.ui.Modifier.offset(x = 120.dp, y = 288.dp).wrapContentWidth(androidx.compose.ui.Alignment.Start, unbounded = true)
        )
    }
}
