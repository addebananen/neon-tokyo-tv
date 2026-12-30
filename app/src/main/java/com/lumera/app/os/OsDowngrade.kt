package com.lumera.app.os

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.lumera.app.data.local.NewerDatabase
import java.io.File

/** A Room schema as the build writes it (assets/db-schema.json in the OS's APK), what is used of it. */
internal class DbSchema(@SerializedName("database") val database: Db?) {
    class Db(
        val version: Int,
        val entities: List<Entity>?,
        val views: List<View>?,
        val setupQueries: List<String>?
    )
    class Entity(val tableName: String, val createSql: String, val fields: List<Field>?, val indices: List<Index>?)
    class Field(val columnName: String, val affinity: String?, val notNull: Boolean = false, val defaultValue: String? = null)
    class Index(val createSql: String)
    class View(val viewName: String, val createSql: String)

    companion object {
        fun read(json: String?): DbSchema? =
            runCatching { Gson().fromJson(json, DbSchema::class.java) }.getOrNull()?.takeIf { it.database?.entities?.isNotEmpty() == true }
    }
}

/**
 * The film app's database made over to the form an older version knows, with everything in it that
 * version has room for: profiles, addons, history, the watchlist and what is next. Room only ever
 * goes up; an older app given a newer database can't open it, and [NewerDatabase] would start it
 * empty. The older version's own tables come from its APK, and the rows from the box as it is now.
 */
internal object OsDowngrade {
    /**
     * The commands that fill a new, empty file with [schema]'s tables and the rows of the database
     * attached as "now", whose tables and columns are [has].
     */
    fun plan(schema: DbSchema.Db, has: Map<String, Set<String>>): List<String> = buildList {
        val tables = schema.entities.orEmpty()
        for (t in tables) add(t.createSql.replace(TABLE, t.tableName))
        for (t in tables) {
            val now = has[t.tableName] ?: continue
            val fields = t.fields.orEmpty()
            // (a column only the older version has and won't take empty: its own default, or nothing in its kind)
            val used = fields.filter { it.columnName in now || (it.notNull && it.defaultValue == null) }
            if (used.none { it.columnName in now }) continue
            val into = used.joinToString { q(it.columnName) }
            val from = used.joinToString { f ->
                if (f.columnName !in now) blank(f)
                else if (f.notNull) "ifnull(${q(f.columnName)}, ${f.defaultValue ?: blank(f)})" else q(f.columnName)
            }
            add("INSERT OR IGNORE INTO main.${q(t.tableName)} ($into) SELECT $from FROM now.${q(t.tableName)}")
        }
        for (t in tables) for (i in t.indices.orEmpty()) add(i.createSql.replace(TABLE, t.tableName))
        for (v in schema.views.orEmpty()) add(v.createSql.replace(VIEW, v.viewName))
        addAll(schema.setupQueries.orEmpty())
        add("PRAGMA user_version = ${schema.version}")
    }

    private fun blank(f: DbSchema.Field) = when (f.affinity?.uppercase()) { "INTEGER", "REAL", "NUMERIC" -> "0"; "BLOB" -> "x''"; else -> "''" }
    private fun q(name: String) = "`$name`"

    /** Writes [now] (a whole copy, not the one in use) to [out] in [schema]'s form. */
    fun write(now: File, schema: DbSchema.Db, out: File) {
        out.delete()
        SQLiteDatabase.openOrCreateDatabase(out, null).use { db ->
            db.execSQL("ATTACH DATABASE ? AS now", arrayOf(now.path))
            val has = LinkedHashMap<String, Set<String>>()
            val names = db.rawQuery("SELECT name FROM now.sqlite_master WHERE type = 'table'", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
            for (n in names) has[n] = db.rawQuery("PRAGMA now.table_info(${q(n)})", null).use { c -> buildSet { while (c.moveToNext()) add(c.getString(1)) } }
            for (sql in plan(schema, has)) db.execSQL(sql)
            db.execSQL("DETACH DATABASE now")
        }
        check(NewerDatabase.userVersion(out) == schema.version) { "the database could not be written for the older version" }
    }

    /**
     * Forward again to a version whose database had more in it than this one's: the database it left
     * behind ("main", in [schema]'s form) brought up to date with the one in use ("now"), so what
     * only that version knows is there still. [has] is now's tables and columns, [keys] main's
     * tables and the columns their rows are told apart by.
     */
    fun regain(schema: DbSchema.Db, has: Map<String, Set<String>>, keys: Map<String, List<String>>): List<String> = buildList {
        for (t in schema.entities.orEmpty()) {
            val now = has[t.tableName] ?: continue
            val key = keys[t.tableName].orEmpty().takeIf { it.isNotEmpty() && now.containsAll(it) } ?: continue
            val name = q(t.tableName)
            // (what was removed since stays removed)
            add("DELETE FROM main.$name WHERE NOT EXISTS (SELECT 1 FROM now.$name AS n WHERE ${key.joinToString(" AND ") { "n.${q(it)} = main.$name.${q(it)}" }})")
            val fields = t.fields.orEmpty()
            val used = fields.filter { it.columnName in now || (it.notNull && it.defaultValue == null) }
            val from = used.joinToString { f -> if (f.columnName !in now) blank(f) else if (f.notNull) "ifnull(${q(f.columnName)}, ${f.defaultValue ?: blank(f)})" else q(f.columnName) }
            val both = used.filter { it.columnName in now && it.columnName !in key }
            add("INSERT INTO main.$name (${used.joinToString { q(it.columnName) }}) SELECT $from FROM now.$name WHERE true ON CONFLICT (${key.joinToString { q(it) }}) DO " +
                if (both.isEmpty()) "NOTHING" else "UPDATE SET ${both.joinToString { "${q(it.columnName)} = excluded.${q(it.columnName)}" }}")
        }
    }

    /** [regain] done: [then], the database the newer version left, brought up to date with [now] (a whole copy). */
    fun bringUp(then: File, now: File, schema: DbSchema.Db) {
        check(NewerDatabase.userVersion(then) == schema.version) { "the newer version's database is not in its own form" }
        SQLiteDatabase.openDatabase(then.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL("ATTACH DATABASE ? AS now", arrayOf(now.path))
            fun columns(of: String, table: String) = db.rawQuery("PRAGMA $of.table_info(${q(table)})", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(1) to c.getInt(5)) } }
            val tables = schema.entities.orEmpty().map { it.tableName }
            val has = tables.associateWith { t -> columns("now", t).map { it.first }.toSet() }.filterValues { it.isNotEmpty() }
            val keys = tables.associateWith { t -> columns("main", t).filter { it.second > 0 }.sortedBy { it.second }.map { it.first } }
            db.beginTransaction()
            try { for (sql in regain(schema, has, keys)) db.execSQL(sql); db.setTransactionSuccessful() } finally { db.endTransaction() }
            db.execSQL("DETACH DATABASE now")
        }
    }

    private const val TABLE = "\${TABLE_NAME}"
    private const val VIEW = "\${VIEW_NAME}"
}

/**
 * What the version being left lays ready for the one that comes: the film app's database in its
 * form, and the settings as they were then where the owner asked for them. It waits in
 * files/handover with the version code it is for, and only that version takes it, as its process
 * starts and before anything has read a setting or opened the database.
 */
internal object OsHandover {
    private const val DIR = "handover"
    private const val STALE_MS = 10 * 60_000L

    fun dir(files: File) = File(files, DIR)

    /** This start took on settings from an earlier time (said as the box arrives). */
    @Volatile var tookSettings = false
        private set

    /** Lays an empty hand-over for version [to] and gives its folder; it counts once [seal]ed. */
    fun begin(files: File): File = dir(files).also { it.deleteRecursively(); it.mkdirs() }

    fun seal(files: File, from: Long, to: Long) {
        File(dir(files), "from").writeText("$from")
        File(dir(files), "for").writeText("$to")
    }

    fun take(context: Context) {
        if (!NeonOs.box) return
        val files = context.filesDir ?: return
        if (!dir(files).isDirectory) return
        val code = runCatching { androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0)) }.getOrNull() ?: return
        val did = runCatching { take(files, context.getDatabasePath("lumera_db"), File(context.dataDir, "shared_prefs"), code) }.getOrElse { "failed: ${it.message}" }
        if (did != null) android.util.Log.i("OsVersions", "hand-over: $did")
    }

    /** As [take], on plain folders; says what it did, if anything. */
    fun take(files: File, database: File, prefs: File, code: Long, now: Long = System.currentTimeMillis()): String? {
        val dir = dir(files)
        val to = File(dir, "for").takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull()
        if (to != code) {
            // (still on the version that was to be left, long after: the change never came. Left
            // there, it would be taken by that version years on, over everything since)
            val laid = File(dir, "for").lastModified()
            if (to == null || now - laid > STALE_MS) dir.deleteRecursively()
            return null
        }
        val did = mutableListOf<String>()
        val db = File(dir, "lumera_db")
        if (db.length() > 0L) {
            val parts = listOf("", "-wal", "-shm", "-journal")
            // (an old copy, taken without the app's help: the newer database waits for the app to be new again)
            if (File(dir, "aside").exists()) for (part in parts) { File(database.path + ".newer" + part).delete(); File(database.path + part).renameTo(File(database.path + ".newer" + part)) }
            // (a newer database put aside earlier would come back over everything since, once the app is new again)
            else for (end in listOf("", ".newer", ".between")) for (part in parts) File(database.path + end + part).delete()
            database.parentFile?.mkdirs()
            if (db.renameTo(database)) did += "database ${NewerDatabase.userVersion(database)}"
        }
        File(dir, "prefs").listFiles { f -> f.name.endsWith(".xml") }?.takeIf { it.isNotEmpty() }?.let { list ->
            prefs.mkdirs()
            for (f in list) { File(prefs, f.name + ".bak").delete(); f.renameTo(File(prefs, f.name)) }
            did += "${list.size} settings files"
            tookSettings = true
        }
        dir.deleteRecursively()
        return did.joinToString().ifEmpty { "nothing" }
    }
}
