package com.lumera.app.siri

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * A line protocol on 127.0.0.1:[PORT] between the bridge (shell user) and Neon Tokyo's settings
 * page (the app), which cannot share files or binder calls without help.
 *
 *   status                 -> one line of JSON
 *   pair | forget | stop   -> ok
 *   voice                  -> the microphone of the current Siri press, `f <hex>` lines, then `end`
 *   config k=v k=v ...     -> ok
 *   play <script>          -> ok (simulation only: a pretend remote, see [SiriBridge.play])
 *   key <code>             -> ok (a key pressed into whatever app is in front: the phone remote's
 *                             arrows on Neon Tokyo OS, where Android 12 has no accessibility arrows;
 *                             answered only for the app the bridge belongs to)
 *
 * Only the TV itself can reach it, and outside simulation and `key` from Neon's own app nothing it
 * accepts presses keys.
 */
object SiriStatusServer {
    const val PORT = 47391

    fun start(bridge: SiriBridge): Boolean {
        val server = runCatching { ServerSocket(PORT, 4, InetAddress.getByName("127.0.0.1")) }.getOrNull()
            ?: return false
        thread(name = "siri-status", isDaemon = true) {
            var wait = 0L
            while (true) {
                val socket = runCatching { server.accept() }.getOrNull()
                if (socket == null) {
                    // Neon Tokyo OS: a socket that keeps failing (closed, or out of file handles)
                    // gave a loop that spun a whole core for as long as it lasted
                    if (!com.lumera.app.os.NeonOs.active) continue
                    if (server.isClosed) break
                    wait = (wait * 2).coerceIn(100L, 5_000L)
                    Thread.sleep(wait)
                    continue
                }
                wait = 0L
                thread(isDaemon = true) { serve(bridge, socket) }
            }
        }
        return true
    }

    private fun serve(bridge: SiriBridge, socket: Socket) = runCatching {
        socket.soTimeout = 30_000
        socket.use { s ->
            val reader = s.getInputStream().bufferedReader()
            val writer = s.getOutputStream().bufferedWriter()
            while (true) {
                val line = reader.readLine()?.trim() ?: break
                val reply = when (val cmd = line.substringBefore(' ')) {
                    "status" -> status(bridge)
                    "pair" -> { bridge.pair(); "ok" }
                    "voice" -> {
                        VoiceRelay.stream { writer.write(it); writer.newLine(); writer.flush() }
                        continue
                    }
                    "forget" -> { bridge.forget(); "ok" }
                    "stop" -> { bridge.stop(); "ok" }
                    "play" -> if (bridge.play(line.removePrefix(cmd).trim())) "ok" else "error not in simulation"
                    "key" -> {
                        val code = line.removePrefix(cmd).trim().toIntOrNull()
                        when {
                            code == null || code !in ALLOWED_KEYS -> "error key not allowed"
                            !fromOwnApp(s) -> "error not Neon"
                            press(code) -> "ok"
                            else -> "error not injected"
                        }.also { println("key $code from the phone: $it") }
                    }
                    // OK held on the phone's pad (Neon Tokyo OS): the one key that may be held
                    "hold" -> {
                        val code = line.removePrefix(cmd).trim().toIntOrNull()
                        when {
                            code != KeyEvent.KEYCODE_DPAD_CENTER -> "error key not allowed"
                            !fromOwnApp(s) -> "error not Neon"
                            hold(code) -> "ok"
                            else -> "error not injected"
                        }.also { println("hold $code from the phone: $it") }
                    }
                    // The phone's keyboard into an app with no text field (Neon Tokyo OS):
                    // `type <deletes> <enter 0|1> <letters, + for space>`, letters and digits only,
                    // from Neon's own app only; what was typed is never written out
                    "type" -> {
                        val parts = line.removePrefix(cmd).trim().split(' ', limit = 3)
                        val deletes = parts.getOrNull(0)?.toIntOrNull()
                        val enter = parts.getOrNull(1) == "1"
                        val text = parts.getOrNull(2).orEmpty().replace('+', ' ')
                        when {
                            deletes == null || deletes !in 0..64 || parts.getOrNull(1) !in setOf("0", "1") -> "error not allowed"
                            text.length > 64 || !text.all(::typable) -> "error not allowed"
                            !fromOwnApp(s) -> "error not Neon"
                            typeLine(deletes, text, enter) -> "ok"
                            else -> "error not injected"
                        }.also { println("type from the phone (${text.length} letters, $deletes deletes${if (enter) ", Enter" else ""}): $it") }
                    }
                    "config" -> {
                        val pairs = line.removePrefix(cmd).trim().split(' ')
                            .mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
                            .toMap()
                        bridge.configure(pairs)
                        "ok"
                    }
                    else -> "error unknown command"
                }
                writer.write(reply)
                writer.newLine()
                writer.flush()
            }
        }
    }

    /**
     * What the phone remote presses: arrows, OK, Back, Home, menu, the media keys and Wake (a
     * phone's press or link turns a sleeping box on, as a remote's power button does). Letters
     * come only through `type`, from the phone's keyboard sheet.
     */
    private val ALLOWED_KEYS = setOf(
        KeyEvent.KEYCODE_WAKEUP,
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND
    )

    private fun press(code: Int): Boolean {
        val t = SystemClock.uptimeMillis()
        val source = if (code in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER) InputDevice.SOURCE_DPAD or InputDevice.SOURCE_KEYBOARD else InputDevice.SOURCE_KEYBOARD
        fun event(action: Int) = KeyEvent(t, SystemClock.uptimeMillis(), action, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM, source)
        return ShellEnv.inject(event(KeyEvent.ACTION_DOWN)) && ShellEnv.inject(event(KeyEvent.ACTION_UP))
    }

    /** What `type` may press: letters, digits and space, as a keyboard's own keys. */
    private fun typable(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == ' '

    /** Deletes, then the letters as a virtual keyboard sends them (Shift for capitals), then Enter. */
    private fun typeLine(deletes: Int, text: String, enter: Boolean): Boolean {
        repeat(deletes) { if (!press(KeyEvent.KEYCODE_DEL)) return false }
        if (text.isNotEmpty()) {
            val events = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray()) ?: return false
            for (e in events) {
                val t = SystemClock.uptimeMillis()
                if (!ShellEnv.inject(KeyEvent(t, t, e.action, e.keyCode, 0, e.metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD))) return false
            }
        }
        return !enter || press(KeyEvent.KEYCODE_ENTER)
    }

    /** A held key: down, a long press after 0.65 s (as a remote's held button repeats), then up. */
    private fun hold(code: Int): Boolean {
        val t = SystemClock.uptimeMillis()
        val source = InputDevice.SOURCE_DPAD or InputDevice.SOURCE_KEYBOARD
        fun event(action: Int, repeat: Int, flags: Int) =
            KeyEvent(t, SystemClock.uptimeMillis(), action, code, repeat, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM or flags, source)
        if (!ShellEnv.inject(event(KeyEvent.ACTION_DOWN, 0, 0))) return false
        Thread.sleep(650)
        ShellEnv.inject(event(KeyEvent.ACTION_DOWN, 1, KeyEvent.FLAG_LONG_PRESS))
        Thread.sleep(80)
        return ShellEnv.inject(event(KeyEvent.ACTION_UP, 0, 0))
    }

    /** The app's own uid, the only one whose `key` lines are pressed. */
    private val ownUid: Int by lazy {
        runCatching { ShellEnv.systemContext.packageManager.getApplicationInfo(VoiceRelay.packageName, 0).uid }.getOrDefault(-1)
    }

    /**
     * Whether the other end of [s] is Neon's own app: the kernel's socket table names the uid of
     * the connection whose local end is the caller's port and whose far end is this server. Any
     * other app on the box (or a table that can't be read) is refused.
     */
    private fun fromOwnApp(s: Socket): Boolean {
        val own = ownUid.takeIf { it >= 0 } ?: return false
        val callerPort = s.port
        val uid = listOf("/proc/net/tcp6", "/proc/net/tcp").firstNotNullOfOrNull { table ->
            runCatching {
                java.io.File(table).readLines().drop(1).firstNotNullOfOrNull { row ->
                    val f = row.trim().split(Regex("\\s+"))
                    if (f.size < 8) return@firstNotNullOfOrNull null
                    val local = f[1].substringAfterLast(':').toInt(16)
                    val remote = f[2].substringAfterLast(':').toInt(16)
                    if (local == callerPort && remote == PORT) f[7].toIntOrNull() else null
                }
            }.getOrNull()
        }
        return uid == own
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun status(b: SiriBridge): String =
        """{"version":${SiriBridge.VERSION},"state":"${esc(b.linkState)}","connected":${b.connected},""" +
            """"remote":"${esc(b.remoteName)}","battery":${b.battery},"keys":${b.keysSent},""" +
            """"problem":"${esc(b.problem)}","config":${b.config.toJson()}}"""
}
