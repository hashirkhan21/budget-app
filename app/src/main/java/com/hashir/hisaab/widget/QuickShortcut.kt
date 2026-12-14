package com.hashir.hisaab.widget

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.hashir.hisaab.HisaabApp
import com.hashir.hisaab.MainActivity
import com.hashir.hisaab.R

/**
 * The long-press shortcut "<account> expense" on the app icon, for the account you pick in Settings
 * (SadaPay to start with, since it sends no alerts). It follows your pick instead of being fixed.
 */
object QuickShortcut {
    private const val ID = "quick"

    fun update(context: Context) {
        try {
            val acc = (context.applicationContext as HisaabApp).repo.prefs.now.quickAccount
            if (acc == null) {
                ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(ID))
                return
            }
            val intent = Intent(context, MainActivity::class.java)
                .setAction(MainActivity.ACTION_QUICK_ADD)
                .putExtra("account", acc)
            ShortcutManagerCompat.pushDynamicShortcut(
                context,
                ShortcutInfoCompat.Builder(context, ID)
                    .setShortLabel("$acc expense")
                    .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_add))
                    .setIntent(intent)
                    .setRank(0)
                    .build(),
            )
        } catch (_: Exception) {
            // A launcher without shortcuts simply doesn't show one.
        }
    }
}
