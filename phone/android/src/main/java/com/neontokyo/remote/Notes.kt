package com.neontokyo.remote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.session.MediaSession

/** The two notifications: the card of what the TV plays, and the quiet line while nothing plays. */
object Notes {
    private const val CARD = "card"
    private const val QUIET = "quiet"
    const val ID = 1

    fun make(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CARD, "What the TV plays", NotificationManager.IMPORTANCE_LOW).apply {
            description = "The film or the video on the lock screen, with its buttons"
            setShowBadge(false); setSound(null, null); lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        nm.createNotificationChannel(NotificationChannel(QUIET, "Waiting for the TV", NotificationManager.IMPORTANCE_MIN).apply {
            description = "Android wants a line here while the app listens for the TV. It can be turned off"
            setShowBadge(false); setSound(null, null); lockscreenVisibility = Notification.VISIBILITY_SECRET
        })
    }

    fun quiet(context: Context, tv: String, home: Boolean): Notification = Notification.Builder(context, QUIET)
        .setSmallIcon(R.drawable.ic_remote)
        .setContentTitle(if (home) "$tv is here" else "Away from $tv")
        .setContentText(if (home) "What it plays shows on your lock screen" else "The card is back with your home Wi-Fi")
        .setContentIntent(open(context, null, 1))
        .setVisibility(Notification.VISIBILITY_SECRET)
        .setOngoing(true).setShowWhen(false).build()

    fun card(context: Context, session: MediaSession, p: Playing, tv: String, art: Bitmap?): Notification {
        val b = Notification.Builder(context, CARD)
            .setSmallIcon(R.drawable.ic_tv)
            .setContentTitle(p.title)
            .setContentText(p.artist.ifEmpty { p.app })
            .setSubText(tv)
            .setLargeIcon(art)
            .setColorized(true).setColor(0xFF0A1734.toInt())
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setContentIntent(open(context, "remote", 2))
            .setDeleteIntent(tell(context, CardService.AWAY, 3))
            .setShowWhen(false)
            .setOngoing(p.on)
        fun key(icon: Int, label: String, press: String, code: Int) = b.addAction(Notification.Action.Builder(Icon.createWithResource(context, icon), label, tell(context, press, code)).build())
        key(R.drawable.ic_back10, "Back 10 seconds", "back10", 10)
        if (p.on) key(R.drawable.ic_pause, "Pause", "pause", 11) else key(R.drawable.ic_play, "Play", "play", 12)
        key(R.drawable.ic_fwd10, "On 10 seconds", "fwd10", 13)
        // (the remote: an activity of its own, so it opens from the lock screen as well)
        b.addAction(Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_remote), "Remote", open(context, "remote", 4)).build())
        // (a video has one after it; a film has a sign-in or a search to type into)
        if (p.next) key(R.drawable.ic_next, "Next", "next", 14)
        else b.addAction(Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_type), "Type on the TV", open(context, "type", 5)).build())
        return b.setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2)).build()
    }

    fun open(context: Context, what: String?, code: Int): PendingIntent = PendingIntent.getActivity(
        context, code,
        Intent(context, RemoteActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { what?.let { putExtra("open", it) } },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun tell(context: Context, press: String, code: Int): PendingIntent = PendingIntent.getService(
        context, code, Intent(context, CardService::class.java).setAction(press), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
}
