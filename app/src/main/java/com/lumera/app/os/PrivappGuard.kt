package com.lumera.app.os

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.os.Build
import java.io.File

/**
 * Neon Tokyo OS runs as a privileged system app (the Magisk module puts it in /system/priv-app),
 * and Android 12 checks every privileged permission such an app asks for against the module's
 * allowlist at boot: with enforcement on, one that isn't listed stops the box from booting at
 * all. An in-app update is checked here before it is installed: if it asks for a privileged
 * permission the installed module doesn't list, it is refused, and the module (built with the new
 * list) is the way to update. OS app only; off the module (an ordinary install) there is no list.
 */
object PrivappGuard {
    private const val ALLOWLIST = "/system/etc/permissions/privapp-permissions-neontokyo-os.xml"

    /** Why [apk] must not be installed over this box's module, or null when it may. */
    fun problem(context: Context, apk: File): String? {
        if (!NeonOs.active) return null
        val list = File(ALLOWLIST)
        if (!list.canRead()) return null
        val allowed = Regex("""<permission\s+name="([^"]+)"""").findAll(list.readText()).map { it.groupValues[1] }.toSet()
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val asked = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_PERMISSIONS)?.requestedPermissions ?: return null
        val missing = asked.filter { it !in allowed && privileged(pm, it) }
        if (missing.isEmpty()) return null
        return "This update needs a newer Neon Tokyo OS module (new system permissions: " +
            missing.joinToString { it.substringAfterLast('.') } + "). Install the new module in Magisk instead."
    }

    private fun privileged(pm: PackageManager, name: String): Boolean = runCatching {
        val info = pm.getPermissionInfo(name, 0)
        val flags = if (Build.VERSION.SDK_INT >= 28) info.protectionFlags else @Suppress("DEPRECATION") (info.protectionLevel and PermissionInfo.PROTECTION_MASK_FLAGS)
        flags and PermissionInfo.PROTECTION_FLAG_PRIVILEGED != 0
    }.getOrDefault(false)
}
