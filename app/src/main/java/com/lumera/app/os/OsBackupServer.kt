package com.lumera.app.os

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.lumera.app.BuildConfig
import com.lumera.app.remote_input.AvatarServerManager
import com.lumera.app.remote_input.DisconnectBanner
import com.lumera.app.remote_input.NetworkUtils
import com.lumera.app.remote_input.ServerInfo
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.BindException

/**
 * Neon Tokyo OS: the page a phone opens from Settings › System › Back up & restore (a QR code on
 * the TV): the box's settings downloaded as one file ([OsBackup]), or a file sent back to restore
 * them. Only on the home network, behind a fresh random path, and only while the sheet is open.
 */
class OsBackupServer(
    port: Int,
    private val context: Context,
    private val token: String,
    private val onEvent: (Event) -> Unit
) : NanoHTTPD(port) {

    sealed class Event {
        object Saved : Event()
        data class Restored(val count: Int) : Event()
    }

    private val main = Handler(Looper.getMainLooper())

    override fun serve(session: IHTTPSession): Response {
        if (session.uri == "/ping") return DisconnectBanner.pingResponse()
        val path = session.uri.trimEnd('/')
        if (path == "/$token/backup" && session.method == Method.GET) {
            val body = OsBackup.export(context, BuildConfig.VERSION_NAME).toString(2)
            main.post { onEvent(Event.Saved) }
            return newFixedLengthResponse(Response.Status.OK, "application/json", body).apply {
                addHeader("Content-Disposition", "attachment; filename=\"${OsBackup.fileName()}\"")
            }
        }
        if (path != "/$token") return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
        return when (session.method) {
            Method.GET -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page())
            Method.POST -> restore(session)
            else -> newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "")
        }
    }

    private fun restore(session: IHTTPSession): Response {
        val answer = JSONObject()
        try {
            session.parseBody(HashMap())
            val text = session.parms["data"].orEmpty()
            val result = OsBackup.restore(context, text)
            if (result.problem != null) answer.put("ok", false).put("error", result.problem)
            else {
                answer.put("ok", true).put("said", osTv("Restored ${result.restored} settings. The box starts again in a moment."))
                main.post { onEvent(Event.Restored(result.restored)) }
            }
        } catch (e: Exception) {
            answer.put("ok", false).put("error", osTv("The box could not read that file"))
        }
        return newFixedLengthResponse(Response.Status.OK, "application/json", answer.toString())
    }

    private fun page(): String = """
<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Neon Tokyo OS backup</title>
<style>
  :root { --night:#050a1a; --text:#eef3ff; --dim:#9fb0d6; --cyan:#7fd8ff; }
  * { box-sizing:border-box; margin:0; padding:0; }
  body { min-height:100vh; background:radial-gradient(120% 80% at 50% 0%, #10224a 0%, var(--night) 62%); color:var(--text);
         font-family:-apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; display:flex; flex-direction:column; align-items:center; gap:16px; padding:28px 16px; }
  h1 { font-size:26px; font-weight:700; letter-spacing:.3px; }
  .lead { color:var(--dim); font-size:14px; max-width:420px; text-align:center; line-height:1.45; }
  .card { width:100%; max-width:420px; background:rgba(10,20,48,.72); border:1px solid rgba(160,190,255,.18); border-radius:20px; padding:22px; }
  h2 { font-size:18px; margin-bottom:6px; }
  .sub { color:var(--dim); font-size:14px; line-height:1.45; }
  a.go, button.go { display:block; width:100%; margin-top:16px; padding:14px; border:0; border-radius:26px; font-size:16px; font-weight:700;
         text-align:center; text-decoration:none; color:#08122a; background:#f4f7ff; }
  button.go:disabled { opacity:.6; }
  input[type=file] { margin-top:14px; width:100%; color:var(--dim); font-size:14px; }
  .msg { margin-top:12px; font-size:14px; min-height:20px; text-align:center; }
  .msg.bad { color:#ff9fb8; } .msg.good { color:var(--cyan); }
</style></head>
<body>
  <h1>Neon Tokyo OS</h1>
  <p class="lead">This box's settings as one file: looks, Home, clock faces, sounds, games and accessibility. Passwords and service links are never in it.</p>
  <div class="card">
    <h2>Back up</h2>
    <p class="sub">Keeps the file on this phone.</p>
    <a class="go" href="#" id="save">Download backup</a>
  </div>
  <div class="card">
    <h2>Restore</h2>
    <p class="sub">Puts a backup's settings back on the box. It starts again after.</p>
    <input type="file" id="file" accept=".json,application/json">
    <button class="go" id="restore">Restore on the box</button>
    <div class="msg" id="msg"></div>
  </div>
<script>
  document.getElementById('save').href = location.pathname.replace(/\/$/, '') + '/backup';
  document.getElementById('restore').addEventListener('click', async function () {
    var go = this, msg = document.getElementById('msg'), f = document.getElementById('file').files[0];
    msg.className = 'msg';
    if (!f) { msg.className = 'msg bad'; msg.textContent = 'Choose a backup file first'; return; }
    go.disabled = true; msg.textContent = 'Sending…';
    try {
      var body = new URLSearchParams();
      body.set('data', await f.text());
      var res = await fetch(location.pathname, { method: 'POST', body: body });
      var out = await res.json();
      msg.className = 'msg ' + (out.ok ? 'good' : 'bad');
      msg.textContent = out.ok ? out.said : (out.error || 'That did not work');
    } catch (err) {
      msg.className = 'msg bad'; msg.textContent = 'Lost the box. Is the phone on the same Wi-Fi?';
    }
    go.disabled = false;
  });
</script>
${DisconnectBanner.htmlSnippet}
</body></html>
""".trimIndent()

    /** Runs one backup server on the first free port from 8101, behind a fresh random path. */
    class Manager {
        @Volatile private var server: OsBackupServer? = null

        // Set once the page is gone, so a server that finishes starting after that stops right away
        @Volatile private var closed = false

        suspend fun start(context: Context, onEvent: (Event) -> Unit): ServerInfo? {
            closed = false
            return serve(context, onEvent)
        }

        private suspend fun serve(context: Context, onEvent: (Event) -> Unit): ServerInfo? = withContext(Dispatchers.IO) {
            val ip = NetworkUtils.getLocalIpAddress() ?: return@withContext null
            val token = AvatarServerManager.newToken()
            for (port in 8101..8109) {
                try {
                    val s = OsBackupServer(port, context.applicationContext, token, onEvent)
                    s.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                    server = s
                    if (closed) {
                        stop()
                        return@withContext null
                    }
                    return@withContext ServerInfo(ip, port, "/$token")
                } catch (e: BindException) {
                    continue
                } catch (e: Exception) {
                    continue
                }
            }
            null
        }

        fun stop() {
            closed = true
            server?.stop()
            server = null
        }
    }
}
