package com.hashir.hisaab.sync

import android.os.Build
import com.hashir.hisaab.data.Prefs

/**
 * Tells phones apart in the Sheet's backup, so one phone doesn't quietly replace another's newer backup.
 * Written as "id|name", such as "3f2a…|Samsung SM-S731B".
 */
object Device {
    fun label(prefs: Prefs): String {
        var id = prefs.now.deviceId
        if (id.isBlank()) {
            id = java.util.UUID.randomUUID().toString()
            prefs.edit { putString("deviceId", id) }
        }
        return "$id|${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
    }

    fun idOf(label: String) = label.substringBefore('|')
    fun nameOf(label: String) = label.substringAfter('|', "another phone")
}
