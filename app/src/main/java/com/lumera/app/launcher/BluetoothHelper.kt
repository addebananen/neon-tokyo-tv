package com.lumera.app.launcher

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.util.Log

/**
 * The hand that presses Connect. Android 13 and later only let the system connect a Bluetooth
 * device, and the TV's own Bluetooth page is the system: Neon Tokyo opens it, and the hand finds
 * the device there and presses Connect on its page, then goes home again. The Control Center
 * sends it the same way to press Disconnect (back to the TV's speakers) or to join a Wi-Fi
 * network, and then it goes Back to the app beneath instead.
 *
 * Pressing on another app's page takes an accessibility service. The overlay service, which the
 * TV keeps on once it was switched on under Accessibility, lends its hand while it runs, so no
 * computer is needed. Without it, this service is the hand: Neon Tokyo turns it on for a press
 * (the TV allows that once WRITE_SECURE_SETTINGS was granted over ADB) and it turns itself off
 * when done, so it costs the TV nothing the rest of the time.
 */
class BluetoothHelper : AccessibilityService() {
    private val hand = SettingsHand(this) { if (SettingsHand.pending == null) disableSelf() }

    override fun onServiceConnected() {
        instance = this
        // Left on by a run that ended halfway: it only lives for a press
        if (SettingsHand.pending == null) disableSelf() else hand.begin()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (SettingsHand.pending != null) hand.step()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        hand.stop()
        super.onDestroy()
    }

    /** What the hand is asked to do on the TV's settings page. Output picks where the TV's own sound goes. */
    enum class Task { Connect, Disconnect, Wifi, Output }

    companion object {
        private const val WORK_MS = 15_000L

        @Volatile
        private var instance: BluetoothHelper? = null

        /** The overlay service's hand, while it runs: it needs no turning on. */
        @Volatile
        internal var lent: SettingsHand? = null

        /** The TV lets Neon Tokyo turn the helper on by itself: WRITE_SECURE_SETTINGS was granted over ADB. */
        fun canTurnOn(context: Context): Boolean =
            context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

        /** A hand is there to press, with or without a computer having been used. */
        fun available(context: Context): Boolean = lent != null || canTurnOn(context)

        /**
         * Asks for [task] to be done on [name]'s row, just before the TV's Bluetooth or Wi-Fi page
         * opens. False when no hand can press, and the press is left to the remote. [back]
         * leaves the page with Back when done, to the app beneath, rather than going Home. [then]
         * runs in place of leaving once the job is done, to carry on with a next one.
         */
        fun request(context: Context, name: String, task: Task = Task.Connect, back: Boolean = false, then: (() -> Unit)? = null): Boolean {
            val job = SettingsHand.Request(name, SystemClock.uptimeMillis() + WORK_MS, task, back, then)
            lent?.let { overlay ->
                SettingsHand.pending = job
                overlay.begin()
                return true
            }
            if (!canTurnOn(context)) return false
            SettingsHand.pending = job
            if (instance == null && !turnOn(context)) {
                SettingsHand.pending = null
                return false
            }
            instance?.hand?.begin()
            return true
        }

        /**
         * The TV's Bluetooth page. Some TVs (the TCL on Android TV 14) don't answer Android's
         * standard link to it, so their settings app is searched for its accessories page, and
         * failing that the settings open at the top and the hand finds its way from there.
         */
        fun settingsIntent(context: Context): Intent {
            val pm = context.packageManager
            val standard = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            val answers = pm.resolveActivity(standard, 0)?.activityInfo
            if (answers != null && answers.exported && answers.permission == null) return standard
            val top = Intent(Settings.ACTION_SETTINGS)
            val settingsApp = top.resolveActivity(pm)?.packageName
            val pages = listOfNotNull(settingsApp, "com.android.tv.settings").distinct().flatMap { pkg ->
                runCatching {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES).activities.orEmpty().toList()
                }.getOrDefault(emptyList())
            }.filter { it.exported && it.permission == null }
            val page = BT_PAGES.firstNotNullOfOrNull { pattern ->
                pages.firstOrNull { pattern.containsMatchIn(it.name) && !NOT_THE_LIST.containsMatchIn(it.name) }
            }
            return page?.let { Intent().setClassName(it.packageName, it.name) } ?: top
        }

        /** The accessories page's class names on TV settings apps, best first. */
        private val BT_PAGES = listOf(
            Regex("""\.accessories\.AccessoriesActivity$"""),
            Regex("""ConnectedDevices\w*Activity$""", RegexOption.IGNORE_CASE),
            Regex("""Accessor\w*Activity$""", RegexOption.IGNORE_CASE),
            Regex("""Bluetooth\w*Settings\w*Activity$""", RegexOption.IGNORE_CASE)
        )
        private val NOT_THE_LIST = Regex("Pair|Picker|Rename|Unpair|Add|Forget|Detail|Remove", RegexOption.IGNORE_CASE)

        fun cancel() {
            SettingsHand.pending = null
            SettingsHand.ended = null
            SettingsHand.leaving = false
            lent?.idle()
            instance?.hand?.idle()
        }

        private fun turnOn(context: Context): Boolean =
            runCatching {
                val resolver = context.contentResolver
                val me = ComponentName(context, BluetoothHelper::class.java).flattenToString()
                val list = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                    .split(':').filter { it.isNotBlank() }
                if (list.none { it.equals(me, ignoreCase = true) }) {
                    Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (list + me).joinToString(":"))
                }
                Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            }.isSuccess
    }
}

/**
 * The pressing itself, for whichever accessibility service lends it: it reads the settings page
 * in front and presses through to the job's end. [onIdle] runs when nothing is left to do.
 */
internal class SettingsHand(private val svc: AccessibilityService, private val onIdle: () -> Unit) {
    private val handler = Handler(Looper.getMainLooper())

    internal class Request(val name: String, val until: Long, val task: BluetoothHelper.Task, val back: Boolean, val then: (() -> Unit)? = null) {
        var opened = false
        var openedAt = 0L
        var settingsApp: String? = null
        /** Rows pressed on the way to the Bluetooth list. */
        var steps = 0
        /** When Connect or Disconnect was pressed on the device's page: the hand stays until the TV is done. */
        var pressedAt = 0L
        /** The hand's last press: the next waits for the page to answer it. */
        var clickedAt = 0L
        /** The TV's "are you sure" after Disconnect was answered, once. */
        var confirmed = false
    }

    /**
     * A job was just set: look now, and keep looking a few times a second until it is done. The
     * TV's lists fill in after the page shows and don't always say so, so waiting on the page's
     * own events alone could miss the row; the job gives up by itself at its time.
     */
    fun begin() {
        handler.removeCallbacksAndMessages(null)
        val job = pending ?: return
        val look = object : Runnable {
            override fun run() {
                if (pending !== job) return
                step()
                if (pending === job) handler.postDelayed(this, LOOK_MS)
            }
        }
        handler.post(look)
    }

    fun stop() = handler.removeCallbacksAndMessages(null)

    fun idle() {
        if (pending == null) onIdle()
    }

    fun step() {
        val job = pending ?: return idle()
        val now = SystemClock.uptimeMillis()
        if (job.pressedAt > 0L) return settle(job, now)
        if (now > job.until) return finish(job, done = false)
        // A press a moment ago: its page is still coming
        if (now - job.clickedAt < CLICK_GAP_MS) return
        val root = svc.rootInActiveWindow ?: return
        // Neon Tokyo's own screens show the same names (the Bluetooth list): never press there
        if (root.packageName == svc.packageName) return
        if (job.task == BluetoothHelper.Task.Output) return output(job, root)
        val bluetooth = job.task != BluetoothHelper.Task.Wifi
        // The device's page already in front, opened by a press on the remote: carry on from there
        if (bluetooth && !job.opened && row(root, job.name) != null &&
            (find(root) { it in CONNECT } != null || find(root) { it in DISCONNECT } != null) && find(root) { it in DEVICE_PAGE } != null
        ) {
            job.opened = true
            job.openedAt = now
            job.settingsApp = root.packageName?.toString()
        }
        when (job.task) {
            BluetoothHelper.Task.Connect -> {
                // The device's own page: Connect, or already connected
                if (job.opened) {
                    if (find(root) { it in DISCONNECT } != null) return finish(job, done = true)
                    find(root) { it in CONNECT }?.let { button ->
                        if (click(button)) press(job, now)
                    }
                    return
                }
            }
            BluetoothHelper.Task.Disconnect -> {
                if (job.opened) {
                    find(root) { it in DISCONNECT }?.let { button ->
                        if (click(button)) press(job, now)
                        return
                    }
                    // Not connected after all
                    if (find(root) { it in CONNECT } != null) finish(job, done = true)
                    return
                }
            }
            // Handled by output() above, before any of this
            BluetoothHelper.Task.Output -> return
            BluetoothHelper.Task.Wifi -> {
                if (job.opened) {
                    // A network it has never joined asks for its password: that is for the remote
                    if (findNode(root) { it.isEditable } != null) return leave(job)
                    find(root) { it in WIFI_CONNECT }?.let { button ->
                        if (click(button)) finish(job, done = true)
                        return
                    }
                    // A known network is joined by the press on its row alone
                    if (SystemClock.uptimeMillis() - job.openedAt > WIFI_SETTLE_MS) finish(job, done = true)
                    else handler.postDelayed({ if (pending === job) step() }, 400L)
                    return
                }
            }
        }
        // The list: open this one
        // A network is its exact name: "Home" must not open "Home 5G"
        val row = row(root, job.name, loose = bluetooth)
        if (row == null) {
            // Settings opened at the top, on a TV without a direct link: on to its Bluetooth list
            if (job.task != BluetoothHelper.Task.Wifi && job.steps < MAX_STEPS) {
                find(root) { it in TO_BLUETOOTH }?.let { way ->
                    if (click(way)) {
                        job.steps++
                        job.settingsApp = root.packageName?.toString()
                    }
                }
            }
            return
        }
        if (click(row)) {
            // The settings app this job opened, to know when Back has left it
            job.settingsApp = root.packageName?.toString()
            job.opened = true
            job.openedAt = SystemClock.uptimeMillis()
            if (job.task == BluetoothHelper.Task.Wifi) handler.postDelayed({ if (pending === job) step() }, 400L)
        }
    }

    /**
     * The TV's sound output: on the page that lists the outputs (the speakers and the HDMI sound
     * system side by side) the wanted one is pressed; on the way there, the rows that lead to it.
     * A switch is never pressed, so the eARC toggle and the like stay as they are.
     */
    private fun output(job: Request, root: AccessibilityNodeInfo) {
        val speakers = job.name == SoundOutputs.SPEAKERS
        val mine = choice(root, if (speakers) SPEAKER_CHOICE else HDMI_CHOICE)
        val other = choice(root, if (speakers) HDMI_CHOICE else SPEAKER_CHOICE)
        if (mine != null && other != null) {
            job.settingsApp = root.packageName?.toString()
            if (click(mine)) {
                job.opened = true
                Log.i(TAG, "Picked ${job.name} as the TV's sound output")
                finish(job, done = true)
            }
            return
        }
        if (job.steps >= OUTPUT_STEPS) return
        TO_OUTPUT.firstNotNullOfOrNull { way -> find(root) { it == way || it.startsWith("$way ") || it.startsWith("$way:") } }?.let { way ->
            if (click(way)) {
                job.steps++
                job.settingsApp = root.packageName?.toString()
            }
        }
    }

    /** A row whose text names one of [words] (a word alone or followed by more), never a switch. */
    private fun choice(root: AccessibilityNodeInfo, words: List<String>): AccessibilityNodeInfo? = findNode(root) { node ->
        val text = (node.text ?: node.contentDescription)?.toString()?.let(::plain) ?: return@findNode false
        if (node.className?.contains("Switch") == true || hasSwitch(node.parent)) return@findNode false
        words.any { w -> text == w || text.startsWith("$w ") || text.startsWith("$w(") || text.startsWith("$w,") || text.startsWith("$w/") }
    }

    /** The row holds an on/off switch: pressing it would flip a setting, not pick an output. */
    private fun hasSwitch(row: AccessibilityNodeInfo?): Boolean {
        row ?: return false
        for (i in 0 until row.childCount) {
            val child = row.getChild(i) ?: continue
            if (child.className?.contains("Switch") == true) return true
        }
        return false
    }

    private fun find(node: AccessibilityNodeInfo?, match: (String) -> Boolean): AccessibilityNodeInfo? = findNode(node) {
        val text = (it.text ?: it.contentDescription)?.toString()?.let(::plain)
        text != null && match(text)
    }

    /**
     * The device's row: its name as the TV writes it, or failing that a row that starts with it
     * ("AirPods Pro" written "AirPods Pro – Connected" on some TVs).
     */
    private fun row(root: AccessibilityNodeInfo, name: String, loose: Boolean = true): AccessibilityNodeInfo? {
        val want = plain(name)
        if (want.isEmpty()) return null
        return find(root) { it == want } ?: if (!loose) null else find(root) { it.startsWith("$want ") || it.startsWith("$want,") }
    }

    /**
     * After the press: the hand stays on the device's page until the TV says it is connected (or
     * let go), so going home doesn't cut the TV off halfway, then leaves.
     */
    private fun settle(job: Request, now: Long) {
        val waited = now - job.pressedAt
        val root = svc.rootInActiveWindow
        val page = root?.packageName?.toString()
        val done = when {
            // The remote already took the page away: nothing to leave
            page != null && job.settingsApp != null && page != job.settingsApp -> true
            root == null -> false
            job.task == BluetoothHelper.Task.Connect -> find(root) { it in DISCONNECT } != null
            else -> find(root) { it in CONNECT } != null
        }
        // Some TVs ask once more before they let a device go
        if (job.task == BluetoothHelper.Task.Disconnect && !done && root != null && !job.confirmed && now - job.clickedAt > CLICK_GAP_MS) {
            job.confirmed = true
            find(root) { it in CONFIRM }?.let { click(it) }
        }
        if (done || waited > SETTLE_MS) finish(job, done = true)
    }

    private fun press(job: Request, now: Long) {
        job.pressedAt = now
        Log.i(TAG, "Pressed ${job.task} for ${job.name}")
    }

    private fun findNode(node: AccessibilityNodeInfo?, depth: Int = 0, match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        node ?: return null
        if (depth > 40) return null
        if (node.isVisibleToUser && match(node)) return node
        for (i in 0 until node.childCount) findNode(node.getChild(i), depth + 1, match)?.let { return it }
        return null
    }

    /** Presses the node, or the row it sits in when the text itself can't be pressed. */
    private fun click(node: AccessibilityNodeInfo): Boolean {
        var at: AccessibilityNodeInfo? = node
        while (at != null) {
            if (at.isClickable && at.isEnabled) {
                pending?.clickedAt = SystemClock.uptimeMillis()
                return at.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            at = at.parent
        }
        return false
    }

    private fun finish(job: Request, done: Boolean) {
        if (pending === job) pending = null
        handler.removeCallbacksAndMessages(null)
        if (!done) {
            // The page never showed the device: the remote takes over there
            Log.i(TAG, "Gave up on ${job.task} for ${job.name}: the page never showed it")
            tell(false)
            idle()
            return
        }
        // On to the next job (the sound output after a Bluetooth device let go), from this page
        job.then?.let { next ->
            handler.postDelayed({ next() }, LEAVE_AFTER_MS)
            return
        }
        // Wi-Fi and a device found already connected leave at once; after a press the TV had its moment in settle
        handler.postDelayed({
            val app = svc.rootInActiveWindow?.packageName?.toString()
            // Only away from the settings page the hand worked on, never from what the remote opened since
            if (job.settingsApp != null && app != null && app != job.settingsApp) { tell(true); return@postDelayed idle() }
            if (job.back) backOut(job, BACK_TRIES) else {
                svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                tell(true)
                idle()
            }
        }, LEAVE_AFTER_MS)
    }

    /** Back out of the settings app, to the film or app the Control Center was opened over. */
    private fun backOut(job: Request, tries: Int) {
        val app = svc.rootInActiveWindow?.packageName?.toString()
        if (tries <= 0 || app == null || app != job.settingsApp) {
            leaving = false
            // (another job came while this one left: its own end is the one to tell of)
            if (pending == null) tell(true)
            return idle()
        }
        leaving = true
        svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        handler.postDelayed({ backOut(job, tries - 1) }, BACK_GAP_MS)
    }

    /** Left on the page for the remote, as when a password is asked. */
    private fun leave(job: Request) {
        if (pending === job) pending = null
        tell(false)
        idle()
    }

    /** Whoever sent the hand hears how it went, once, when the settings page is out of the way. */
    private fun tell(done: Boolean) {
        val told = ended ?: return
        ended = null
        TELL.post { told(done) }
    }

    companion object {
        private const val TAG = "SettingsHand"
        /** Apart from the hand's own handler, which a next job empties. */
        private val TELL = Handler(Looper.getMainLooper())
        /** How often the hand looks at the page while it works. */
        private const val LOOK_MS = 350L
        /** The longest the hand waits on the device's page for the TV to finish connecting. */
        private const val SETTLE_MS = 9_000L
        private const val LEAVE_AFTER_MS = 600L
        private const val CLICK_GAP_MS = 900L
        private const val BACK_GAP_MS = 450L
        private const val BACK_TRIES = 5
        private const val WIFI_SETTLE_MS = 3_000L

        /** The TV's words for Connect and Disconnect, in English and Swedish. */
        private val CONNECT = setOf("connect", "anslut", "koppla", "koppla till")
        private val DISCONNECT = setOf("disconnect", "koppla från", "koppla bort")
        private val CONFIRM = setOf("ok", "yes", "ja", "disconnect", "koppla från")
        /** What only a device's own page shows, beside Connect: so its title isn't taken for a row of the list. */
        private val DEVICE_PAGE = setOf("forget", "glöm", "unpair", "ta bort parkoppling", "rename", "byt namn", "byt namn på enheten")

        /** Lower case, one kind of apostrophe and single spaces: the TV and Android write a name a little differently. */
        internal fun plain(text: String): String =
            text.trim().lowercase().replace('\u2019', '\'').replace('\u2018', '\'').replace(Regex("\\s+"), " ")
        private const val MAX_STEPS = 2
        /** The rows that lead from the top of TV settings to its Bluetooth list ("Bluetooth" alone can be the on/off switch). */
        private val TO_BLUETOOTH = setOf(
            "remotes & accessories", "remotes and accessories", "accessories",
            "fjärrkontroller och tillbehör", "fjärrkontroller & tillbehör", "tillbehör"
        )
        private const val OUTPUT_STEPS = 3

        /**
         * The rows that lead from the top of TV settings, or its sound page, to the list of sound
         * outputs, most particular first (English and Swedish, as Google TV and TCL write them).
         */
        private val TO_OUTPUT = listOf(
            "audio output", "sound output", "audio out", "ljudutgång", "ljudutgångar", "ljud ut",
            "speakers", "speaker", "högtalare", "tv speaker settings", "högtalarinställningar",
            "display & sound", "display and sound", "skärm och ljud", "skärm & ljud", "bild och ljud",
            "sound", "ljud"
        )

        /** How the outputs' list names the TV's speakers, and the sound system on HDMI. */
        private val SPEAKER_CHOICE = listOf(
            "tv speaker", "tv speakers", "tv-högtalare", "tv-högtalarna", "tv högtalare", "tv:ns högtalare",
            "internal speaker", "internal speakers", "built-in speaker", "built-in speakers", "inbyggd högtalare", "inbyggda högtalare"
        )
        private val HDMI_CHOICE = listOf(
            "hdmi arc", "hdmi earc", "hdmi arc/earc", "hdmi-arc", "hdmi-earc", "arc", "earc", "arc/earc", "e-arc",
            "external audio system", "external speaker", "external speakers", "audio system", "sound system", "receiver", "soundbar",
            "externt ljudsystem", "extern högtalare", "externa högtalare", "ljudsystem", "förstärkare"
        )
        private val WIFI_CONNECT = setOf("connect", "anslut", "connect to network", "anslut till nätverket", "anslut till nätverk")

        /**
         * Neon Tokyo OS: told once the job is over and its page gone (true), or left to the remote
         * (false). The Control Center stays up over the hand's work and shows it on the row pressed.
         */
        @Volatile
        internal var ended: ((Boolean) -> Unit)? = null

        /** The hand is pressing Back out of the settings: those presses are its own, not the remote's. */
        @Volatile
        internal var leaving = false

        /** The one job at a time, whichever service presses it. */
        @Volatile
        internal var pending: Request? = null
    }
}
