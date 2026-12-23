package com.lumera.app.siri

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import java.io.File
import kotlin.system.exitProcess

/**
 * The Siri Remote bridge. Runs on the TV as the shell user, started over ADB:
 *
 *   CLASSPATH=$(pm path com.neontokyo.tv | cut -d: -f2) setsid app_process /system/bin \
 *       com.lumera.app.siri.SiriBridge com.neontokyo.tv
 *
 * It keeps the Bluetooth link to the remote ([SiriLink]), lets the Rust engine turn reports into
 * keys ([SiriNative]) and injects those keys into whatever is on screen, so the remote works in
 * every app, on Neon Home and over the consoles alike. [SiriStatusServer] lets Neon Tokyo's
 * settings page see and change it.
 */
object SiriBridge : SiriLink.Listener {
    private const val TAG = "NeonSiri"
    const val VERSION = 1
    /**
     * The bridge is started in a loop that brings it back after a crash ([LAUNCH]); these two
     * exits end the loop instead.
     */
    const val EXIT_ALREADY_RUNNING = 3
    const val EXIT_STOPPED = 4

    /**
     * How the bridge is started on the TV, as the shell user (`adb shell`, or Neon Tokyo itself
     * over the TV's own wireless debugging): in a loop that restarts it 2 s after a crash.
     * `%1$s` is the APK, `%2$s` the package.
     */
    const val LAUNCH = "cd /data/local/tmp; setsid sh -c 'while :; do CLASSPATH=%1\$s app_process /system/bin " +
        "com.lumera.app.siri.SiriBridge %2\$s; c=\$?; [ \$c -eq $EXIT_ALREADY_RUNNING ] || [ \$c -eq $EXIT_STOPPED ] && break; " +
        "echo bridge exited \$c, restarting; sleep 2; done' > /data/local/tmp/neon-siri.log 2>&1 < /dev/null &"

    private lateinit var handler: Handler
    private lateinit var link: SiriLink
    var config = SiriConfig.load()
        private set
    private var engine = 0L
    private var generation = 0
    private val downTimes = HashMap<Int, Long>()
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile var remoteName = ""
        private set
    @Volatile var connected = false
        private set
    @Volatile var battery = -1
        private set
    @Volatile var problem = ""
        private set
    @Volatile var keysSent = 0L
        private set
    val linkState: String get() = when {
        keysOnly -> KEYS_ONLY
        ::link.isInitialized -> link.state
        else -> "starting"
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val pkg = args.firstOrNull() ?: "com.neontokyo.tv"
        VoiceRelay.packageName = pkg
        Looper.prepareMainLooper()
        handler = Handler(Looper.getMainLooper())
        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            Log.e(TAG, "bridge crashed", e)
            System.err.println("bridge crashed: $e")
            exitProcess(1)
        }
        loadEngine(pkg)
        if (args.getOrNull(1) == "check") {
            check()
            exitProcess(0)
        }
        sim = args.getOrNull(1) == "sim"
        keysOnly = args.getOrNull(1) == "keys"
        debug = sim || args.getOrNull(1) == "debug"
        if (!SiriStatusServer.start(this)) {
            System.err.println("another bridge is already running")
            exitProcess(EXIT_ALREADY_RUNNING)
        }
        println("Neon Tokyo Siri Remote bridge $VERSION running (pid ${android.os.Process.myPid()})" +
            when { sim -> " in simulation"; keysOnly -> " for the phone's keys only"; else -> "" })
        updateWakeLock()
        if (!sim && !keysOnly) {
            link = SiriLink(handler, this)
            link.start(config.address)
        }
        Looper.loop()
    }

    /**
     * `... SiriBridge <package> keys`: no remote at all (the module's `siri=off`), only the phone's
     * keys and typing for every app ([SiriStatusServer]'s key, hold and type). No Bluetooth, no
     * wake lock.
     */
    @Volatile var keysOnly = false
        private set
    const val KEYS_ONLY = "keys only"

    /** Prints what it does: every report, key and action. */
    private var debug = false

    /**
     * `... SiriBridge <package> sim`: no Bluetooth; a pretend remote's reports come from a script
     * ([play]), and everything after that runs exactly as with a real one. For the emulator test.
     */
    @Volatile var sim = false
        private set

    /**
     * Plays a script of remote reports, one per line, timed from now:
     *
     *   <ms> ready <generation>      the remote connects
     *   <ms> r <report id> <hex>     one notification
     *   <ms> lost                    the link drops
     *   <ms> mark <text>             printed, so a test can tell the parts apart
     */
    fun play(path: String): Boolean {
        if (!sim) return false
        val lines = runCatching { File(path).readLines() }.getOrElse { return false }
        val start = SystemClock.uptimeMillis() + 50
        for (line in lines) {
            val p = line.trim().split(' ')
            val at = p.firstOrNull()?.toLongOrNull() ?: continue
            val action: () -> Unit = when (p.getOrNull(1)) {
                "ready" -> { { onReady(p.getOrNull(2)?.toIntOrNull() ?: 3, "Simulated Siri Remote", "00:00:00:00:00:00") } }
                "lost" -> { { onLost() } }
                "mark" -> { { println("mark ${p.drop(2).joinToString(" ")}") } }
                "r" -> {
                    val id = p.getOrNull(2)?.toIntOrNull(16) ?: continue
                    val hex = p.getOrNull(3).orEmpty()
                    val data = ByteArray(hex.length / 2) { hex.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
                    ({ onReport(id, data) })
                }
                else -> continue
            }
            handler.postAtTime({ action() }, start + at)
        }
        return true
    }

    /** `... SiriBridge <package> check`: what this TV lets the bridge do, without starting it. */
    private fun check() {
        val ctx = ShellEnv.context
        println("uid ${android.os.Process.myUid()} package ${ctx.opPackageName}")
        for (p in listOf("android.permission.BLUETOOTH_PRIVILEGED", "android.permission.BLUETOOTH_CONNECT",
            "android.permission.BLUETOOTH_SCAN", "android.permission.INJECT_EVENTS", "android.permission.WAKE_LOCK")) {
            println("$p: ${if (ctx.checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED) "yes" else "NO"}")
        }
        val adapter = runCatching {
            android.bluetooth.BluetoothManager::class.java.getDeclaredConstructor(Context::class.java)
                .apply { isAccessible = true }.newInstance(ctx).adapter
        }.onFailure { println("bluetooth manager: $it") }.getOrNull()
        println("bluetooth: ${runCatching { adapter?.isEnabled }.getOrElse { it.toString() }}")
        runCatching {
            adapter?.bondedDevices?.forEach { println("  paired: ${it.address} ${it.name} type ${it.type}") }
        }.onFailure { println("paired devices: $it") }
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        println("screen on: ${pm.isInteractive}")
        runCatching {
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NeonTokyo:SiriCheck")
            wl.acquire(1_000); wl.release(); println("wake lock: yes")
        }.onFailure { println("wake lock: $it") }
        // If Android made an input device of the remote itself, its keys would arrive twice
        for (id in InputDevice.getDeviceIds()) {
            val d = InputDevice.getDevice(id) ?: continue
            if (d.vendorId == SiriLink.APPLE || "siri" in d.name.lowercase()) {
                val dup = intArrayOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK)
                println("input device of the remote: ${d.name}, its own keys ${d.hasKeys(*dup).toList()}")
            }
        }
        val t = SystemClock.uptimeMillis()
        val probe = KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_UNKNOWN, 0)
        println("key injection: ${ShellEnv.inject(probe)}")
        val e = SiriNative.nativeCreate(3)
        println("rust engine: ${if (e != 0L) "loaded" else "NO"}")
        SiriNative.nativeDestroy(e)
    }

    /** The Rust library ships in the APK; shell may not map it from there, so it is copied first. */
    private fun loadEngine(pkg: String) {
        val dir = ShellEnv.systemContext.packageManager.getApplicationInfo(pkg, 0).nativeLibraryDir
        val lib = File(dir, "libneon_siri.so")
        val ok = runCatching { System.load(lib.absolutePath) }.isSuccess
        if (!ok) {
            SiriConfig.DIR.mkdirs()
            val copy = File(SiriConfig.DIR, "libneon_siri.so")
            // no library in the app (the emulator test strips it): one pushed there beforehand
            if (lib.exists()) lib.inputStream().use { input -> copy.outputStream().use { input.copyTo(it) } }
            System.load(copy.absolutePath)
        }
    }

    // ------------------------------------------------------------------ commands

    fun pair() = handler.post {
        problem = ""
        if (::link.isInitialized) link.pair()
    }

    fun forget() = handler.post {
        config = config.copy(address = "")
        config.save()
        if (!::link.isInitialized) return@post
        link.close()
        link.start("")
    }

    fun configure(pairs: Map<String, String>) = handler.post {
        config = config.with(pairs)
        config.save()
        applyConfig()
        updateWakeLock()
    }

    fun stop() = handler.post {
        release()
        if (::link.isInitialized) link.close()
        wakeLock?.let { if (it.isHeld) it.release() }
        exitProcess(EXIT_STOPPED)
    }

    private fun applyConfig() {
        if (engine == 0L) return
        val c = config
        SiriNative.nativeConfigure(
            engine, c.scrollSpeed, c.momentum, c.ringScrub && generation != 1,
            c.edgeTaps || generation == 1, c.backHoldHome, c.siriKey, c.tvDoubleKey, c.tvHoldKey
        )
    }

    /**
     * A TV asleep with its CPU stopped cannot hear the remote. Holding a partial wake lock keeps
     * the Bluetooth link alive with the screen off, so Power turns the TV back on.
     */
    private fun updateWakeLock() {
        val pm = ShellEnv.context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (config.wakeFromRemote && !keysOnly) {
            if (wakeLock == null) wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NeonTokyo:SiriRemote")
            wakeLock?.let { if (!it.isHeld) it.acquire() }
        } else {
            wakeLock?.let { if (it.isHeld) it.release() }
        }
    }

    // ------------------------------------------------------------------ link events

    override fun onReady(generation: Int, name: String, address: String) {
        if (engine == 0L || this.generation != generation) {
            if (engine != 0L) SiriNative.nativeDestroy(engine)
            engine = SiriNative.nativeCreate(generation)
            this.generation = generation
        }
        applyConfig()
        remoteName = name
        connected = true
        problem = ""
        if (config.address != address) {
            config = config.copy(address = address)
            config.save()
        }
        Log.i(TAG, "ready: gen $generation $name $address")
        if (debug) println("ready: gen $generation $name $address")
        apply(SiriNative.nativeConnected(engine, now()))
    }

    override fun onReport(reportId: Int, data: ByteArray) {
        if (debug && reportId != 0xFA) println("report %02x %s".format(reportId, data.joinToString(" ") { "%02x".format(it) }))
        if (engine == 0L) return
        if (reportId == 0xFA) {
            SiriNative.nativeAudioFrame(data)?.let { VoiceRelay.frame(it) }
            return
        }
        apply(SiriNative.nativeReport(engine, reportId, data, now()))
    }

    override fun onLost() {
        connected = false
        if (engine != 0L) apply(SiriNative.nativeDisconnected(engine, now()))
    }

    override fun onBattery(percent: Int) {
        battery = percent
    }

    override fun onProblem(text: String) {
        problem = text
        if (debug) println("problem: $text")
        Log.w(TAG, text)
    }

    override fun onPaired(address: String) {
        config = config.copy(address = address)
        config.save()
    }

    // ------------------------------------------------------------------ output

    private val tick = Runnable { if (engine != 0L) apply(SiriNative.nativeTick(engine, now())) }

    private fun now() = SystemClock.uptimeMillis()

    private fun apply(out: IntArray) {
        var i = 1
        while (i + 3 < out.size) {
            val kind = out[i]
            val code = out[i + 1]
            val repeat = out[i + 2]
            val flags = out[i + 3]
            when (kind) {
                SiriOut.KEY_DOWN -> key(code, true, repeat, false)
                SiriOut.KEY_UP -> key(code, false, 0, flags and SiriOut.FLAG_CANCELED != 0)
                SiriOut.POWER -> power()
                SiriOut.VOICE_START -> { if (debug) println("voice start"); VoiceRelay.start() }
                SiriOut.VOICE_STOP -> { if (debug) println("voice stop"); VoiceRelay.stop() }
            }
            i += 4
        }
        handler.removeCallbacks(tick)
        val due = out.firstOrNull() ?: -1
        if (due >= 0) handler.postDelayed(tick, due.toLong().coerceAtLeast(1))
    }

    private fun key(code: Int, down: Boolean, repeat: Int, canceled: Boolean) {
        if (code == SiriConfig.CONTROL_CENTER) {
            if (down && repeat == 0) controlCenter()
            return
        }
        val t = now()
        val downTime = if (down && repeat == 0) t.also { downTimes[code] = it } else downTimes[code] ?: t
        if (!down) downTimes.remove(code)
        var flags = KeyEvent.FLAG_FROM_SYSTEM
        if (canceled) flags = flags or KeyEvent.FLAG_CANCELED
        if (repeat == 1) flags = flags or KeyEvent.FLAG_LONG_PRESS
        val source = when (code) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER -> InputDevice.SOURCE_DPAD or InputDevice.SOURCE_KEYBOARD
            else -> InputDevice.SOURCE_KEYBOARD
        }
        val event = KeyEvent(
            downTime, t, if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, code, repeat, 0,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags, source
        )
        val ok = ShellEnv.inject(event)
        if (ok) keysSent++
        if (debug) println("key $code ${if (down) "down" else "up"} r$repeat${if (canceled) " canceled" else ""}${if (ok) "" else " NOT INJECTED"}")
    }

    /**
     * Neon Tokyo's Control Center. A held Home on the TV's remote reaches it through the overlay
     * service's key filter, but injected keys skip that filter, so the bridge asks for it directly
     * (shell holds DUMP, which guards the broadcast). With the overlays off: quick settings.
     */
    private fun controlCenter() = Thread {
        // `am` takes a moment; keys keep flowing meanwhile
        val services = runCatching {
            android.provider.Settings.Secure.getString(
                ShellEnv.context.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        }.getOrNull().orEmpty()
        val sent = services.contains("${VoiceRelay.packageName}/") && runCatching {
            Runtime.getRuntime().exec(
                arrayOf("am", "broadcast", "-a", "com.neontokyo.tv.OVERLAY", "--es", "show", "control", "-p", VoiceRelay.packageName)
            ).waitFor() == 0
        }.getOrDefault(false)
        if (debug) println("control center: ${if (sent) "opened" else "overlays off, quick settings instead"}")
        if (!sent) handler.post {
            key(KeyEvent.KEYCODE_SETTINGS, true, 0, false)
            key(KeyEvent.KEYCODE_SETTINGS, false, 0, false)
        }
    }.start()

    /** Off when on, on when off, like the TCL remote's power button. */
    private fun power() {
        val pm = ShellEnv.context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val code = if (pm.isInteractive) KeyEvent.KEYCODE_POWER else KeyEvent.KEYCODE_WAKEUP
        if (debug) println("power: screen was ${if (pm.isInteractive) "on" else "off"}")
        key(code, true, 0, false)
        key(code, false, 0, false)
    }

    private fun release() {
        downTimes.keys.toList().forEach { key(it, false, 0, true) }
    }
}
