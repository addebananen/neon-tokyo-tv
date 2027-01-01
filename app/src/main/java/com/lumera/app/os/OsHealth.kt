package com.lumera.app.os

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.StrictMode
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.core.content.ContextCompat
import com.lumera.app.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS's health journal: what went wrong on the box, kept on the box, so a crash, a
 * freeze or a memory squeeze that happened while nobody was looking can be read afterwards
 * (`adb pull /sdcard/Android/data/com.neontokyo.os/files/health/`, or the day-1 scripts).
 *
 * - a crash, written whole before the process goes;
 * - why the process last ended (Android's own record: an ANR with the main thread's stack, a
 *   native crash, killed for memory);
 * - a freeze: the main thread not answering for [STALL_MS] (a TV shows it as a stuck picture
 *   and keys that do nothing), with where it stood;
 * - memory pressure from the system, and the image caches let go then ([OsMemory]).
 *
 * For the CI only (`setprop debug.neon.health 1` before the app starts): StrictMode on (disk,
 * network and slow calls on the main thread; leaked closables, receivers and activities), and a
 * probe the test asks for numbers with (`am broadcast -a com.neontokyo.os.HEALTH --es do sample`):
 * memory, threads, open files, activities kept alive after they were destroyed.
 *
 * OS app only; the Google TV app never runs any of it. Nothing here runs on the main thread but
 * the StrictMode switch and a one-line post the watchdog times.
 */
object OsHealth {
    private const val TAG = "NeonHealth"
    private const val STRICT_TAG = "NeonStrict"
    const val ACTION = "com.neontokyo.os.HEALTH"
    private const val PREFS = "neon_os_health"
    private const val SEEN_EXIT = "seen_exit_at"
    /** A main thread that hasn't answered for this long is a freeze someone at the TV sees. */
    private const val STALL_MS = 1_500L
    /** The emulator draws in software and stalls for seconds by itself: only its long ones count. */
    private const val STALL_MS_EMULATOR = 5_000L
    private const val TICK_MS = 1_000L
    private const val CALM_ANSWER_MS = 100L
    /** No answer for this long (it is asked every second) is a main that is busy now. */
    private const val CALM_SILENCE_MS = 2_000L
    private const val JOURNAL_MAX = 256 * 1024
    private const val MAX_STALLS = 40
    private const val MAX_STRICT_KINDS = 300
    private const val MAX_DUMPS = 4
    private const val MAX_FAULT_KINDS = 200
    private val OWN = listOf("com.lumera.", "io.github.jqssun.", "fi.iki.elonen.")
    /** Native calls a thread sits in while it has nothing to do (see [idle]). */
    private val IDLE_WAITS = setOf("nativePollOnce", "poll", "recvfromBytes", "accept", "socketAccept", "socketRead0", "epollWait", "waitForMessage")

    @Volatile private var started = false

    /** Since when every watchdog ask has been answered within [CALM_ANSWER_MS] (uptime ms; 0: the last was slow, or none yet). */
    @Volatile private var calmSince = 0L

    /**
     * How long the main thread has answered each of the watchdog's asks (one a second) within
     * [CALM_ANSWER_MS]: what the glass waits for before it uploads the film's depth (the speed
     * critic, round 12: trace_00 asked for it 6.8 s into a main frozen by Home's first draws).
     * [Long.MAX_VALUE] where the watchdog does not run (not the OS), so nothing waits on it.
     */
    fun mainCalmMs(): Long {
        if (!started) return Long.MAX_VALUE
        val since = calmSince
        val now = SystemClock.uptimeMillis()
        // (a main frozen right now answers nothing, so [calmSince] still tells of before it froze)
        return if (since == 0L || now - answeredAt > CALM_SILENCE_MS) 0L else now - since
    }

    /** When main last answered the watchdog (uptime ms). */
    @Volatile private var answeredAt = 0L
    @Volatile private var dir: File? = null
    private lateinit var app: Application
    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "neon-health").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }
    private val main = Handler(Looper.getMainLooper())
    private val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    /** Activities alive, and when the destroyed ones were destroyed (0 while alive). */
    private val activities = WeakHashMap<Activity, Long>()

    /** Activities stopped (behind another screen or app), under the [activities] lock. */
    private val stopped = WeakHashMap<Activity, Boolean>()
    private val strict = ConcurrentHashMap<String, AtomicInteger>()
    private val strictTotal = AtomicInteger()
    private val stallKinds = ConcurrentHashMap<String, AtomicInteger>()
    private val stalls = AtomicInteger()

    /** True in the CI's health pass (debug.neon.health=1). */
    @Volatile var testing = false
        private set

    /** Only the presses are timed and told of (debug.neon.health "answers"): nothing else is on that would slow them. */
    @Volatile var timing = false
        private set

    /** The CI's health pass asks the glass to relight the film at this size (debug.neon.tidescale). */
    @Volatile var tideScaleTest: Float? = null
        private set

    /** The CI's health pass makes the next glass slow to set up (`--es do slowglass`), once. */
    private val slowGlass = java.util.concurrent.atomic.AtomicLong(0L)
    fun slowGlassMs(): Long = if (testing) slowGlass.getAndSet(0L) else 0L

    /**
     * How much longer than on the box a wait may last: Android's own multiplier for hardware far
     * slower than a device, which the CI sets on its emulators (drawn on the CPU, a frame can take
     * seconds there). 1 on every real device.
     */
    @Volatile var patience = 1
        private set

    /** When an activity of the OS last came to the front (uptime ms): someone is at the TV. */
    @Volatile var lastActiveAt = 0L
        private set

    /** Home has been on the screen in this process (the module's boot guard reads its mark). */
    @Volatile private var homeMarked = false

    fun start(application: Application) {
        if (!NeonOs.active || started) return
        // Only the app's own process (not ACRA's report sender, which starts after a crash)
        if (Build.VERSION.SDK_INT >= 28 && Application.getProcessName() != application.packageName) return
        started = true
        app = application
        lastActiveAt = SystemClock.uptimeMillis()
        crashes()
        track()
        application.registerComponentCallbacks(trim)
        if (NeonOs.box) OsMemory.onLow { main.post { finishBehind() } }
        io.execute {
            dir = runCatching { File(app.getExternalFilesDir(null) ?: app.filesDir, "health").apply { mkdirs() } }.getOrNull()
            write("start pid ${android.os.Process.myPid()} ${processName()}")
            if (Build.VERSION.SDK_INT >= 30) runCatching { exits() }.onFailure { Log.w(TAG, "exit reasons: ${it.message}") }
            if (emulator()) patience = prop("ro.hw_timeout_multiplier").toIntOrNull()?.coerceIn(1, 10) ?: 1
            testing = prop("debug.neon.health") == "1"
            timing = prop("debug.neon.health") == "answers"
            if (timing) probe()
            if (testing) {
                tideScaleTest = prop("debug.neon.tidescale").toFloatOrNull()?.takeIf { it > 0f && it < 1f }
                tideScaleTest?.let { Log.i(TAG, "the glass relights the film at $it of the screen") }
                Log.i(TAG, "health pass: StrictMode and the probe are on")
                main.post { strictMode() }
                probe()
            }
            watchdog(if (emulator()) STALL_MS_EMULATOR else STALL_MS)
        }
    }

    // --- the journal ---------------------------------------------------------------------------

    private fun journal(): File? = dir ?: runCatching { File(app.filesDir, "health").apply { mkdirs() } }.getOrNull()

    private fun line(text: String): String =
        "${stamp(Date())} v${BuildConfig.VERSION_NAME} $text\n"

    private fun stamp(d: Date): String = synchronized(time) { time.format(d) }

    /** On the health thread: appends [text], keeping the file small (one older file kept). */
    private fun write(text: String) {
        val d = journal() ?: return
        runCatching {
            val f = File(d, "journal.txt")
            if (f.length() > JOURNAL_MAX) f.renameTo(File(d, "journal.1.txt"))
            f.appendText(line(text))
        }
    }

    private fun note(text: String) {
        Log.w(TAG, text)
        io.execute { write(text) }
    }

    /** A press the box took too long to answer (OsAnswer): the first forty of a session. */
    fun lateAnswer(text: String) {
        if (started && lateAnswers.incrementAndGet() <= 40) note(text)
    }

    private val lateAnswers = AtomicInteger()

    private val focusMisses = HashSet<String>()

    /** A focus asked of something that isn't on the screen (OsFocus): where from, once each. */
    fun focusMissed(e: Throwable) {
        val from = e.stackTrace.firstOrNull { it.className.startsWith("com.lumera.app.") && !it.className.endsWith(".OsFocus") }?.toString() ?: "?"
        if (synchronized(focusMisses) { focusMisses.size < 40 && focusMisses.add(from) }) note("focus asked of what isn't on the screen, at $from")
    }

    // --- crashes and how the process last ended ------------------------------------------------

    /**
     * For the OS's long-lived scopes (the overlay service, the Control Center, Home's Bluetooth,
     * the handoff mailbox): an exception escaping one of their coroutines goes to the journal
     * and the log instead of taking the whole OS process down, and with it Home and the film
     * playing. The Google TV app keeps Android's way (empty context: it crashes as before). The
     * CI's health pass counts each one as a failure, so none is hidden.
     */
    fun guard(where: String): CoroutineContext =
        if (!NeonOs.active) EmptyCoroutineContext
        else CoroutineExceptionHandler { _, e ->
            caught(where, e)
        }

    /** An exception that was lived through on the box; the CI's health pass counts each as a failure. */
    fun caught(where: String, e: Throwable) {
        // (the pass's own, thrown to see that the box lives on)
        if (testing && e.message == OsSurvive.TEST) Log.i(TAG, "lived through the test's exception in $where")
        else {
            // (its whole trace the first times, then only how many: one that keeps coming back
            // would write the journal full and push its own beginning out)
            val times = faultKinds.getOrPut("$where ${e.javaClass.name} ${e.stackTrace.firstOrNull()}".take(300)) { AtomicInteger() }.incrementAndGet()
            if (faultKinds.size > MAX_FAULT_KINDS) faultKinds.clear()
            if (times <= 3) note("CAUGHT in $where (the OS kept running)\n" + Log.getStackTraceString(e).take(6_000))
            else if (times == 10 || times == 100 || times % 1_000 == 0) note("CAUGHT in $where (the OS kept running): $times times now, ${e.javaClass.simpleName}")
        }
    }

    private val faultKinds = ConcurrentHashMap<String, AtomicInteger>()

    /** The process's faults lived through in the last minute, under its own lock (see OsSurvive.again). */
    private val faults = ArrayDeque<Long>()

    /**
     * Work a screen waits for behind it (lists read as root, a folder scanned, pictures fetched).
     * An exception in a coroutine the screen itself launched ends all of Compose's drawing, and
     * the process with it; on the box it costs this work's result alone ([otherwise]).
     */
    suspend fun <T> behind(where: String, otherwise: T, work: suspend kotlinx.coroutines.CoroutineScope.() -> T): T =
        try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO, work)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!NeonOs.box) throw e
            caught(where, e)
            otherwise
        }

    private fun crashes() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        val mainThread = Looper.getMainLooper().thread
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            // (the box: only that thread's or coroutine's work is lost, see OsSurvive; counted by
            // the CI's health pass like every other exception caught)
            if (NeonOs.box && OsSurvive.keeps(thread === mainThread, thread is android.os.HandlerThread, OsSurvive.ends(Thread.currentThread().stackTrace), e) &&
                synchronized(faults) { OsSurvive.again(faults, SystemClock.uptimeMillis(), e, OsSurvive.LOOPING) }
            ) {
                runCatching { caught("thread ${thread.name}", e) }
                return@setDefaultUncaughtExceptionHandler
            }
            // Written here and now: the process is about to go
            runCatching {
                val d = journal()
                if (d != null) File(d, "journal.txt").appendText(line("CRASH in ${thread.name}\n" + Log.getStackTraceString(e).take(12_000)))
            }
            if (before != null) before.uncaughtException(thread, e) else {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }

    @androidx.annotation.RequiresApi(30)
    private fun exits() {
        val am = app.getSystemService(ActivityManager::class.java) ?: return
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = prefs.getLong(SEEN_EXIT, 0L)
        val list = am.getHistoricalProcessExitReasons(null, 0, 24).filter { it.timestamp > seen }.sortedBy { it.timestamp }
        var newest = seen
        for (info in list) {
            newest = maxOf(newest, info.timestamp)
            val why = reason(info.reason) ?: continue
            val sb = StringBuilder("EXIT $why ${info.processName} at ${stamp(Date(info.timestamp))}")
            sb.append(" pss ${info.pss / 1024} MB rss ${info.rss / 1024} MB importance ${info.importance}")
            info.description?.takeIf { it.isNotBlank() }?.let { sb.append(" (").append(it.take(300)).append(')') }
            if (info.reason == ApplicationExitInfo.REASON_ANR) {
                runCatching { info.traceInputStream?.bufferedReader()?.use { r -> sb.append('\n').append(mainThreadOf(r.readText())) } }
            }
            note(sb.toString())
        }
        if (newest != seen) prefs.edit().putLong(SEEN_EXIT, newest).apply()
    }

    /** The ends worth knowing about; null for the ordinary ones (closed, updated, restarted on purpose). */
    private fun reason(r: Int): String? = when (r) {
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE_CRASH"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCES"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INIT_FAILURE"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        else -> null
    }

    /** The "main" thread's block of an ANR trace (up to 60 lines). */
    private fun mainThreadOf(trace: String): String {
        val start = trace.indexOf("\n\"main\"")
        if (start < 0) return trace.take(4_000)
        return trace.substring(start + 1).lineSequence().take(60).joinToString("\n")
    }

    // --- freezes ---------------------------------------------------------------------------------

    private fun watchdog(limit: Long) {
        val power = app.getSystemService(PowerManager::class.java)
        kotlin.concurrent.thread(name = "neon-watchdog", isDaemon = true, priority = Thread.MAX_PRIORITY - 1) {
            while (true) {
                try {
                    if (power != null && !power.isInteractive) { Thread.sleep(5_000); continue }
                    val answered = booleanArrayOf(false)
                    val askedAt = SystemClock.uptimeMillis()
                    main.post {
                        synchronized(answered) { answered[0] = true }
                        answeredAt = SystemClock.uptimeMillis()
                        if (answeredAt - askedAt <= CALM_ANSWER_MS) { if (calmSince == 0L) calmSince = askedAt } else calmSince = 0L
                    }
                    Thread.sleep(TICK_MS)
                    if (synchronized(answered) { answered[0] }) continue
                    val ranBefore = mainRan()
                    val ranFrom = SystemClock.uptimeMillis()
                    var stack: Array<StackTraceElement>? = null
                    var besides: List<String> = emptyList()
                    while (!synchronized(answered) { answered[0] }) {
                        val waited = SystemClock.uptimeMillis() - askedAt
                        if (stack == null && waited >= limit) {
                            // (all taken while the main thread is still stuck: after it, the threads
                            // it waited on have moved on too)
                            stack = Looper.getMainLooper().thread.stackTrace
                            if (testing && SystemClock.uptimeMillis() >= quietUntil) {
                                besides = others()
                                fullDump()
                            }
                        }
                        if (waited > 120_000L) break
                        Thread.sleep(50)
                    }
                    if (SystemClock.uptimeMillis() < quietUntil) continue
                    stack?.let { st -> stalled(SystemClock.uptimeMillis() - askedAt, st, besides, ranSaid(ranBefore, mainRan(), SystemClock.uptimeMillis() - ranFrom)) }
                } catch (e: InterruptedException) {
                    return@thread
                } catch (e: Throwable) {
                    Log.w(TAG, "watchdog: ${e.message}")
                    runCatching { Thread.sleep(5_000) }
                }
            }
        }
    }

    /** The main thread's time on a core and in the queue for one so far (ns), or null. */
    private fun mainRan(): LongArray? = runCatching {
        File("/proc/self/task/${android.os.Process.myPid()}/schedstat").readText().trim().split(' ').let { longArrayOf(it[0].toLong(), it[1].toLong()) }
    }.getOrNull()

    /**
     * What the main thread did in a freeze's last [ms]: busy itself, in the queue for a core, or
     * waiting for something else. One look at its stack can't tell those apart (run 764: Compose's
     * own drawing at the 5 s mark, while the emulator's GL held every core).
     */
    internal fun ranSaid(before: LongArray?, after: LongArray?, ms: Long): String {
        if (before == null || after == null || ms <= 0) return ""
        fun part(i: Int) = ((after[i] - before[i]) / 10_000 / ms).coerceIn(0, 100)
        return " (on a core ${part(0)} % of it, in the queue for one ${part(1)} %)"
    }

    private fun stalled(ms: Long, stack: Array<StackTraceElement>, besides: List<String>, ran: String) {
        val kind = signature(stack, 3)
        val seen = stallKinds.getOrPut(kind) { AtomicInteger() }.incrementAndGet()
        if (stalls.incrementAndGet() > MAX_STALLS && seen > 1) return
        if (seen > 3 && seen % 10 != 0) return
        note("STALL $ms ms (seen $seen x)$ran main thread at:\n" + stack.take(28).joinToString("\n") { "    at $it" })
        // (one log line each: logcat cuts a message past 4 KB)
        besides.forEach { Log.w(TAG, it) }
    }

    /**
     * In the test only: the app's other busy threads at a freeze (the glass's GL thread, a
     * renderer, a lock holder), as the main thread's own stack often only shows it waiting.
     */
    private fun others(): List<String> {
        if (!testing) return emptyList()
        val main = Looper.getMainLooper().thread
        val me = Thread.currentThread()
        return runCatching {
            Thread.getAllStackTraces().entries
                .filter { (t, st) -> t !== main && t !== me && st.isNotEmpty() && t.state != Thread.State.WAITING && t.state != Thread.State.TIMED_WAITING && !idle(st[0]) }
                .take(12)
                .map { (t, st) -> "beside it: thread ${t.name} (${t.state})\n" + st.take(12).joinToString("\n") { "    at $it" } }
        }.getOrDefault(emptyList())
    }

    private val dumps = AtomicInteger()

    /**
     * In the test only, the first few freezes: Android's own dump of every thread, native ones
     * included (hwui's RenderThread, which a main thread stuck in nSyncAndDrawFrame waits on and
     * which Java can't see), written under /data/anr for the health pass to read.
     */
    private fun fullDump() {
        if (dumps.incrementAndGet() > MAX_DUMPS) return
        Log.w(TAG, "freeze: full thread dump asked of Android (SIGQUIT)")
        runCatching { android.os.Process.sendSignal(android.os.Process.myPid(), android.os.Process.SIGNAL_QUIT) }
    }

    /**
     * A thread that Java calls RUNNABLE but that only sits in a native wait: a looper with
     * nothing to do, a socket waiting for a client. Left out of [others] so the busy ones show.
     */
    private fun idle(top: StackTraceElement): Boolean = top.isNativeMethod && top.methodName in IDLE_WAITS

    /** The first [n] frames that are the app's own (else the first frames at all), as one key. */
    private fun signature(stack: Array<StackTraceElement>, n: Int): String {
        // (the app's own code, and the libraries built into it: AirPlay's receiver, the phone servers)
        val own = stack.filter { f -> OWN.any { f.className.startsWith(it) } }
        return (own.ifEmpty { stack.toList() }).take(n).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
    }

    // --- memory ----------------------------------------------------------------------------------

    private val trim = object : ComponentCallbacks2 {
        override fun onTrimMemory(level: Int) {
            OsMemory.trim(level)
            // (the ones that say the box itself is short; UI_HIDDEN and the cached-app levels are routine)
            if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE) {
                note("MEMORY trim level $level (${OsMemory.size()} caches trimmed)")
            }
        }

        override fun onConfigurationChanged(newConfig: Configuration) = Unit

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() {
            OsMemory.trim(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
            note("MEMORY low")
        }
    }

    // --- activities --------------------------------------------------------------------------------

    /**
     * The box ran low: the app's own screens left behind something else (the film app, YouTube),
     * never Home, are finished, so their views and pictures go. The app's process is the box's
     * Home and is never killed for memory, so the game or app in front would be instead; the
     * film app then starts warm, from its first page (the speed critic, round 11).
     */
    private fun finishBehind() {
        val behind = synchronized(activities) {
            stopped.keys.filter { activities[it] == 0L && it.javaClass.name != HOME && !it.isFinishing }
        }
        behind.forEach {
            val name = it.javaClass.simpleName
            Log.i(TAG, "the box ran low: $name finished behind")
            io.execute { write("MEMORY low: $name finished behind") }
            it.finish()
        }
    }

    private fun track() {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                synchronized(activities) { activities[activity] = 0L }
            }

            override fun onActivityResumed(activity: Activity) {
                lastActiveAt = SystemClock.uptimeMillis()
                OsWay.opened(activity)
                OsAnswer.frontIs(activity.javaClass.simpleName, activity.window?.decorView)
                if (!homeMarked && activity.javaClass.name == HOME) {
                    homeMarked = true
                    // The module's boot guard (service.sh): Home really came up on this boot, marked
                    // with the kernel's id for the boot (no clock to trust right after a boot)
                    io.execute {
                        runCatching {
                            File(app.filesDir, "home-ok").writeText(File("/proc/sys/kernel/random/boot_id").readText().trim())
                        }
                    }
                }
            }

            override fun onActivityDestroyed(activity: Activity) {
                synchronized(activities) { activities[activity] = SystemClock.uptimeMillis() }
            }

            override fun onActivityStarted(activity: Activity) {
                synchronized(activities) { stopped.remove(activity) }
            }

            override fun onActivityStopped(activity: Activity) {
                synchronized(activities) { stopped[activity] = true }
            }

            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        })
    }

    /** Activities destroyed more than 5 s ago that something still holds (call after a GC). */
    private fun leaked(): List<String> {
        val now = SystemClock.uptimeMillis()
        return synchronized(activities) {
            // (with how long ago it was destroyed: a screen held for a while only, by a timer or a
            // late callback, reads differently from one held for good)
            activities.entries.filter { it.value > 0L && now - it.value > 5_000L }
                .map { "${it.key.javaClass.simpleName} (destroyed ${(now - it.value) / 1000} s ago)" }
        }
    }

    // --- the CI's health pass -------------------------------------------------------------------

    private fun strictMode() {
        if (Build.VERSION.SDK_INT < 28) return
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads().detectDiskWrites().detectNetwork().detectCustomSlowCalls()
                .detectResourceMismatches().detectUnbufferedIo()
                .penaltyListener(io) { v -> violation("main", v) }
                .build()
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects().detectLeakedRegistrationObjects().detectActivityLeaks()
                .detectLeakedSqlLiteObjects().detectFileUriExposure()
                .penaltyListener(io) { v -> violation("vm", v) }
                .build()
        )
    }

    private fun violation(where: String, v: Throwable) {
        // (the test's own dumpsys gfxinfo / meminfo written to its pipe on the main thread: the
        // harness, not the app, run 544's six DiskWrites, the speed critic, round 11)
        if (v.stackTrace.any { it.className == "android.app.ActivityThread" && it.methodName.startsWith("handleDump") }) return
        strictTotal.incrementAndGet()
        // (a leaked file or closable is reported by its finalizer: where it was opened is the cause)
        val stack = (if (where == "vm") v.cause?.stackTrace?.takeIf { it.isNotEmpty() } else null) ?: v.stackTrace
        val kind = "$where ${v.javaClass.simpleName} " + signature(stack, 4)
        if (strict.size >= MAX_STRICT_KINDS && !strict.containsKey(kind)) return
        val n = strict.getOrPut(kind) { AtomicInteger() }.incrementAndGet()
        if (n == 1) {
            val frames = stack.dropWhile { !it.className.startsWith("com.lumera.") }.ifEmpty { stack.toList() }
            Log.w(STRICT_TAG, "$kind\n" + (v.message?.take(200)?.let { "  $it\n" } ?: "") + frames.take(24).joinToString("\n") { "    at $it" })
        }
    }

    private fun probe() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val label = intent.getStringExtra("label") ?: "now"
                when (intent.getStringExtra("do")) {
                    "sample" -> io.execute { sample(label) }
                    "strict" -> io.execute { strictSummary() }
                    // (how fast every press so far was answered; "from" starts the count again)
                    "answers" -> io.execute { (OsAnswer.summary() + OsWay.summary()).forEach { Log.i(TAG, "answers $label: $it") }; if (label == "from") OsAnswer.again() }
                    "heap" -> io.execute { heap() }
                    "slowglass" -> slowGlass.set(8_000L)
                    // (a light hub that doesn't answer: Home asks it every 15 s)
                    "hubaway" -> io.execute { com.lumera.app.launcher.HomeLights.linkForTest(app) }
                    "hubgone" -> io.execute { com.lumera.app.launcher.HomeLights.forget(app, com.lumera.app.launcher.LightHub.HomeAssistant) }
                    // (the Play key sent on to whatever holds the media session, as the phone's remote does)
                    "play" -> app.getSystemService(android.media.AudioManager::class.java)?.let { audio ->
                        for (press in listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) {
                            audio.dispatchMediaKeyEvent(android.view.KeyEvent(press, android.view.KeyEvent.KEYCODE_MEDIA_PLAY))
                        }
                    }
                    // (what nobody caught, on a thread and in coroutines: the process lives on)
                    "throw" -> {
                        kotlin.concurrent.thread(name = "neon-health-test") { error(OsSurvive.TEST) }
                        for (on in listOf(kotlinx.coroutines.Dispatchers.Main, kotlinx.coroutines.Dispatchers.IO)) {
                            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + on).launch { error(OsSurvive.TEST) }
                        }
                        // (a queue's thread goes on to the next message)
                        val lane = OsLane("neon-test-lane").apply { start() }
                        android.os.Handler(lane.looper).run {
                            post { error(OsSurvive.TEST) }
                            post { Log.i(TAG, "lived through the lane's exception, its next message ran"); lane.quit() }
                        }
                        // (and a focus asked of nothing on the screen: here it would end the process)
                        androidx.compose.ui.focus.FocusRequester().requestFocus()
                        Log.i(TAG, "lived through a focus asked of nothing")
                    }
                    // (the film app's warm start in the test: its screen finished in the running
                    // process, as Android's "don't keep activities" would; the shell's setting of
                    // it alone is only read as the system starts, run 544 found it brought HOT)
                    "finish" -> {
                        val name = intent.getStringExtra("screen")
                        val live = synchronized(activities) { activities.entries.filter { it.value == 0L }.map { it.key } }
                        live.filter { it.javaClass.name == name && !it.isFinishing }.forEach {
                            Log.i(TAG, "finishing $name for the test")
                            it.finish()
                        }
                    }
                }
            }
        }
        // (DUMP: only the shell and the system may ask, as for the overlay's test hooks)
        ContextCompat.registerReceiver(app, receiver, IntentFilter(ACTION), "android.permission.DUMP", main, ContextCompat.RECEIVER_EXPORTED)
    }

    /**
     * The whole heap to a file for the test to read who keeps a destroyed screen (it takes the
     * test's adb pull; deleted by the test). Every thread stands still while it is written, so the
     * watchdog lets that pause go rather than call it a freeze.
     */
    private fun heap() {
        val d = journal() ?: return
        val f = File(d, "heap.hprof")
        quietUntil = Long.MAX_VALUE
        try {
            repeat(2) { Runtime.getRuntime().gc(); System.runFinalization(); Thread.sleep(250) }
            android.os.Debug.dumpHprofData(f.path)
            Log.i(TAG, "heap written ${f.path} ${f.length()}")
        } catch (e: Throwable) {
            Log.w(TAG, "heap not written: ${e.message}")
        } finally {
            quietUntil = SystemClock.uptimeMillis() + 3_000L
        }
    }

    /** Until when a main thread that doesn't answer is not a freeze (a heap dump stops every thread). */
    @Volatile private var quietUntil = 0L

    /** One line of numbers after two full collections, then the leaks and the busiest threads. */
    private fun sample(label: String) {
        val rt = Runtime.getRuntime()
        repeat(2) { rt.gc(); System.runFinalization(); Thread.sleep(250) }
        val mi = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        val gfx = mi.getMemoryStat("summary.graphics")?.toIntOrNull() ?: -1
        val javaKb = (rt.totalMemory() - rt.freeMemory()) / 1024
        val nativeKb = Debug.getNativeHeapAllocatedSize() / 1024
        val tasks = File("/proc/self/task").listFiles().orEmpty()
        val fds = File("/proc/self/fd").list()?.size ?: -1
        val alive = synchronized(activities) { activities.values.count { it == 0L } }
        val leaks = leaked()
        Log.i(TAG, "sample $label pss=${mi.totalPss} java=$javaKb native=$nativeKb graphics=$gfx threads=${tasks.size} fds=$fds " +
            "activities=$alive leaked=${leaks.size} strict=${strict.size}/${strictTotal.get()} stalls=${stalls.get()}")
        if (leaks.isNotEmpty()) Log.w(TAG, "leaked $label: ${leaks.joinToString(",")}")
        // What the PSS is made of, so growth can be told apart (run 784: 31 MB, none of it Java or native)
        Log.i(TAG, "parts $label: " + mi.memoryStats.entries.filter { it.key.startsWith("summary.") }
            .joinToString(" ") { "${it.key.removePrefix("summary.")}=${it.value}" } + " shared=${mi.totalSharedClean + mi.totalSharedDirty}")
        // How fast it answers the remote, over every press so far
        OsAnswer.summary().forEach { Log.i(TAG, "answers $label: $it") }
        // Threads by name (numbers dropped): a name that keeps growing is a thread leak
        val names = tasks.mapNotNull { runCatching { File(it, "comm").readText().trim() }.getOrNull() }
            .groupingBy { it.replace(Regex("[-_ #]*\\d+$"), "").ifBlank { "?" } }.eachCount()
            .entries.sortedByDescending { it.value }.take(12)
        Log.i(TAG, "threads $label: " + names.joinToString(", ") { "${it.key}=${it.value}" })
        // Open files by kind, the same way
        val kinds = File("/proc/self/fd").list().orEmpty()
            .mapNotNull { runCatching { android.system.Os.readlink("/proc/self/fd/$it") }.getOrNull() }
            .groupingBy(::fileKind).eachCount().entries.sortedByDescending { it.value }.take(14)
        Log.i(TAG, "files $label: " + kinds.joinToString(", ") { "${it.key}=${it.value}" })
    }

    /** What an open file is, from its link in /proc: "socket", "eventfd", or where a real file lies. */
    private fun fileKind(link: String): String = when {
        !link.startsWith("/") -> link.substringAfter("anon_inode:").substringBefore(":").trim('[', ']')
        link.startsWith("/data/app/") -> "the app's own files"
        link.contains("/files/") || link.contains("/cache/") || link.contains("/databases/") ->
            link.substringAfter(app.packageName + "/").split("/").take(2).joinToString("/")
        else -> link.trimStart('/').split("/", ":").take(2).joinToString("/").replace(Regex("\\d+"), "").take(28)
    }

    private fun strictSummary() {
        Log.i(TAG, "strict ${strict.size} kinds, ${strictTotal.get()} in all")
        strict.entries.sortedByDescending { it.value.get() }.take(40).forEach { Log.i(TAG, "strict ${it.value.get()}x ${it.key}") }
        stallKinds.entries.sortedByDescending { it.value.get() }.take(20).forEach { Log.i(TAG, "stall ${it.value.get()}x ${it.key}") }
    }

    // --- small helpers --------------------------------------------------------------------------------

    private fun prop(name: String): String =
        runCatching { ProcessBuilder("getprop", name).start().inputStream.bufferedReader().use { it.readText().trim() } }.getOrDefault("")

    private fun emulator(): Boolean = Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish")

    private fun processName(): String = if (Build.VERSION.SDK_INT >= 28) Application.getProcessName() else ""

    private const val HOME = "com.lumera.app.launcher.NeonHomeActivity"
}

/**
 * The OS's own image caches, let go of when the box runs short of memory (Coil's cache trims
 * itself). Halved when the system says memory is getting low, emptied when it is critical, so a
 * film or a game in front keeps its memory and Neon is not the app Android kills for it. Home
 * hidden behind an app (UI_HIDDEN) keeps them: going back to Home must stay instant. OS app only.
 */
object OsMemory {
    private val caches = CopyOnWriteArrayList<LruCache<*, *>>()

    /** Puts [cache] on the list; returns it, so a cache's declaration can end in `.let(OsMemory::keep)`. */
    fun <T : LruCache<*, *>> keep(cache: T): T {
        if (NeonOs.active) caches += cache
        return cache
    }

    private val others = CopyOnWriteArrayList<() -> Unit>()

    /**
     * For a cache that isn't an LruCache (the full-screen pictures Home keeps for its next
     * return): [drop] lets go of what it can when the box runs low; it is made again when needed.
     */
    fun onLow(drop: () -> Unit) {
        if (NeonOs.active) others += drop
    }

    /** Takes [drop] off the list again (an owner that goes away before the process does). */
    fun forget(drop: () -> Unit) {
        others -= drop
    }

    fun size(): Int = caches.size + others.size

    internal fun trim(level: Int) {
        when {
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                caches.forEach { it.evictAll() }
                others.forEach { runCatching(it) }
            }
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW || level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE -> {
                caches.forEach { it.trimToSize(it.maxSize() / 2) }
                others.forEach { runCatching(it) }
            }
        }
    }
}
