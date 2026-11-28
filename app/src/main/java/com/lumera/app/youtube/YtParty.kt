package com.lumera.app.youtube

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.lumera.app.remote_input.NetworkUtils
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Party mode: friends scan a code on the TV and get a page on their phones where they see what is
 * playing, search YouTube and put songs in the queue, with their name on them. No app, no account:
 * the page lives on the TV itself, on the home network, behind a secret in the link.
 */
object YtParty {
    private const val TAG = "YtParty"
    private const val PORT = 8791

    data class Info(val url: String, val guests: Set<String>)

    private val _info = MutableStateFlow<Info?>(null)
    val info: StateFlow<Info?> = _info.asStateFlow()

    private var server: Server? = null
    private val guests = LinkedHashSet<String>()

    fun start(context: Context): Info? {
        _info.value?.let { return it }
        val ip = NetworkUtils.getLocalIpAddress() ?: return null
        val token = UUID.randomUUID().toString().take(8)
        val s = Server(context.applicationContext, token)
        return try {
            s.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
            server = s
            Info("http://$ip:$PORT/$token", emptySet()).also { _info.value = it }
        } catch (e: Exception) {
            Log.w(TAG, "Party server failed", e)
            null
        }
    }

    fun stop() {
        server?.stop()
        server = null
        guests.clear()
        _info.value = null
    }

    private fun joined(name: String) {
        if (name.isBlank() || !guests.add(name)) return
        _info.value = _info.value?.copy(guests = guests.toSet())
    }

    private class Server(private val context: Context, private val token: String) : NanoHTTPD(PORT) {
        private val main = Handler(Looper.getMainLooper())

        override fun serve(session: IHTTPSession): Response {
            val path = session.uri.trimEnd('/')
            if (!path.startsWith("/$token")) return text(Response.Status.NOT_FOUND, "Not found")
            val rest = path.removePrefix("/$token")
            return try {
                when {
                    rest.isEmpty() -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", PartyPage.html)
                    rest == "/state" -> json(state())
                    rest == "/search" -> json(search(session.parms["q"].orEmpty()))
                    rest == "/add" && session.method == Method.POST -> json(add(session))
                    rest == "/skip" && session.method == Method.POST -> { main.post { YtPlayback.next(context) }; json(JSONObject().put("ok", true)) }
                    else -> text(Response.Status.NOT_FOUND, "Not found")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Party request failed", e)
                json(JSONObject().put("ok", false))
            }
        }

        private fun state(): JSONObject {
            val s = YtPlayback.state.value
            val playing = YtPlayback.playerOrNull
            val o = JSONObject()
            s.video?.let { v ->
                o.put("now", song(v, s.title, s.channel).put("by", s.addedBy[v.id] ?: ""))
            }
            o.put("playing", runCatching { onMain { playing?.isPlaying == true } }.getOrDefault(false))
            val q = JSONArray()
            s.upNext.take(30).forEachIndexed { i, v ->
                q.put(song(v).put("by", s.addedBy[v.id] ?: "").put("mine", i < s.queued))
            }
            o.put("queue", q)
            return o
        }

        private fun search(query: String): JSONObject {
            val results = JSONArray()
            if (query.isNotBlank()) {
                val rows = runBlocking {
                    withTimeoutOrNull(12_000) { YtEngine.search("$query").firstOrNull() }
                }.orEmpty()
                rows.flatMap { it.items }.filter { it.playable }.distinctBy { it.id }.take(20).forEach { results.put(song(it)) }
            }
            return JSONObject().put("results", results)
        }

        private fun add(session: IHTTPSession): JSONObject {
            val files = HashMap<String, String>()
            session.parseBody(files)
            val p = session.parms
            val id = p["id"].orEmpty()
            if (!Regex("[A-Za-z0-9_-]{6,20}").matches(id)) return JSONObject().put("ok", false)
            val name = p["name"].orEmpty().trim().take(24)
            val v = YtVideo.bare(id, p["title"].orEmpty().take(200)).copy(
                channel = p["channel"].orEmpty().take(120),
                kind = YtVideo.Kind.Music
            )
            val next = p["next"] == "1"
            main.post {
                joined(name)
                YtPlayback.enqueue(context, v, next, name.ifEmpty { "Gäst" })
            }
            return JSONObject().put("ok", true)
        }

        private fun song(v: YtVideo, title: String = v.title, channel: String = v.channel) = JSONObject()
            .put("id", v.id)
            .put("title", title)
            .put("channel", channel)
            .put("thumb", "https://i.ytimg.com/vi/${v.id}/mqdefault.jpg")
            .put("duration", if (v.durationMs > 0) com.lumera.app.youtube.ui.formatDuration(v.durationMs) else "")

        private fun <T> onMain(block: () -> T): T {
            if (Looper.myLooper() == Looper.getMainLooper()) return block()
            val box = arrayOfNulls<Any?>(1)
            val latch = java.util.concurrent.CountDownLatch(1)
            main.post { box[0] = runCatching(block).getOrNull(); latch.countDown() }
            latch.await(2, java.util.concurrent.TimeUnit.SECONDS)
            @Suppress("UNCHECKED_CAST")
            return box[0] as T
        }

        private fun json(o: JSONObject) = newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", o.toString())
            .apply { addHeader("Cache-Control", "no-store") }
        private fun text(status: Response.Status, body: String) = newFixedLengthResponse(status, MIME_PLAINTEXT, body)
    }
}

/** The page the guests' phones get: neon, one hand, works in any phone browser. */
private object PartyPage {
    val html = """
<!DOCTYPE html>
<html lang="sv"><head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta name="theme-color" content="#0d0721">
<title>Neon Tokyo · Party</title>
<style>
:root{--night:#0d0721;--panel:#160a2e;--text:#f6eaff;--muted:#b9a6d6;--mag:#ff3d9a;--cyan:#3ef0ff;--sun:#ffc46b}
*{box-sizing:border-box;margin:0;-webkit-tap-highlight-color:transparent}
body{background:radial-gradient(120% 60% at 50% 0%,#2a0f4f 0%,var(--night) 60%);color:var(--text);font:16px/1.4 system-ui,-apple-system,Segoe UI,Roboto,sans-serif;min-height:100vh;padding:20px 16px 120px}
h1{font-style:italic;font-weight:700;font-size:28px;letter-spacing:.5px;text-shadow:0 0 18px rgba(255,61,154,.7)}
.eyebrow{color:var(--cyan);letter-spacing:5px;font-size:12px;text-shadow:0 0 10px rgba(62,240,255,.6)}
.now{margin:18px 0;display:flex;gap:14px;align-items:center;background:rgba(22,10,46,.8);border:1px solid rgba(255,61,154,.45);border-radius:18px;padding:12px;box-shadow:0 0 24px rgba(255,61,154,.18)}
.now img{width:96px;height:96px;object-fit:cover;border-radius:12px}
.now .t{font-weight:700}.muted{color:var(--muted);font-size:14px}
.eq{display:inline-flex;gap:3px;height:14px;align-items:flex-end;margin-right:6px}
.eq i{width:3px;background:var(--cyan);animation:eq 1s infinite ease-in-out}
.eq i:nth-child(2){animation-delay:.2s}.eq i:nth-child(3){animation-delay:.4s}
.paused .eq i{animation:none;height:4px}
@keyframes eq{0%,100%{height:4px}50%{height:14px}}
input{width:100%;padding:14px 16px;border-radius:14px;border:1px solid rgba(62,240,255,.4);background:rgba(13,7,33,.9);color:var(--text);font-size:16px;outline:none}
input:focus{border-color:var(--cyan);box-shadow:0 0 0 3px rgba(62,240,255,.15)}
.row{display:flex;gap:12px;align-items:center;padding:10px 4px;border-bottom:1px solid rgba(185,166,214,.12);animation:in .3s ease both}
.row img{width:72px;height:40px;object-fit:cover;border-radius:8px}
.row .i{flex:1;min-width:0}.row .t{white-space:nowrap;overflow:hidden;text-overflow:ellipsis;font-weight:600}
button{border:0;border-radius:12px;padding:10px 12px;font-weight:700;color:#fff;background:linear-gradient(135deg,var(--mag),#ff2e63);font-size:14px}
button.ghost{background:rgba(255,255,255,.1)}
button:active{transform:scale(.95)}
.by{color:var(--sun);font-size:12px}
h2{font-size:15px;letter-spacing:3px;color:var(--muted);margin:22px 0 6px;font-weight:600}
.bar{position:fixed;left:0;right:0;bottom:0;padding:12px 16px calc(12px + env(safe-area-inset-bottom));background:linear-gradient(transparent,var(--night) 30%);display:flex;gap:10px}
.toast{position:fixed;left:50%;top:16px;transform:translate(-50%,-80px);background:#071a12;border:1px solid #00d26a;color:#fff;padding:10px 16px;border-radius:20px;transition:transform .35s cubic-bezier(.2,1.4,.4,1)}
.toast.on{transform:translate(-50%,0)}
@keyframes in{from{opacity:0;transform:translateY(6px)}to{opacity:1}}
</style></head><body>
<div class="eyebrow">NEON TOKYO · PARTY</div>
<h1>Vad ska vi lyssna på?</h1>
<div id="now" class="now" style="display:none"></div>
<input id="name" placeholder="Ditt namn" maxlength="24" style="margin-bottom:10px">
<input id="q" placeholder="Sök låt eller artist" enterkeyhint="search">
<div id="results"></div>
<h2>I KÖN</h2>
<div id="queue"></div>
<div class="bar"><button class="ghost" style="flex:1" onclick="skip()">Hoppa över ⏭</button></div>
<div id="toast" class="toast"></div>
<script>
const base=location.pathname.replace(/\/$/,'');
const nm=document.getElementById('name');nm.value=localStorage.getItem('nt-name')||'';
nm.onchange=()=>localStorage.setItem('nt-name',nm.value.trim());
const esc=s=>(s||'').replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
function toast(t){const e=document.getElementById('toast');e.textContent=t;e.classList.add('on');setTimeout(()=>e.classList.remove('on'),1800)}
function row(s,actions){return '<div class="row"><img loading="lazy" src="'+esc(s.thumb)+'"><div class="i"><div class="t">'+esc(s.title)+'</div><div class="muted">'+esc(s.channel)+(s.by?' · <span class="by">'+esc(s.by)+'</span>':'')+'</div></div>'+(actions||'')+'</div>'}
async function state(){try{const r=await fetch(base+'/state');const s=await r.json();const n=document.getElementById('now');
if(s.now){n.style.display='flex';n.className='now'+(s.playing?'':' paused');n.innerHTML='<img src="'+esc(s.now.thumb.replace('mqdefault','hqdefault'))+'"><div><div class="muted"><span class="eq"><i></i><i></i><i></i></span>Spelas nu</div><div class="t">'+esc(s.now.title)+'</div><div class="muted">'+esc(s.now.channel)+(s.now.by?' · <span class="by">'+esc(s.now.by)+'</span>':'')+'</div></div>'}
document.getElementById('queue').innerHTML=s.queue.map(x=>row(x)).join('')||'<div class="muted">Kön är tom. Sök och lägg till!</div>'}catch(e){}}
let found=[];
async function search(){const q=document.getElementById('q').value.trim();if(!q)return;const el=document.getElementById('results');el.innerHTML='<div class="muted" style="padding:12px 4px">Söker…</div>';
const r=await fetch(base+'/search?q='+encodeURIComponent(q));found=(await r.json()).results;
el.innerHTML=found.map((s,i)=>row(s,'<button class="ghost" onclick="add('+i+',1)">Nästa</button><button onclick="add('+i+',0)">+ Kö</button>')).join('')||'<div class="muted">Inget hittades</div>'}
async function add(i,next){const s=found[i];if(!nm.value.trim()){nm.focus();toast('Skriv ditt namn först');return}
localStorage.setItem('nt-name',nm.value.trim());
const b=new URLSearchParams({id:s.id,title:s.title,channel:s.channel,name:nm.value.trim(),next:next?'1':'0'});
await fetch(base+'/add',{method:'POST',body:b});toast(next?'Spelas härnäst ✨':'Tillagd i kön ✨');setTimeout(state,400)}
async function skip(){await fetch(base+'/skip',{method:'POST'});toast('Hoppar över');setTimeout(state,800)}
document.getElementById('q').addEventListener('keydown',e=>{if(e.key==='Enter'){e.target.blur();search()}});
state();setInterval(state,3000);
</script></body></html>
""".trimIndent()
}
