package com.lumera.app.data.local

import java.io.File
import java.io.RandomAccessFile

/**
 * The film app put back to an older version than the one its database was last used with (an older
 * Neon Tokyo OS module on the box): Room can't read it and stops the app, at every start, and Home
 * shares its process. The newer database is put aside instead, whole, and the app starts with an
 * empty one; once the app is new enough again it comes back as it was.
 */
internal object NewerDatabase {
    private val PARTS = listOf("", "-wal", "-shm")

    /** Before the database at [db] is opened by an app that knows [version]; says what it did, if anything. */
    fun settle(db: File, version: Int): String? = runCatching {
        val aside = File(db.path + ".newer")
        if (userVersion(db) > version) {
            move(db, aside)
            "the database is of a newer app (this one knows $version): put aside"
        } else if (aside.exists() && userVersion(aside) <= version) {
            move(db, File(db.path + ".between"))
            move(aside, db)
            "the newer app is back: its database too"
        } else null
    }.getOrElse { "not looked at: ${it.message}" }

    private fun move(from: File, to: File) = PARTS.forEach { part ->
        val target = File(to.path + part)
        target.delete()
        File(from.path + part).takeIf { it.exists() }?.renameTo(target)
    }

    /** SQLite's "user version", which Room keeps its own in: four bytes in the file's header. */
    fun userVersion(db: File): Int {
        if (db.length() < 100L) return 0
        return RandomAccessFile(db, "r").use { it.seek(60L); it.readInt() }
    }
}
