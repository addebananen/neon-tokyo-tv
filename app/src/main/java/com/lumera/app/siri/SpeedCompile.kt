package com.lumera.app.siri

import android.content.Context
import android.os.Build
import android.util.Log
import kotlin.concurrent.thread

/**
 * Has the TV compile Neon ahead of time right after an update.
 *
 * An app put on by hand comes with its baseline profile, but the TV only compiles it in its
 * nightly maintenance; until then Neon Home and the app run interpreted and start and scroll
 * slower. Adrian updates often, so that was most of the time. Where Shizuku is up and has said
 * yes (as for the Siri Remote), the shell asks for the compile at once, once per version, a while
 * after the home screen opened so it never competes with it. Without Shizuku nothing happens and
 * the TV does it overnight as before.
 */
object SpeedCompile {
    private const val TAG = "NeonSpeedCompile"
    private const val PREFS = "speed_compile"
    private const val DONE_VERSION = "done_version"
    private const val WAIT_MS = 45_000L

    @Volatile private var running = false

    fun maybeRun(context: Context) {
        val app = context.applicationContext
        val version = versionOf(app) ?: return
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getLong(DONE_VERSION, -1L) == version || running) return
        running = true
        thread(name = "speed-compile", isDaemon = true) {
            try {
                Thread.sleep(WAIT_MS)
                // Neon Tokyo OS on the box: root instead of Shizuku, and everything compiled
                // ('speed', as for the launcher and SystemUI); only once root has already said yes
                // in this process, so this never puts Magisk's prompt on the screen by itself. The
                // module's service.sh compiles a new version at the next boot in any case.
                val os = com.lumera.app.os.NeonOs.active
                if (os && !com.lumera.app.os.RootShell.granted) return@thread
                if (!os && !ShizukuBridge.granted()) return@thread
                // (and, done, the Magisk module's own mark for this APK, in the form its service.sh
                // writes it: the module would otherwise compile the same version again next boot)
                val pkg = app.packageName
                val mark = "{ [ -d /data/adb/neon-os ] && apk=\"\$(pm path $pkg | head -n 1 | cut -d: -f2)\" && " +
                    "[ -n \"\$apk\" ] && echo \"\$apk \$(stat -c %Y \"\$apk\")\" > /data/adb/neon-os/compiled; true; }"
                // (one compile at a time with the module's own (its lock), on the little cores with
                // two threads so Home and the film keep the big ones, and no -f, so a version
                // already compiled is skipped: the speed critic, round 6, saw both run at once on
                // all eight cores; in a subshell, as the kept root shell must not exit)
                val lock = "/data/adb/neon-os/compiling"
                val rootCompile = "( if [ -d /data/adb/neon-os ] && ! mkdir $lock 2>/dev/null; then echo 'the module is compiling'; " +
                    "else th=\"\$(getprop dalvik.vm.dex2oat-threads)\"; cs=\"\$(getprop dalvik.vm.dex2oat-cpu-set)\"; " +
                    // (put back however the subshell ends, killed by the root shell's timeout too:
                    // the speed critic, round 7, saw every later dexopt left on two little cores)
                    "trap 'setprop dalvik.vm.dex2oat-threads \"\$th\"; setprop dalvik.vm.dex2oat-cpu-set \"\$cs\"; rmdir $lock 2>/dev/null' EXIT HUP INT TERM; " +
                    "setprop dalvik.vm.dex2oat-threads 2; setprop dalvik.vm.dex2oat-cpu-set 0,1,2,3; " +
                    "cmd package compile -m speed $pkg && $mark; fi )"
                val out = (if (os) com.lumera.app.os.RootShell.run(rootCompile, 15 * 60_000L)
                    else ShizukuBridge.run("cmd package compile -m speed-profile -f ${app.packageName}")) ?: return@thread
                Log.i(TAG, "compile for version $version: ${out.trim().take(200)}")
                if (out.contains("Success", ignoreCase = true)) prefs.edit().putLong(DONE_VERSION, version).apply()
            } catch (e: Exception) {
                Log.w(TAG, "compile not done", e)
            } finally {
                running = false
            }
        }
    }

    private fun versionOf(context: Context): Long? = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    }.getOrNull()
}
