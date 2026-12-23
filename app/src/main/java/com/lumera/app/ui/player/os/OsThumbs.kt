package com.lumera.app.ui.player.os

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Neon Tokyo OS: open (outline) thumbs for an answer not yet given. The icon sets' own "off" thumbs
 * draw solid in the rounded set and nearly solid at 24 dp in the outlined one, so an unrated Rate
 * button read as "Liked" (critic film rounds 20-21). These are Material Symbols' outline thumbs
 * (Apache 2.0), a clear line beside the solid thumb that means chosen.
 */
object OsThumbs {
    val UpOpen: ImageVector by lazy {
        thumb(
            "M840-640q32 0 56 24t24 56v80q0 7-2 15t-4 15L794-168q-9 20-30 34t-44 14H280v-520l240-238q15-15 35.5-17.5T595-888q19 10 28 28t4 37l-45 183h258Zm-480 34v406h360l120-280v-80H480l54-220-174 174ZM160-120q-33 0-56.5-23.5T80-200v-360q0-33 23.5-56.5T160-640h120v80H160v360h120v80H160Zm200-80v-406 406Z",
            "OsThumbUpOpen"
        )
    }
    val DownOpen: ImageVector by lazy {
        thumb(
            "M120-320q-32 0-56-24t-24-56v-80q0-7 2-15t4-15l120-282q9-20 30-34t44-14h440v520L440-82q-15 15-35.5 17.5T365-72q-19-10-28-28t-4-37l45-183H120Zm480-34v-406H240L120-480v80h360l-54 220 174-174Zm200-486q33 0 56.5 23.5T880-760v360q0 33-23.5 56.5T800-320H680v-80h120v-360H680v-80h120Zm-200 80v406-406Z",
            "OsThumbDownOpen"
        )
    }

    // (the symbols are drawn on a 960 grid that runs from -960 to 0 in y)
    private fun thumb(d: String, name: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 960f, 960f)
            .addGroup(translationY = 960f)
            .addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black))
            .clearGroup()
            .build()
}
