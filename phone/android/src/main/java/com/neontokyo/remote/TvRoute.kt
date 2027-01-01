package com.neontokyo.remote

import android.annotation.TargetApi
import android.content.Context
import android.media.MediaRoute2Info
import android.media.MediaRoute2ProviderService
import android.media.MediaRouter2
import android.media.RouteDiscoveryPreference
import android.media.RoutingSessionInfo
import android.os.Build
import android.os.Bundle
import android.util.Log

/**
 * The TV as a place where this phone's media plays, in Android's own sense (MediaRouter2). Newer
 * Androids want that before they let the phone's volume keys go to another device, and the card then
 * says the TV's name in its corner instead of "Other device". Only this app sees the route.
 */
@TargetApi(30)
class TvRoute : MediaRoute2ProviderService() {
    override fun onCreate() { super.onCreate(); up = this; tell() }
    override fun onDestroy() { up = null; super.onDestroy() }

    internal fun tell() {
        runCatching { notifyRoutes(listOf(route())) }.onFailure { Log.w(TAG, "no route: ${it.message}") }
        // (Android 11 reads the card's corner from the joined session, newer ones from the route)
        runCatching { if (getSessionInfo(SESSION) != null) notifySessionUpdated(session(packageName)) }
    }

    private fun route() = MediaRoute2Info.Builder(ROUTE, TvRoutes.name).addFeature(TvRoutes.FEATURE)
        .setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_VARIABLE).setVolumeMax(TvRoutes.max).setVolume(TvRoutes.level.coerceIn(0, TvRoutes.max)).build()

    private fun session(app: String) = RoutingSessionInfo.Builder(SESSION, app).setName(TvRoutes.name).addSelectedRoute(ROUTE)
        .setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_VARIABLE).setVolumeMax(TvRoutes.max).setVolume(TvRoutes.level.coerceIn(0, TvRoutes.max)).build()

    override fun onCreateSession(requestId: Long, packageName: String, routeId: String, sessionHints: Bundle?) {
        if (packageName != this.packageName || routeId != ROUTE) { notifyRequestFailed(requestId, REASON_REJECTED); return }
        runCatching { notifySessionCreated(requestId, session(packageName)) }.onFailure { Log.w(TAG, "no session: ${it.message}") }
    }

    override fun onReleaseSession(requestId: Long, sessionId: String) { runCatching { notifySessionReleased(sessionId) } }
    override fun onSelectRoute(requestId: Long, sessionId: String, routeId: String) = notifyRequestFailed(requestId, REASON_REJECTED)
    override fun onDeselectRoute(requestId: Long, sessionId: String, routeId: String) = notifyRequestFailed(requestId, REASON_REJECTED)
    override fun onTransferToRoute(requestId: Long, sessionId: String, routeId: String) = notifyRequestFailed(requestId, REASON_REJECTED)
    override fun onSetRouteVolume(requestId: Long, routeId: String, volume: Int) { TvRoutes.set?.invoke(volume) }
    override fun onSetSessionVolume(requestId: Long, sessionId: String, volume: Int) { TvRoutes.set?.invoke(volume) }

    internal companion object {
        const val TAG = "NeonRemote"
        const val ROUTE = "tv"
        const val SESSION = "tv-session"
        @Volatile var up: TvRoute? = null
    }
}

/** The card's side of it: joined while the card stands, let go of with it. */
object TvRoutes {
    const val FEATURE = "com.neontokyo.remote.TV"
    @Volatile var name = "TV"
    @Volatile var max = 25
    @Volatile var level = 0
    /** The volume was set to this on Android's own list of devices. */
    @Volatile var set: ((Int) -> Unit)? = null
    /** Android's word for the joined session, for the card's volume to belong to; null while there is none. */
    @Volatile var id: String? = null
        private set
    private var joined: Any? = null

    fun join(context: Context, tv: String, loudest: Int, now: Int, then: () -> Unit) {
        if (Build.VERSION.SDK_INT < 30) return
        val other = tv != name || (loudest > 0 && loudest != max)
        name = tv.ifEmpty { "TV" }; if (loudest > 0) max = loudest; level = now
        // (Android may have had the route up before its TV was known by name)
        if (other) Routes.tell()
        if (joined != null) return
        joined = runCatching { Routes.join(context.applicationContext) { id = it; then() } }.onFailure { Log.w(TvRoute.TAG, "no router: ${it.message}") }.getOrNull()
    }

    fun leave() {
        if (Build.VERSION.SDK_INT < 30) return
        joined?.let { j -> runCatching { Routes.leave(j) } }
        joined = null; id = null
    }

    /** What only newer Androids have, apart, so that an older one never reads it. */
    @TargetApi(30)
    private object Routes {
        class Joined(val router: MediaRouter2, val seen: MediaRouter2.RouteCallback, val moved: MediaRouter2.TransferCallback)

        fun tell() { TvRoute.up?.tell() }

        fun join(context: Context, told: (String?) -> Unit): Joined {
            val router = MediaRouter2.getInstance(context)
            var asked = false
            fun go(routes: List<MediaRoute2Info>) {
                val tv = routes.firstOrNull { FEATURE in it.features } ?: return
                if (asked) return
                asked = true
                router.transferTo(tv)
            }
            val seen = object : MediaRouter2.RouteCallback() {
                override fun onRoutesAdded(routes: MutableList<MediaRoute2Info>) = go(routes)
                @Deprecated("what an older Android calls") override fun onRoutesChanged(routes: MutableList<MediaRoute2Info>) = go(routes)
                override fun onRoutesUpdated(routes: MutableList<MediaRoute2Info>) = go(routes)
            }
            val moved = object : MediaRouter2.TransferCallback() {
                override fun onTransfer(old: MediaRouter2.RoutingController, new: MediaRouter2.RoutingController) {
                    val ours = new.selectedRoutes.any { FEATURE in it.features }
                    Log.i(TvRoute.TAG, if (ours) "the TV is a place to play to" else "played on the phone again")
                    told(if (ours) new.id else null)
                }
                override fun onTransferFailure(route: MediaRoute2Info) { asked = false; Log.w(TvRoute.TAG, "Android did not take the TV as a place to play to") }
                override fun onStop(controller: MediaRouter2.RoutingController) = told(null)
            }
            router.registerTransferCallback(context.mainExecutor, moved)
            router.registerRouteCallback(context.mainExecutor, seen, RouteDiscoveryPreference.Builder(listOf(FEATURE), true).build())
            go(router.routes)
            return Joined(router, seen, moved)
        }

        fun leave(j: Any) {
            j as Joined
            j.router.controllers.filter { c -> c.selectedRoutes.any { FEATURE in it.features } }.forEach { it.release() }
            j.router.unregisterRouteCallback(j.seen); j.router.unregisterTransferCallback(j.moved)
        }
    }
}
