package com.hashir.hisaab.detect

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat

/**
 * Android sometimes stops sending notifications to Hisaab even though access is still on,
 * most often right after an update or after the phone's battery saver puts the app to sleep.
 * This asks Android to connect the reader again. It costs nothing when it's already connected.
 */
object ListenerHealth {
    /** True while Android is handing notifications to Hisaab in this run of the app. */
    @Volatile var connected = false
    @Volatile var connectedAt = 0L
    @Volatile var lastSeenAt = 0L

    fun hasAccess(ctx: Context) =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    /**
     * Asks Android to connect the reader again if access is on and it isn't connected. That request is
     * harmless when Android is already reconnecting it. Only [reset] does more: it switches the reader
     * off and on, which is kept for right after an update and for the Reconnect button, because doing it
     * every time the app opens could interrupt Android while it reconnects by itself.
     */
    fun nudge(ctx: Context, reset: Boolean = false) {
        if (!hasAccess(ctx)) return
        if (connected && !reset) return
        val cn = ComponentName(ctx, BankNotificationListener::class.java)
        if (reset) {
            try {
                val pm = ctx.packageManager
                pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            } catch (_: Exception) { }
        }
        try { NotificationListenerService.requestRebind(cn) } catch (_: Exception) { }
    }

    /**
     * Makes sure the reader is connected, without you tapping Reconnect. It asks Android first, and if the
     * reader still isn't connected a few seconds later (common on Samsung and Xiaomi after the app was
     * put to sleep), it switches the reader off and on, which is what the Reconnect button does.
     * Runs when you open the app, when the phone starts, and every 15 minutes in the background.
     */
    suspend fun ensure(ctx: Context) {
        if (!hasAccess(ctx) || connected) return
        nudge(ctx)
        kotlinx.coroutines.delay(5_000)
        if (connected || !hasAccess(ctx)) return
        nudge(ctx, reset = true)
        resets++
        lastResetAt = System.currentTimeMillis()
    }

    /** How often [ensure] had to switch the reader off and on in this run of the app. */
    @Volatile var resets = 0
    @Volatile var lastResetAt = 0L
}
