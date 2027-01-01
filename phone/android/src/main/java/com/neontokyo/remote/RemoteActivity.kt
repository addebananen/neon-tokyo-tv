package com.neontokyo.remote

import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * The remote: the TV's own page (web/remote, served by the box), in a window of its own. A phone that isn't paired finds the TV by its name and types the TV's code.
 */
open class RemoteActivity : Activity() {
    private lateinit var box: Box
    private lateinit var frame: FrameLayout
    private var web: WebView? = null
    private val work = Executors.newSingleThreadExecutor()
    private var shownAt = ""
    private var asked = 0
    protected var picked: ValueCallback<Array<Uri>>? = null

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        box = Box(this)
        frame = FrameLayout(this).apply { setBackgroundColor(NIGHT) }
        setContentView(frame)
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            frame.setOnApplyWindowInsetsListener { v, i ->
                val b = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom); WindowInsets.CONSUMED
            }
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(NOTIFY) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(NOTIFY), 7)
        if (!elsewhere()) take(intent)
    }

    /** Whether another screen of ours takes this over at once. */
    protected open fun elsewhere() = false

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); take(intent) }

    override fun onResume() { super.onResume(); web?.onResume(); CardService.follow(this); if (this !is CardRemote) stayAwake() }

    /** Once, when the phone is paired: may the card be there also when the phone has slept for hours? Android asks it in its own words. */
    private fun stayAwake() {
        if (!box.paired || !box.card || box.askedBattery) return
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(NOTIFY) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        box.askedBattery = true
        if (getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) return
        @SuppressLint("BatteryLife")
        val ask = Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
        frame.postDelayed({ if (!isDestroyed && hasWindowFocus()) runCatching { startActivity(ask) } else box.askedBattery = false }, 4_000)
    }
    override fun onPause() { web?.onPause(); super.onPause() }
    override fun onDestroy() { web?.destroy(); web = null; work.shutdown(); super.onDestroy() }

    private fun take(i: Intent) {
        val joined = i.data?.takeIf { i.action == Intent.ACTION_VIEW && it.scheme == "neonremote" }
        if (joined != null) {
            val h = joined.getQueryParameter("h").orEmpty(); val k = joined.getQueryParameter("k").orEmpty()
            // (another TV than the one it knows is asked about: any page could carry such a link)
            if (HOST.matches(h) && KEY.matches(k)) { if (!box.paired || box.key == k) join(h, k) else change(h, k) }
            return
        }
        if (i.action == Intent.ACTION_SEND) { send(i.getStringExtra(Intent.EXTRA_TEXT).orEmpty()); return }
        val open = i.getStringExtra("open")
        if (!box.paired) { look(); return }
        // (already up: the page is told what to show, and isn't loaded again)
        web?.takeIf { shownAt == box.at && it.visibility == View.VISIBLE }?.let { it.evaluateJavascript("window.neonOpen&&neonOpen(${quoted(open ?: "")})", null); return }
        // (the box proves itself first, some 50 ms at home: the page's address holds the phone's key)
        val turn = ++asked
        frame.postDelayed({ if (asked == turn && web?.parent == null && frame.childCount == 0) say("One moment", "Looking for ${box.name}.", null) }, 700)
        work.execute {
            val now = box.find()
            runOnUiThread { if (!isDestroyed && asked == turn) { asked++; if (now != null) page(box.page(open)) else away() } }
        }
    }

    private fun join(h: String, k: String) {
        box.at = h; box.key = k; box.named = ""
        page(box.page())
        CardService.follow(this)
    }

    private fun change(h: String, k: String) {
        android.app.AlertDialog.Builder(this).setTitle("Another TV?").setMessage("This phone follows ${box.name}. Follow the TV at ${h.substringBefore(':')} instead?")
            .setPositiveButton("Change") { _, _ -> join(h, k) }.setNegativeButton("Keep") { _, _ -> take(Intent()) }.show()
    }

    private fun send(text: String) {
        val link = Regex("https?://\\S+").find(text)?.value ?: text.trim()
        if (!box.paired) { look(); return }
        if (link.isEmpty()) { finish(); return }
        work.execute {
            box.find()
            val ok = box.send(link)
            runOnUiThread { Toast.makeText(this, if (ok) "On its way to ${box.name}" else "${box.name} didn’t answer", Toast.LENGTH_SHORT).show(); finish() }
        }
    }

    // ── The page ──

    @SuppressLint("SetJavaScriptEnabled")
    private fun page(url: String) {
        shownAt = Uri.parse(url).let { "${it.host}:${it.port}" }
        val w = web ?: WebView(this).also { v ->
            v.setBackgroundColor(NIGHT)
            v.alpha = 0f
            v.settings.javaScriptEnabled = true
            v.settings.domStorageEnabled = true
            v.settings.mediaPlaybackRequiresUserGesture = false
            v.settings.textZoom = 100
            v.isVerticalScrollBarEnabled = false
            v.overScrollMode = View.OVER_SCROLL_NEVER
            v.addJavascriptInterface(Hands(), "neonApp")
            v.webViewClient = Client()
            v.webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(view: WebView, done: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                    picked?.onReceiveValue(null); picked = done
                    return runCatching { startActivityForResult(p.createIntent().putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.mode == FileChooserParams.MODE_OPEN_MULTIPLE), 8) }.onFailure { picked = null }.isSuccess
                }
            }
            web = v
        }
        if (w.parent == null) { frame.removeAllViews(); frame.addView(w, FrameLayout.LayoutParams(-1, -1)) }
        // (only the part after # differs: the page would not be loaded again)
        if (w.url?.substringBefore('#') == url.substringBefore('#')) w.loadUrl("about:blank")
        w.loadUrl(url)
    }

    @Deprecated("the plain Activity's own way")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        if (code != 8) return
        val many = data?.clipData?.let { c -> Array(c.itemCount) { c.getItemAt(it).uri } }
        picked?.onReceiveValue(if (result == RESULT_OK) many ?: data?.data?.let { arrayOf(it) } else null)
        picked = null
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest): Boolean {
            // (the room's page is the box's too, on a port of its own; everything else is the browser's)
            if (r.url.host == shownAt.substringBefore(':') || r.url.host?.endsWith(".local") == true) return false
            if (r.url.scheme == "https" || r.url.scheme == "http") runCatching { startActivity(Intent(Intent.ACTION_VIEW, r.url)) }
            return true
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, again: Boolean) { keep(url) }
        override fun onPageFinished(view: WebView, url: String) { keep(url) }
        // (its first picture is the page, never the empty grey before it)
        override fun onPageCommitVisible(view: WebView, url: String) { if (url != "about:blank") view.animate().alpha(1f).setDuration(180).start() }

        override fun onReceivedError(view: WebView, r: WebResourceRequest, e: WebResourceError) {
            if (r.isForMainFrame && r.url.host == shownAt.substringBefore(':')) { shownAt = ""; away() }
        }
    }

    /** The page paired by itself (the code from the TV): its key is in its address. */
    private fun keep(url: String) {
        val u = Uri.parse(url)
        if (u.host == null || "${u.host}:${u.port}" != shownAt) return
        val k = Regex("(?:^|&)k=([^&]+)").find(u.encodedFragment.orEmpty())?.groupValues?.get(1)?.let(Uri::decode) ?: return
        // (a guest's key is for tonight and its card would never come: only a phone of the house)
        if (!KEY.matches(k) || k.startsWith("g.") || k == box.key && box.at == shownAt) return
        box.key = k; box.at = shownAt
        CardService.follow(this)
    }

    /** What the page may ask of the phone. Called on the page's own thread. */
    private inner class Hands {
        /** What was copied on the phone, for the TV. Never over a locked phone: it may be a password. */
        @JavascriptInterface fun paste(): String {
            if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) { runOnUiThread { getSystemService(KeyguardManager::class.java).let { if (Build.VERSION.SDK_INT >= 26) it.requestDismissKeyguard(this@RemoteActivity, null) } }; return "" }
            return runCatching { getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this@RemoteActivity)?.toString()?.take(500) }.getOrNull().orEmpty()
        }

        @JavascriptInterface fun copy(text: String) { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Neon Tokyo", text.take(2000))) }
        @JavascriptInterface fun card(): Boolean = box.card
        @JavascriptInterface fun setCard(on: Boolean) { box.card = on; runOnUiThread { CardService.follow(this@RemoteActivity) } }
    }

    private fun quoted(s: String) = org.json.JSONObject.quote(s)

    @Deprecated("the plain Activity's own way")
    override fun onBackPressed() {
        val w = web
        if (w == null || w.parent == null) { @Suppress("DEPRECATION") super.onBackPressed(); return }
        // (an open sheet on the page closes first; then the phone goes on to what it did before)
        w.evaluateJavascript("!!(window.neonBack&&neonBack())") { if (it != "true") moveTaskToBack(true) }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        // (the phone's volume keys are the TV's while the remote is up)
        val up = when (e.keyCode) { KeyEvent.KEYCODE_VOLUME_UP -> "volup"; KeyEvent.KEYCODE_VOLUME_DOWN -> "voldown"; else -> return super.dispatchKeyEvent(e) }
        if (web?.parent == null || !box.paired) return super.dispatchKeyEvent(e)
        if (e.action == KeyEvent.ACTION_DOWN) web?.evaluateJavascript("window.neonKey&&neonKey('$up')", null)
        return true
    }

    // ── Before there is a page ──

    private fun look() {
        say("Looking for your TV", "The phone and the TV need the same Wi-Fi.", null)
        work.execute {
            val at = Box.look()
            runOnUiThread { if (isDestroyed) return@runOnUiThread; if (at != null) page("http://$at/#app=android") else ask() }
        }
    }

    private fun ask() = say("Where is the TV?", "On the TV: Settings, Phone. Scan the code there with the camera, or type the address it shows.", "192.168.1.20") { typed ->
        val h = typed.trim().removePrefix("http://").substringBefore('/').let { if (':' in it) it else "$it:8765" }
        if (HOST.matches(h)) page("http://$h/#app=android")
    }

    private fun away() = say("Can’t reach ${box.name}", "It may be off, or the phone is on another Wi-Fi.", null, if (box.paired) "Try again" to { take(Intent()) } else "Look again" to { look() })

    private fun say(title: String, words: String, hint: String?, button: Pair<String, () -> Unit>? = null, go: ((String) -> Unit)? = null) {
        val d = resources.displayMetrics.density
        fun dp(n: Int) = (n * d).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(32), 0, dp(32), dp(40)) }
        col.addView(TextView(this).apply { text = title; setTextColor(Color.WHITE); textSize = 24f; gravity = Gravity.CENTER })
        col.addView(TextView(this).apply { text = words; setTextColor(0xB3FFFFFF.toInt()); textSize = 16f; gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(24)) })
        if (hint != null && go != null) col.addView(EditText(this).apply {
            this.hint = hint; setTextColor(Color.WHITE); setHintTextColor(0x66FFFFFF); textSize = 20f; gravity = Gravity.CENTER
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI; imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { v, _, _ -> go(v.text.toString()); true }
        }, LinearLayout.LayoutParams(-1, -2))
        button?.let { (label, f) -> col.addView(Button(this).apply { text = label; isAllCaps = false; setOnClickListener { f() } }) }
        frame.removeAllViews(); frame.addView(col, FrameLayout.LayoutParams(-1, -1))
    }

    private companion object {
        const val NIGHT = 0xFF050B1E.toInt()
        const val NOTIFY = "android.permission.POST_NOTIFICATIONS"
        val HOST = Regex("[A-Za-z0-9.-]{1,80}:\\d{2,5}")
        val KEY = Regex("[A-Za-z0-9_.-]{6,80}")
    }
}

/**
 * The same, as the lock screen's card opens it: over the lock, as Apple's does, on the pad or on the
 * keyboard. Only from the card, and only until the phone is laid down: a remote left open would
 * otherwise lie over the lock screen, and the card under it.
 */
class CardRemote : RemoteActivity() {
    // (an unlocked phone has no need of it: the remote itself, where it was)
    override fun elsewhere(): Boolean {
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return false
        startActivity(Intent(this, RemoteActivity::class.java).putExtra("open", intent.getStringExtra("open")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        return true
    }

    // (not while a picture is being picked for the TV)
    override fun onStop() { super.onStop(); if (!isChangingConfigurations && picked == null) finish() }
}
