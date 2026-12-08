package dev.benyamin.lethe.util

import android.content.pm.PackageManager

/** True when the running OS defines this runtime permission. */
internal fun PackageManager.definesPermission(permission: String): Boolean =
    try {
        getPermissionInfo(permission, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
