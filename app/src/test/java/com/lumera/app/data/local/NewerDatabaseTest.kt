package com.lumera.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer

class NewerDatabaseTest {
    @get:Rule val folder = TemporaryFolder()

    private fun database(version: Int, mark: Byte): ByteArray =
        ByteArray(200).also { ByteBuffer.wrap(it).putInt(60, version); it[150] = mark }

    @Test
    fun `an older app starts clean, and the newer one finds its database again`() {
        val db = File(folder.root, "lumera_db")
        db.writeBytes(database(47, 1))
        File(folder.root, "lumera_db-wal").writeText("wal of 47")

        NewerDatabase.settle(db, 46)
        assertFalse(db.exists())
        assertFalse(File(folder.root, "lumera_db-wal").exists())

        // (the older app makes its own)
        db.writeBytes(database(46, 2))
        NewerDatabase.settle(db, 46)
        assertEquals(2, db.readBytes()[150].toInt())

        NewerDatabase.settle(db, 47)
        assertEquals(47, NewerDatabase.userVersion(db))
        assertEquals(1, db.readBytes()[150].toInt())
        assertEquals("wal of 47", File(folder.root, "lumera_db-wal").readText())
    }

    @Test
    fun `an ordinary database, or none, is left alone`() {
        val db = File(folder.root, "lumera_db")
        NewerDatabase.settle(db, 46)
        assertFalse(db.exists())
        db.writeBytes(database(45, 3))
        NewerDatabase.settle(db, 46)
        assertTrue(db.exists())
        assertEquals(3, db.readBytes()[150].toInt())
    }
}
