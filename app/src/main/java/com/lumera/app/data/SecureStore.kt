package com.lumera.app.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File

/**
 * The app's encrypted stores (the sign-ins of Trakt, Stremio, Live TV and the lights), opened the
 * same way. They share one key in Android's keystore, so what goes wrong with one must not take
 * the others along, and none may stop the app from starting.
 */
internal object SecureStore {
    private const val TAG = "SecureStore"
    private const val TRIES = 3
    private const val PLAIN = "_fallback"

    /**
     * The store [name], or a plain private one when the keystore doesn't work. A store that can't
     * be read any more (the power went as it was written, or its key was made anew) is emptied:
     * its sign-in has to be made again, and everything else goes on. Called off the main thread
     * where it can be: a keystore that is slow to wake is asked three times.
     */
    fun open(context: Context, name: String): SharedPreferences {
        val app = context.applicationContext ?: context
        var emptied = false
        for (n in 1..TRIES) {
            try {
                return create(app, name).also { runCatching { takeOver(app, name, it) } }
            } catch (e: Exception) {
                Log.w(TAG, "$name could not be opened (try $n): $e")
                if (!emptied && unreadable(e)) {
                    emptied = true
                    runCatching { app.deleteSharedPreferences(name) }
                } else if (n < TRIES) Thread.sleep(150L * n)
            }
        }
        Log.w(TAG, "$name is kept in private app storage")
        return app.getSharedPreferences(name + PLAIN, Context.MODE_PRIVATE)
    }

    /**
     * What was kept in the plain store while the keystore didn't work moves into [store], over what
     * that has: it is the newer (a sign-in made meanwhile was thrown away where there was an older
     * one: the speed critic, round 15).
     */
    private fun takeOver(app: Context, name: String, store: SharedPreferences) {
        if (!File(app.dataDir, "shared_prefs/$name$PLAIN.xml").exists()) return
        val kept = app.getSharedPreferences(name + PLAIN, Context.MODE_PRIVATE).all
        if (kept.isNotEmpty()) {
            val edit = store.edit()
            for ((k, v) in kept) when (v) {
                is String -> edit.putString(k, v)
                is Long -> edit.putLong(k, v)
                is Int -> edit.putInt(k, v)
                is Boolean -> edit.putBoolean(k, v)
                is Set<*> -> edit.putStringSet(k, v.filterIsInstance<String>().toSet())
            }
            if (!edit.commit()) return
        }
        app.deleteSharedPreferences(name + PLAIN)
        Log.i(TAG, "$name moved to the encrypted store (${kept.size} entries)")
    }

    private fun create(app: Context, name: String): SharedPreferences = EncryptedSharedPreferences.create(
        app, name, key(app),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    /** One at a time: two stores first opened together could each make the key, and one was then locked out for good. */
    @Synchronized
    private fun key(app: Context): MasterKey =
        MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()

    /** Its contents are not what this key wrote (and not the keystore failing just now). */
    internal fun unreadable(e: Throwable): Boolean = generateSequence(e) { it.cause }.take(8).any {
        it is javax.crypto.AEADBadTagException || it.javaClass.simpleName.startsWith("InvalidProtocolBuffer")
    }
}
