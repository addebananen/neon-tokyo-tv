package com.lumera.app.os

import android.content.Context
import android.content.Intent

/**
 * Neon Tokyo OS: the TV's own app for a streaming service the title is on ("HBO Max", from TMDB's
 * watch providers), found by its name among the apps on the TV's launcher, so the title page can
 * offer "Open in HBO Max" as a TV's watch options do (critic film round 31: "Also streaming on"
 * named the service and gave no way there). Nothing is offered for a service with no app here.
 */
object OsServiceApps {
    data class App(val service: String, val packageName: String, val launch: Intent)

    /** The first of [services] with an app on this TV, or null. */
    fun find(context: Context, services: List<String>): App? {
        if (services.isEmpty()) return null
        val pm = context.packageManager
        val apps = runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)
        }.getOrDefault(emptyList())
        val labels = apps.mapNotNull { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) null else pkg to norm(ri.loadLabel(pm).toString())
        }
        for (service in services) {
            val keys = keysOf(service)
            val pkg = labels.firstOrNull { it.second in keys }?.first ?: continue
            val launch = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) ?: continue
            return App(service, pkg, launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        return null
    }

    /** A name as it is matched: lower case, "+" said as "plus", letters and digits only. */
    internal fun norm(name: String): String =
        name.lowercase().replace("+", "plus").filter { it.isLetterOrDigit() }

    /** The names a service's app may wear on the launcher ("HBO Max" is "Max" too). */
    internal fun keysOf(service: String): Set<String> {
        val n = norm(service)
        val also = when (n) {
            "hbomax", "max" -> listOf("hbomax", "max")
            "primevideo", "amazonprimevideo" -> listOf("primevideo", "amazonprimevideo")
            "appletvplus", "appletv" -> listOf("appletv", "appletvplus")
            "tv4play", "tv4" -> listOf("tv4play", "tv4")
            "cmore" -> listOf("cmore", "tv4play", "tv4")
            "paramountplus" -> listOf("paramountplus", "paramount")
            else -> emptyList()
        }
        return (also + n).toSet()
    }
}
