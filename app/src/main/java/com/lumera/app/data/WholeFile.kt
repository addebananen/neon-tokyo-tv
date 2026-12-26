package com.lumera.app.data

import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Writes a file whole or not at all: beside its place first, on the disk itself, then moved over the
 * old one. A box that loses its power while a picture or a list is written straight onto its only copy
 * comes back with an empty or half file, which counted as there from then on (the speed critic, round
 * 16). Never on the main thread: it waits for the disk.
 */
internal object WholeFile {
    @Synchronized
    fun write(to: File, fill: (OutputStream) -> Unit) {
        to.parentFile?.mkdirs()
        val part = File(to.path + ".part")
        try {
            FileOutputStream(part).use {
                fill(it)
                it.flush()
                it.fd.sync()
            }
            if (!part.renameTo(to)) throw IOException("${to.name} could not be moved in place")
        } catch (e: Throwable) {
            part.delete()
            throw e
        }
    }

    fun text(to: File, text: String) = write(to) { it.write(text.toByteArray()) }

    /**
     * A picture whole or not at all. compress swallows what the disk says and answers false: on a
     * full box half a picture was moved in place and counted as whole (the speed critic, round 17).
     */
    fun picture(to: File, picture: Bitmap, format: Bitmap.CompressFormat, quality: Int = 100) = write(to) {
        if (!picture.compress(format, quality, it)) throw IOException("${to.name} could not be written")
    }
}
