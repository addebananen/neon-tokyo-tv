package com.lumera.app.os

import com.lumera.app.data.local.NewerDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.sql.Connection
import java.sql.DriverManager

/** The box gone back to an older version: its database and settings in that version's form. */
class OsDowngradeTest {
    @get:Rule val folder = TemporaryFolder()

    private val older = """
        {"formatVersion":1,"database":{"version":45,"identityHash":"abc","entities":[
          {"tableName":"profiles","createSql":"CREATE TABLE IF NOT EXISTS `${'$'}{TABLE_NAME}` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `mood` TEXT NOT NULL, `rows` INTEGER NOT NULL, `note` TEXT)",
           "fields":[{"fieldPath":"id","columnName":"id","affinity":"INTEGER","notNull":true},{"columnName":"name","affinity":"TEXT","notNull":true},
             {"columnName":"mood","affinity":"TEXT","notNull":true},{"columnName":"rows","affinity":"INTEGER","notNull":true},{"columnName":"note","affinity":"TEXT"}]},
          {"tableName":"watch_history","createSql":"CREATE TABLE IF NOT EXISTS `${'$'}{TABLE_NAME}` (`id` TEXT NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`id`))",
           "fields":[{"columnName":"id","affinity":"TEXT","notNull":true},{"columnName":"position","affinity":"INTEGER","notNull":true}],
           "indices":[{"name":"i","createSql":"CREATE INDEX IF NOT EXISTS `i` ON `${'$'}{TABLE_NAME}` (`position`)"}]},
          {"tableName":"gone_since","createSql":"CREATE TABLE IF NOT EXISTS `${'$'}{TABLE_NAME}` (`id` INTEGER NOT NULL, PRIMARY KEY(`id`))","fields":[{"columnName":"id","affinity":"INTEGER","notNull":true}]}],
          "views":[],"setupQueries":["CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)","INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'abc')"]}}
    """

    private fun open(f: File): Connection = DriverManager.getConnection("jdbc:sqlite:${f.path}")
    private fun Connection.run(vararg sql: String) = createStatement().use { s -> sql.forEach { s.execute(it) } }
    private fun Connection.ask(sql: String): List<String> = createStatement().use { s ->
        s.executeQuery(sql).use { r -> buildList { while (r.next()) add((1..r.metaData.columnCount).joinToString("|") { r.getString(it) ?: "null" }) } }
    }

    @Test
    fun `everything the older version has room for comes along`() {
        val now = File(folder.root, "now.db")
        open(now).use { it.run(
            // (a column the older one lacks, one that may be empty now, and a table it never knew)
            "CREATE TABLE profiles (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, rows INTEGER, note TEXT, glow INTEGER NOT NULL)",
            "INSERT INTO profiles VALUES (3, 'Adrian''s', NULL, 'hej', 1), (4, 'Gäst', 7, NULL, 0)",
            "CREATE TABLE watch_history (id TEXT NOT NULL PRIMARY KEY, position INTEGER NOT NULL)",
            "INSERT INTO watch_history VALUES ('tt1', 1200), ('tt2', 5)",
            "CREATE TABLE brand_new (id INTEGER)", "INSERT INTO brand_new VALUES (1)", "PRAGMA user_version = 46"
        ) }
        val schema = DbSchema.read(older)!!.database!!
        val out = File(folder.root, "out.db")
        open(out).use { c ->
            c.run("ATTACH DATABASE '${now.path}' AS now")
            val has = c.ask("SELECT name FROM now.sqlite_master WHERE type = 'table'").associateWith { t -> c.ask("PRAGMA now.table_info(`$t`)").map { it.split('|')[1] }.toSet() }
            c.run(*OsDowngrade.plan(schema, has).toTypedArray())
        }
        open(out).use { c ->
            assertEquals(listOf("3|Adrian's||0|hej", "4|Gäst||7|null"), c.ask("SELECT id, name, mood, rows, note FROM profiles ORDER BY id"))
            assertEquals(listOf("tt1|1200", "tt2|5"), c.ask("SELECT * FROM watch_history ORDER BY id"))
            assertEquals(listOf("0"), c.ask("SELECT count(*) FROM gone_since"))
            assertEquals(listOf("abc"), c.ask("SELECT identity_hash FROM room_master_table"))
            assertEquals(listOf("i"), c.ask("SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'i'"))
            assertEquals(emptyList<String>(), c.ask("SELECT name FROM sqlite_master WHERE name = 'brand_new'"))
        }
        assertEquals(45, NewerDatabase.userVersion(out))
    }

    @Test
    fun `forward again, what only the newer version knows is there still`() {
        val then = File(folder.root, "then.db")
        val now = File(folder.root, "now.db")
        val newer = older.replace("\"version\":45", "\"version\":46")
        open(then).use { it.run(
            "CREATE TABLE profiles (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, mood TEXT NOT NULL, rows INTEGER NOT NULL, note TEXT)",
            "INSERT INTO profiles VALUES (3, 'Adrian', 'calm', 5, 'x'), (4, 'Removed since', 'gone', 1, NULL)",
            "CREATE TABLE watch_history (id TEXT NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(id))", "INSERT INTO watch_history VALUES ('tt1', 10)",
            "CREATE TABLE gone_since (id INTEGER NOT NULL, PRIMARY KEY(id))", "INSERT INTO gone_since VALUES (77)", "PRAGMA user_version = 46"
        ) }
        open(now).use { it.run(
            "CREATE TABLE profiles (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, rows INTEGER NOT NULL, note TEXT)",
            "INSERT INTO profiles VALUES (3, 'Adrian S', 9, NULL), (5, 'New since', 2, 'hi')",
            "CREATE TABLE watch_history (id TEXT NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(id))", "INSERT INTO watch_history VALUES ('tt1', 900), ('tt2', 1)", "PRAGMA user_version = 45"
        ) }
        open(then).use { c ->
            c.run("ATTACH DATABASE '${now.path}' AS now")
            fun info(of: String, t: String) = c.ask("PRAGMA $of.table_info(`$t`)").map { it.split('|') }
            val tables = listOf("profiles", "watch_history", "gone_since")
            val has = tables.associateWith { t -> info("now", t).map { it[1] }.toSet() }.filterValues { it.isNotEmpty() }
            val keys = tables.associateWith { t -> info("main", t).filter { it[5] != "0" }.map { it[1] } }
            c.run(*OsDowngrade.regain(DbSchema.read(newer)!!.database!!, has, keys).toTypedArray())
            // (the mood only the newer one knows kept, the rest as it is now; one removed stays removed)
            assertEquals(listOf("3|Adrian S|calm|9|null", "5|New since||2|hi"), c.ask("SELECT id, name, mood, rows, note FROM profiles ORDER BY id"))
            assertEquals(listOf("tt1|900", "tt2|1"), c.ask("SELECT * FROM watch_history ORDER BY id"))
            assertEquals(listOf("77"), c.ask("SELECT id FROM gone_since"))
        }
    }

    @Test
    fun `an old copy taken puts the newer database aside for later`() {
        laid()
        File(OsHandover.dir(files), "aside").writeText("")
        assertEquals("database 45, 1 settings files", OsHandover.take(files, db, prefs, 9100))
        assertEquals(2, db.readBytes()[150].toInt())
        assertEquals(1, File(db.path + ".newer").readBytes()[150].toInt())
        assertEquals("of the newer one", File(db.path + ".newer-wal").readText())
        assertEquals("the newer app is back: its database too", NewerDatabase.settle(db, 46))
        assertEquals(1, db.readBytes()[150].toInt())
    }

    @Test
    fun `no schema in the older version is no plan, not a crash`() {
        assertNull(DbSchema.read(null))
        assertNull(DbSchema.read(""))
        assertNull(DbSchema.read("{}"))
        assertNull(DbSchema.read("not json"))
    }

    private val files get() = File(folder.root, "files")
    private val db get() = File(folder.root, "databases/lumera_db")
    private val prefs get() = File(folder.root, "shared_prefs")
    private fun database(version: Int, mark: Int) = ByteArray(200).also { ByteBuffer.wrap(it).putInt(60, version); it[150] = mark.toByte() }

    private fun laid() {
        db.parentFile!!.mkdirs(); prefs.mkdirs()
        db.writeBytes(database(46, 1))
        File(db.path + "-wal").writeText("of the newer one")
        File(db.path + ".newer").writeBytes(database(47, 9))
        File(prefs, "neon_home.xml").writeText("new look")
        File(prefs, "neon_home.xml.bak").writeText("half written")
        File(prefs, "trakt.xml").writeText("signed in")
        val hand = OsHandover.begin(files)
        File(hand, "lumera_db").writeBytes(database(45, 2))
        File(hand, "prefs").mkdirs()
        File(hand, "prefs/neon_home.xml").writeText("old look")
        OsHandover.seal(files, 9130, 9100)
    }

    @Test
    fun `the version it is for takes it, whole and once`() {
        laid()
        assertEquals("database 45, 1 settings files", OsHandover.take(files, db, prefs, 9100))
        assertEquals(2, db.readBytes()[150].toInt())
        // (nothing of the newer database left to be read into the older, or to come back later over it)
        assertFalse(File(db.path + "-wal").exists())
        assertFalse(File(db.path + ".newer").exists())
        assertEquals("old look", File(prefs, "neon_home.xml").readText())
        assertFalse(File(prefs, "neon_home.xml.bak").exists())
        assertEquals("signed in", File(prefs, "trakt.xml").readText())
        assertNull(OsHandover.take(files, db, prefs, 9100))
        assertFalse(OsHandover.dir(files).exists())
    }

    @Test
    fun `the version being left never takes it, and one never fetched is thrown away`() {
        laid()
        assertNull(OsHandover.take(files, db, prefs, 9130))
        assertTrue(OsHandover.dir(files).exists())
        assertEquals(1, db.readBytes()[150].toInt())
        assertNull(OsHandover.take(files, db, prefs, 9130, now = System.currentTimeMillis() + 3_600_000L))
        assertFalse(OsHandover.dir(files).exists())
        assertEquals(1, db.readBytes()[150].toInt())
        assertEquals("new look", File(prefs, "neon_home.xml").readText())
    }

    @Test
    fun `one not sealed was cut short and is thrown away`() {
        laid()
        File(OsHandover.dir(files), "for").delete()
        assertNull(OsHandover.take(files, db, prefs, 9100))
        assertFalse(OsHandover.dir(files).exists())
        assertEquals(1, db.readBytes()[150].toInt())
    }
}
