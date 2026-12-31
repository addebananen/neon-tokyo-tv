package com.lumera.app.os

import com.lumera.app.remote_input.DisconnectBanner
import com.lumera.app.remote_input.NetworkUtils
import fi.iki.elonen.NanoHTTPD
import java.net.BindException

/**
 * Neon Tokyo OS: how to set a PC up for its games on the TV, as a page of the box's own. The phone
 * opens it from the code on "Play from your PC", and the PC itself from the short address beside it:
 * there its buttons do the steps (Apollo's download, and the page the PIN goes on, which nobody
 * should have to type). It says nothing of the box or the home, so its address has no secret part;
 * it is there only while the sheet is.
 */
internal class PcGuidePage private constructor(port: Int, private val onOpen: () -> Unit) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response = when {
        session.uri == "/ping" -> DisconnectBanner.pingResponse()
        session.method != Method.GET || session.uri.trimEnd('/').isNotEmpty() -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
        else -> {
            onOpen()
            newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", PAGE).apply { addHeader("Cache-Control", "no-store") }
        }
    }

    companion object {
        /** The page on the first free port, and its address without "http://"; null with no network. Never on main. */
        fun open(onOpen: () -> Unit): Pair<PcGuidePage, String>? {
            val ip = NetworkUtils.getLocalIpAddress() ?: return null
            for (port in 8121..8129) try {
                val s = PcGuidePage(port, onOpen)
                s.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                return s to "$ip:$port"
            } catch (e: BindException) {
                continue
            } catch (e: Exception) {
                android.util.Log.w("PcSheet", "guide on $port: ${e.message}")
            }
            return null
        }

        private val PAGE = """
<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Play your PC's games on the TV</title>
<style>
  * { box-sizing:border-box; margin:0; padding:0; }
  body { min-height:100vh; background:radial-gradient(120% 70% at 50% 0%, #14285a 0%, #050a1a 64%) no-repeat #050a1a; color:#eef3ff;
         font-family:-apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; padding:40px 20px 56px; line-height:1.5; }
  main { max-width:560px; margin:0 auto; }
  h1 { font-size:30px; font-weight:600; line-height:1.2; }
  .lead { color:#a9b8da; margin:10px 0 28px; }
  section { padding:22px 0; border-top:1px solid rgba(160,190,255,.16); }
  h2 { font-size:19px; font-weight:600; margin-bottom:6px; }
  h2 b { display:inline-block; width:30px; height:30px; line-height:30px; margin-right:10px; border-radius:15px; background:rgba(255,255,255,.12); text-align:center; font-size:15px; }
  p { color:#c3cfea; font-size:16px; } p + p { margin-top:8px; }
  a.go { display:inline-block; margin-top:14px; padding:12px 22px; border-radius:24px; background:#f4f7ff; color:#08122a; font-weight:600; text-decoration:none; }
  small { display:block; margin-top:10px; color:#8d9cc2; font-size:14px; }
  .pc { display:none; } body.on-pc .pc { display:block; } body.on-pc .phone { display:none; }
</style></head>
<body><main>
  <h1>Play your PC's games on the TV</h1>
  <p class="lead">The PC runs the game, the TV shows it. You set it up once, in about ten minutes.</p>
  <section class="phone"><p>You are on a phone. Open this same page on the PC, at <strong class="here"></strong>, and its buttons do the steps for you.</p></section>
  <section>
    <h2><b>1</b>Install Apollo on the PC</h2>
    <p>Free, for Windows. Take the newest file that ends in .exe and say yes to all it asks: one part is the driver for your controller, one a screen of its own for the TV.</p>
    <a class="go" href="https://github.com/ClassicOldSong/Apollo/releases/latest" target="_blank" rel="noopener">Get Apollo</a>
  </section>
  <section>
    <h2><b>2</b>Open Apollo's page on the PC</h2>
    <p>The browser says the page isn't safe. It is your own PC, so choose Advanced, then continue. Pick a name and a password the first time.</p>
    <a class="go pc" style="max-width:220px;text-align:center" href="https://localhost:47990/pin" target="_blank" rel="noopener">Open the PIN page</a>
    <small>Its address on the PC is https://localhost:47990/pin</small>
  </section>
  <section>
    <h2><b>3</b>Choose the PC on the TV</h2>
    <p>The TV shows four digits. Type them on Apollo's PIN page, and you are done: from now on the PC's games start from the TV.</p>
  </section>
  <section>
    <h2>Every Steam game by itself</h2>
    <p>Apollo shows the games you add to it. With Playnite, also free, and its Apollo add-on, the PC adds all of them for you.</p>
    <a class="go" href="https://playnite.link" target="_blank" rel="noopener">Get Playnite</a>
  </section>
  <section>
    <h2>If the PC isn't on the TV's list</h2>
    <p>It has to be on, awake, and on the same network as the TV. If Windows asked about the network, answer Private.</p>
  </section>
</main>
<script>
  document.querySelectorAll('.here').forEach(function (e) { e.textContent = location.host; });
  if (!/Android|iPhone|iPad|Mobile/i.test(navigator.userAgent)) document.body.className = 'on-pc';
</script>
</body></html>
""".trimIndent()
    }
}
