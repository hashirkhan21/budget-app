@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.hashir.hisaab.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavHostController
import com.hashir.hisaab.BuildConfigShim
import com.hashir.hisaab.data.Budgets
import com.hashir.hisaab.data.Category
import com.hashir.hisaab.data.CategoryGroup
import com.hashir.hisaab.data.Money
import com.hashir.hisaab.data.Prefs
import com.hashir.hisaab.data.Recurring
import com.hashir.hisaab.data.Txn
import com.hashir.hisaab.data.TxnSource
import com.hashir.hisaab.data.TxnType
import com.hashir.hisaab.detect.Detector
import com.hashir.hisaab.detect.ListenerHealth
import com.hashir.hisaab.detect.TxnParser
import com.hashir.hisaab.repo
import com.hashir.hisaab.sync.Backup
import com.hashir.hisaab.sync.SyncEngine
import com.hashir.hisaab.sync.Workers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------- Detection ----------------

@Composable
fun DetectionScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    val log by remember { repo.db.detection().recent() }.collectAsState(initial = emptyList())
    val listenerOn = rememberOnResume { hasNotificationAccess(ctx) }
    // Checked every two seconds while this screen is open, so Reconnect shows its result.
    val connected by produceState(ListenerHealth.connected) {
        while (true) { value = ListenerHealth.connected; delay(2000) }
    }
    var test by rememberSaveable { mutableStateOf("") }
    var apps by remember(prefs.watchedApps) {
        mutableStateOf(prefs.watchedApps.entries.joinToString("\n") { "${it.key}=${it.value}" })
    }
    var watchPkg by remember { mutableStateOf<String?>(null) }
    var showRaw by rememberSaveable { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    val ui = LocalUi.current

    Scaffold(topBar = { BackBar("Find payments", { nav.popBackStack() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                val healthy = listenerOn && connected
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (healthy) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                    ),
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            when {
                                !listenerOn -> "Notification reading is off"
                                !connected -> "Access is on, but Android isn't sending notifications to Hisaab"
                                else -> "Reading notifications"
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (listenerOn && !connected) {
                            Text(
                                "This usually happens after an update or when the phone's battery saver puts the app to sleep. " +
                                    "Hisaab now reconnects by itself within a few seconds of opening the app, and checks every 15 minutes. " +
                                    "If this card stays red, tap Reconnect, turn on Keep payment reading on below, and follow the battery steps.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            Text(
                                "Hisaab reads notifications only from the apps listed below, on the phone. It never logs in to your " +
                                    "accounts and never sees your PIN or password.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (!listenerOn) {
                            Text(
                                "If the switch is greyed out: open App info for Hisaab, tap ⋮ at the top right, choose " +
                                    "\"Allow restricted settings\", then come back and try again.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (listenerOn && !connected) Button(onClick = {
                                ListenerHealth.nudge(ctx, reset = true)
                                Toast.makeText(ctx, "Reconnecting…", Toast.LENGTH_SHORT).show()
                            }) { Text("Reconnect") }
                            val access = @Composable {
                                Text(if (!listenerOn) "Turn on" else if (connected) "Change" else "Notification access")
                            }
                            if (listenerOn && !connected) OutlinedButton(onClick = { ctx.tryStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { access() }
                            else Button(onClick = { ctx.tryStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { access() }
                            if (!healthy) OutlinedButton(onClick = { nav.navigate("battery") }) { Text("Battery steps") }
                            if (!listenerOn) OutlinedButton(onClick = { ctx.tryStart(ctx.appDetails()) }) { Text("App info") }
                        }
                    }
                }
            }

            item { SectionTitle("Last read from each app") }
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    prefs.watchedApps.entries.distinctBy { it.value }.forEach { (pkg, account) ->
                        val last = log.firstOrNull { it.sender == pkg }
                        Text(
                            "$account: " + (last?.let { Fmt.dayTime(ctx, it.at) } ?: "nothing in the last 30 days"),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Text(
                        "Some apps, like SadaPay, don't show a notification when you send money from inside the app, so there's " +
                            "nothing to read. Use the widget's second + button or the app icon's quick-add shortcut for those " +
                            "(pick its account in Settings > Quick-add account).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            item { SectionTitle("Test a message") }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    OutlinedTextField(test, { test = it }, label = { Text("Paste a payment notification or SMS") },
                        minLines = 2, modifier = Modifier.fillMaxWidth())
                    if (test.isNotBlank()) {
                        val p = Detector.read("", test)
                        Text(
                            if (p == null) "Not recognised as a payment."
                            else "${if (p.isIncome) "Received" else "Spent"} ${Money.fmt(p.amount, prefs.currency)}" +
                                (if (p.merchant.isNotBlank()) (if (p.isIncome) " from " else " to ") + p.merchant else "") +
                                (if (!p.sure) " (not sure which way, so it waits in your inbox)" else ""),
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }

            item { SectionTitle("Apps to read") }
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        prefs.watchedApps.values.distinct().joinToString(", ").ifEmpty { "No apps linked yet." },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = { nav.navigate("bankapps") }) { Text("Add or change banking apps") }
                    TextButton(onClick = { showRaw = !showRaw }) { Text(if (showRaw) "Hide the list as text" else "Edit the list as text") }
                    if (showRaw) {
                        Text("One per line: app package = account name.", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(apps, { apps = it }, minLines = 3, modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                        Row {
                            TextButton(onClick = { repo.prefs.setWatchedApps(Prefs.parseApps(apps)); Toast.makeText(ctx, "Saved", Toast.LENGTH_SHORT).show() }) {
                                Text("Save list")
                            }
                            TextButton(onClick = { apps = Prefs.DEFAULT_APPS }) { Text("Reset to default") }
                        }
                    }
                }
            }
            item {
                SwitchRow(
                    "Keep payment reading on",
                    "Shows one silent notification so Samsung and other phones don't stop the reader. Recommended",
                    prefs.keepReading,
                ) { on ->
                    repo.prefs.edit { putBoolean("keepReading", on) }
                    if (on) com.hashir.hisaab.detect.KeepReadingService.start(ctx) else com.hashir.hisaab.detect.KeepReadingService.stop(ctx)
                }
            }
            item {
                SwitchRow(
                    "Read payments from other apps too",
                    "Alerts from bank and wallet apps you haven't linked, and bank SMS shown by your Messages app, " +
                        "are added for you to confirm. Chats like WhatsApp and email apps are never read",
                    prefs.readAllApps,
                ) { on -> repo.prefs.edit { putBoolean("readAllApps", on) } }
            }
            item {
                val learned = remember(log.size) { com.hashir.hisaab.detect.Patterns.count(ctx) }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Text("What Hisaab has learned", fontWeight = FontWeight.SemiBold)
                    Text(
                        "When you confirm or fix a payment read from an alert, or tap Not a payment, Hisaab remembers how that " +
                            "app or sender words its alerts, so the next one is read right. It has learned $learned " +
                            "wording${if (learned == 1) "" else "s"} so far. Only the common words are kept, on this phone.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (learned > 0) TextButton(onClick = {
                        com.hashir.hisaab.detect.Patterns.clear(ctx)
                        Toast.makeText(ctx, "Forgot what it learned", Toast.LENGTH_SHORT).show()
                    }) { Text("Forget what it learned") }
                }
            }
            item {
                SwitchRow(
                    "Learn mode",
                    "Also logs notifications from other apps when they mention an amount, so you can add a missing bank app",
                    prefs.learnMode,
                ) { on -> repo.prefs.edit { putBoolean("learnMode", on) } }
            }

            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("What was read (last 30 days)", Modifier.weight(1f))
                    if (log.isNotEmpty()) TextButton(onClick = { confirmDeleteAll = true },
                        modifier = Modifier.padding(end = 8.dp)) { Text("Delete all") }
                }
            }
            if (log.isEmpty()) item {
                Text("Nothing yet. Payment notifications will show here as they arrive.",
                    Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(log, key = { it.id }) { e ->
                val watched = prefs.watchedApps.containsKey(e.sender)
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${prefs.watchedApps[e.sender] ?: e.sender} · ${Fmt.dayTime(ctx, e.at)}", Modifier.weight(1f),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            IconButton(onClick = {
                                ui.withUndo("Deleted from What was read", { repo.db.detection().hide(e.id) }, { repo.db.detection().unhide(e.id) })
                            }) { Icon(Icons.Filled.Delete, "Delete this entry") }
                        }
                        Text(e.text, style = MaterialTheme.typography.bodySmall, maxLines = 6)
                        Text(
                            when {
                                e.parsedAmount != null && e.txnId != null ->
                                    "Added: ${if (e.parsedType == TxnType.INCOME) "received" else "spent"} ${Money.fmt(e.parsedAmount, prefs.currency)}"
                                e.parsedAmount != null -> "Recognised, but it matched one already in the app"
                                e.source == "EMAIL" -> "Bank email the app couldn't read. Add it if it's a payment"
                                e.source == "SMS" -> "Not recognised as a payment"
                                !watched -> "Not from a listed app"
                                else -> "Not recognised as a payment"
                            },
                            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                        )
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            TextButton(onClick = {
                                val cm = ctx.getSystemService(ClipboardManager::class.java)
                                cm.setPrimaryClip(ClipData.newPlainText("message", Detector.mask(e.text)))
                                Toast.makeText(ctx, "Copied with long numbers hidden", Toast.LENGTH_SHORT).show()
                            }) { Text("Copy") }
                            TextButton(onClick = { test = e.text }) { Text("Test it") }
                            if (!watched && e.source == "NOTIFICATION") TextButton(onClick = { watchPkg = e.sender }) { Text("Read this app") }
                            if (e.txnId == null && (e.parsedAmount == null || e.source == "EMAIL")) TextButton(onClick = {
                                // Opens the editor filled in from this message, for one the app couldn't read itself.
                                val p = TxnParser.parse(e.text)
                                ui.openTxn(
                                    Txn(
                                        amount = e.parsedAmount ?: p?.amount ?: 0L,
                                        type = if ((e.parsedType ?: p?.let { if (it.isIncome) TxnType.INCOME else null }) == TxnType.INCOME) TxnType.INCOME else TxnType.EXPENSE,
                                        account = prefs.watchedApps[e.sender] ?: prefs.accounts.firstOrNull { it.equals(e.sender, true) }
                                            ?: prefs.accounts.firstOrNull() ?: "Cash",
                                        merchant = p?.merchant ?: "",
                                        timestamp = e.at,
                                        source = if (e.source == "EMAIL") TxnSource.EMAIL else e.source,
                                    ),
                                    true,
                                    from = e,
                                )
                            }) { Text("Add as payment") }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }

    if (confirmDeleteAll) AlertDialog(
        onDismissRequest = { confirmDeleteAll = false },
        title = { Text("Delete all ${log.size} entries?") },
        text = { Text("This empties the What was read list. Payments already added stay, and these messages won't be read again.") },
        confirmButton = {
            TextButton(onClick = {
                confirmDeleteAll = false
                scope.launch {
                    val ids = repo.db.detection().visibleIds()
                    ui.withUndo("Deleted ${ids.size} entr${if (ids.size == 1) "y" else "ies"}",
                        { repo.db.detection().hideAll() }, { repo.db.detection().unhideAll(ids) })
                }
            }) { Text("Delete all") }
        },
        dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text("Cancel") } },
    )

    watchPkg?.let { pkg ->
        AlertDialog(
            onDismissRequest = { watchPkg = null },
            title = { Text("Which account is this app?") },
            text = {
                Column {
                    Text(pkg, style = MaterialTheme.typography.bodySmall)
                    prefs.accounts.forEach { a ->
                        TextButton(onClick = {
                            repo.prefs.setWatchedApps(prefs.watchedApps + (pkg to a)); watchPkg = null
                            // The alerts that made you add this app are read again now, for you to confirm.
                            val waiting = log.filter { it.sender == pkg && it.txnId == null }
                            scope.launch {
                                val n = waiting.count { Detector.reprocess(it, a) }
                                if (n > 0) Toast.makeText(ctx, "$n payment${if (n == 1) "" else "s"} from this app added to Inbox", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text(a) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { watchPkg = null }) { Text("Cancel") } },
        )
    }
}

// ---------------- Keep Hisaab working (battery help for each phone) ----------------

/** Which phone maker's battery steps to show. */
internal enum class PhoneKind { SAMSUNG, XIAOMI, OTHER }

internal fun phoneKind(): PhoneKind {
    val m = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
    return when {
        "samsung" in m -> PhoneKind.SAMSUNG
        "xiaomi" in m || "redmi" in m || "poco" in m -> PhoneKind.XIAOMI
        else -> PhoneKind.OTHER
    }
}

/** True when Android's battery optimisation is off for Hisaab ("Unrestricted" on Samsung, "No restrictions" on Xiaomi). */
internal fun batteryUnrestricted(ctx: Context): Boolean =
    ctx.getSystemService(android.os.PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true

@Composable
fun BatteryHelpScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val notifOk = rememberOnResume { NotificationManagerCompat.from(ctx).areNotificationsEnabled() }
    val unrestricted = rememberOnResume { batteryUnrestricted(ctx) }
    val kind = remember { phoneKind() }
    Scaffold(topBar = { BackBar("Keep Hisaab working", { nav.popBackStack() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Hisaab doesn't run in the background. Android wakes it for each reminder, for each banking notification " +
                    "and every few hours for the Sheet sync, so it uses very little battery. Your phone's battery saver can " +
                    "still put it to sleep, and then reminders come late and payments aren't read. These steps stop that.",
                style = MaterialTheme.typography.bodyMedium,
            )
            HelpStep("1. Notifications", if (notifOk) "On" else "Off. Turn them on so reminders can show.", "Open notification settings") {
                ctx.tryStart(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            }
            HelpStep(
                "2. Battery: Unrestricted",
                (if (unrestricted) "Done: Hisaab is unrestricted. " else "") + when (kind) {
                    PhoneKind.SAMSUNG -> "In App info > Battery, choose Unrestricted."
                    PhoneKind.XIAOMI -> "In App info > Battery saver, choose No restrictions."
                    PhoneKind.OTHER -> "In App info > Battery (or Battery usage), choose Unrestricted or Don't optimise."
                },
                if (unrestricted) null else "Open App info",
            ) { ctx.tryStart(ctx.appDetails()) }
            when (kind) {
                PhoneKind.SAMSUNG -> {
                    HelpStep(
                        "3. Never sleeping apps",
                        "Settings > Battery > Background usage limits > Never sleeping apps, tap + and add Hisaab. " +
                            "Also check that Hisaab isn't in Sleeping apps or Deep sleeping apps.",
                        "Open battery settings",
                    ) {
                        ctx.tryStart(
                            Intent().setComponent(ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")),
                            Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
                            ctx.appDetails(),
                        )
                    }
                    HelpStep("4. Keep it open in recent apps",
                        "Open recent apps, tap the Hisaab icon at the top of its card and choose Keep open.", null) {}
                }
                PhoneKind.XIAOMI -> {
                    HelpStep("3. Autostart", "Turn on Autostart for Hisaab, so it comes back after the phone restarts.", "Open Autostart") {
                        ctx.tryStart(
                            Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
                            ctx.appDetails(),
                        )
                    }
                    HelpStep("4. Lock it in recent apps",
                        "Open recent apps, long-press Hisaab and tap the lock icon. This stops the cleaner from closing it.", null) {}
                }
                PhoneKind.OTHER -> {
                    HelpStep("3. Background activity",
                        "If your phone has an Autostart, Launch or Background activity setting, allow it for Hisaab.", "Open App info") {
                        ctx.tryStart(ctx.appDetails())
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= 31) {
                HelpStep("If reminders are still late", "Check that \"Alarms and reminders\" is allowed for Hisaab.", "Open alarm setting") {
                    ctx.tryStart(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")), ctx.appDetails())
                }
            }
        }
    }
}

@Composable
private fun HelpStep(title: String, body: String, button: String?, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            if (button != null) OutlinedButton(onClick = onClick) { Text(button) }
        }
    }
}
