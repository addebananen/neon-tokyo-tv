package com.lumera.app.os

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * Neon Tokyo OS: other apps' notifications, as a TV box should have them. A download finished, a
 * message, a reminder from an app: it comes as the box's own banner (the app's icon, its words),
 * stays in the Control Center's Notifications, and OK there opens it in its app. What is not
 * meant for a person to read (a music app's player, a running download, the system's own) never
 * shows; while Do Not Disturb is on they are kept quietly, without a banner.
 */
object OsAppNotices {
    private const val TAG = "OsAppNotices"

    /** What the box knows of a notification, read off it, so the rules can be tested off a TV. */
    data class Seen(
        val pkg: String,
        val own: Boolean,
        val ongoing: Boolean,
        val groupSummary: Boolean,
        val media: Boolean,
        val category: String?,
        /** NotificationManager's importance for its channel (3 = default, 2 = low, 1 = min). */
        val importance: Int,
        val title: String?,
        val text: String?,
        val alertOnce: Boolean
    )

    /** Whether it is kept at all: a person's notification, from another app, with words in it. */
    fun keeps(n: Seen): Boolean {
        if (n.own || n.ongoing || n.groupSummary || n.media) return false
        if (n.pkg in SYSTEM) return false
        if (n.category in QUIET_CATEGORIES) return false
        if (n.importance in 1..NotificationManager.IMPORTANCE_MIN) return false
        return !n.title.isNullOrBlank() || !n.text.isNullOrBlank()
    }

    /** Whether it also comes as a banner: important enough to interrupt, and new (not a quiet update). */
    fun banners(n: Seen, quiet: Boolean, again: Boolean): Boolean =
        keeps(n) && !quiet && !(again && n.alertOnce) && (n.importance == 0 || n.importance >= NotificationManager.IMPORTANCE_DEFAULT)

    /** The packages that are the system itself; their notifications are about the box, not for its owner. */
    private val SYSTEM = setOf("android", "com.android.systemui", "com.android.providers.downloads", "com.google.android.gms", "com.android.vending", "com.google.android.tvlauncher")

    private val QUIET_CATEGORIES = setOf(Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_SERVICE, Notification.CATEGORY_SYSTEM, Notification.CATEGORY_STATUS)

    /** The way into each notification the app still keeps, by its key (gone with the app's own notification). */
    private val opens = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, PendingIntent>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PendingIntent>?) = size > 60
    })

    /** A notification came (or changed): kept, and a banner when it should be one. */
    fun posted(context: Context, sbn: StatusBarNotification, rankings: NotificationListenerService.RankingMap?) {
        if (!NeonOs.active) return
        val n = runCatching { read(context, sbn, rankings) }.getOrNull() ?: return
        if (!keeps(n)) return
        sbn.notification.contentIntent?.let { opens[sbn.key] = it }
        val actions = sbn.notification.actions.orEmpty()
        val press = pressable(actions.map { Triple(it.title, it.actionIntent != null, !it.remoteInputs.isNullOrEmpty()) })
        if (press.isEmpty()) buttons.remove(sbn.key) else buttons[sbn.key] = press.map { actions[it].title.toString().take(18) to actions[it].actionIntent }
        val app = appName(context, n.pkg)
        val title = n.title?.takeIf { it.isNotBlank() } ?: app
        val detail = n.text?.takeIf { it.isNotBlank() && it != title }
        OsNotices.load(context)
        val again = OsNotices.list.any { it.key == sbn.key }
        val fresh = OsNotices.addApp(context, n.pkg, app, title, detail?.take(160), sbn.key)
        if (!fresh) return
        val quiet = runCatching { com.lumera.app.control.Quiet.on(context) }.getOrDefault(false) || muted(context, n.pkg)
        Log.i(TAG, "kept from ${n.pkg}: $title${if (banners(n, quiet, again)) " (banner)" else ""}")
        if (banners(n, quiet, again)) com.lumera.app.overlay.NeonOverlayService.appNotice(n.pkg, title, detail.orEmpty(), app)
    }

    /**
     * Each kept notification's own buttons ("Watch now", "Mark as read"), by its key: the one a TV
     * can press (no typed reply), for the Control Center's row. Gone with the app's notification.
     */
    private val buttons = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, List<Pair<String, PendingIntent>>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Pair<String, PendingIntent>>>?) = size > 60
    })

    /** The words of the buttons a TV can press, at most [MAX_BUTTONS]: no reply typed on a phone keyboard. */
    fun pressable(actions: List<Triple<CharSequence?, Boolean, Boolean>>): List<Int> =
        actions.withIndex().filter { (_, a) -> !a.first.isNullOrBlank() && a.second && !a.third }.map { it.index }.take(MAX_BUTTONS)

    const val MAX_BUTTONS = 1

    /** The buttons of the notification [key], while the app keeps it. */
    fun buttonsOf(key: String?): List<String> = key?.let { buttons[it]?.map { b -> b.first } }.orEmpty()

    /** Presses button [index] of notification [key]; false when it is gone or would not go. */
    fun press(key: String, index: Int): Boolean {
        val b = buttons[key]?.getOrNull(index) ?: return false
        return runCatching { b.second.send() }.isSuccess.also { Log.i(TAG, "pressed ${b.first}: $it") }
    }

    /** The app took its notification back: its way in goes too (the notice stays in the list). */
    fun removed(sbn: StatusBarNotification) {
        opens.remove(sbn.key)
        buttons.remove(sbn.key)
    }

    /**
     * OK on a notice: the app's own way into it while the app still keeps it, else the app itself.
     * False when neither is there.
     */
    fun open(context: Context, notice: OsNotices.Notice): Boolean {
        val pkg = notice.pkg ?: return false
        notice.key?.let { key ->
            val pi = opens[key]
            if (pi != null && runCatching { pi.send() }.isSuccess) return true
        }
        val pm = context.packageManager
        val launch = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) ?: return false
        return runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    /** An app whose banners the owner turned off: its notifications are still kept, quietly. */
    fun muted(context: Context, pkg: String): Boolean = prefs(context).getStringSet(MUTED, emptySet())!!.contains(pkg)

    fun setMuted(context: Context, pkg: String, on: Boolean) {
        val now = prefs(context).getStringSet(MUTED, emptySet())!!.toMutableSet()
        if (on) now += pkg else now -= pkg
        prefs(context).edit().putStringSet(MUTED, now).apply()
    }

    /** The apps whose banners are off, with their names, for the Control Center's switches. */
    fun mutedApps(context: Context): Map<String, String> =
        prefs(context).getStringSet(MUTED, emptySet())!!.sorted().associateWith { appName(context, it) }

    private const val MUTED = "muted"
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("neon_os_app_notices", Context.MODE_PRIVATE)

    fun appName(context: Context, pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() })

    private fun read(context: Context, sbn: StatusBarNotification, rankings: NotificationListenerService.RankingMap?): Seen {
        val n = sbn.notification
        val extras = n.extras
        val importance = rankings?.let { map ->
            val r = NotificationListenerService.Ranking()
            if (map.getRanking(sbn.key, r)) r.importance else 0
        } ?: 0
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim()
        return Seen(
            pkg = sbn.packageName,
            own = sbn.packageName == context.packageName,
            ongoing = sbn.isOngoing || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0,
            groupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            media = extras.containsKey(Notification.EXTRA_MEDIA_SESSION),
            category = n.category,
            importance = importance,
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim(),
            text = text?.replace(Regex("\\s+"), " "),
            alertOnce = n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0
        )
    }
}
