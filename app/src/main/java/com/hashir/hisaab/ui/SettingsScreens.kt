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

internal val palette = listOf(
    0xFFE57373, 0xFFF06292, 0xFFBA68C8, 0xFF7986CB, 0xFF64B5F6, 0xFF4DD0E1,
    0xFF4DB6AC, 0xFF81C784, 0xFFDCE775, 0xFFFFD54F, 0xFFFFB74D, 0xFFA1887F, 0xFF90A4AE,
)

/** Re-reads a value whenever the screen comes back into view (for example after visiting system settings). */
@Composable
internal fun <T> rememberOnResume(read: () -> T): T {
    var v by remember { mutableStateOf(read()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { v = read() }
    }
    return v
}

fun hasNotificationAccess(ctx: Context) =
    NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

internal fun Context.tryStart(vararg intents: Intent): Boolean {
    for (i in intents) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) { }
    }
    Toast.makeText(this, "Couldn't open that screen on this phone", Toast.LENGTH_SHORT).show()
    return false
}

internal fun Context.appDetails() =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

@Composable
internal fun NavRow(title: String, sub: String? = null, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (sub != null) { { Text(sub) } } else null,
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
internal fun SwitchRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (sub != null) { { Text(sub) } } else null,
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
    )
}

@Composable
internal fun TextPrompt(title: String, initial: String, numeric: Boolean = false, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var v by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                v, { v = it }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(v.trim()); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------- Settings ----------------

@Composable
fun SettingsScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val prefs by repo.prefs.state.collectAsState()
    var editCurrency by remember { mutableStateOf(false) }
    var editStartDay by remember { mutableStateOf(false) }
    var pickQuick by remember { mutableStateOf(false) }
    val listenerOn = rememberOnResume { hasNotificationAccess(ctx) }
    // Restoring a backup brings back the SMS switch, but Android's permission belongs to the install,
    // so after a reinstall the switch can say on while no SMS reaches the app.
    val smsGranted = rememberOnResume {
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
    }
    val smsPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        repo.prefs.edit { putBoolean("smsEnabled", granted) }
        if (!granted) Toast.makeText(ctx, "SMS permission wasn't given. If it's greyed out, open App info, tap ⋮ and allow restricted settings.", Toast.LENGTH_LONG).show()
    }

    Scaffold(topBar = { BackBar("Settings", { nav.popBackStack() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item { SectionTitle("Money") }
            item { NavRow("Categories and budgets", "Set a monthly limit for each category") { nav.navigate("categories") } }
            item { NavRow("Recurring bills", "Rent, internet, subscriptions") { nav.navigate("recurring") } }
            item { NavRow("Accounts and balances", prefs.accounts.joinToString(", ")) { nav.navigate("accounts") } }
            item { NavRow("Savings goals", "Put money aside for something") { nav.navigate("goals") } }
            item { NavRow("Lent and borrowed", "Keep track of who owes whom") { nav.navigate("debts") } }
            item {
                SwitchRow(
                    "Carry over unspent budget",
                    "What's left in a category is added to next month's budget. Going over takes it off.",
                    prefs.rollover,
                ) { on -> repo.prefs.edit { putBoolean("rollover", on) } }
            }
            item { NavRow("Currency", prefs.currency) { editCurrency = true } }
            item {
                NavRow("Quick-add account", (prefs.quickAccount ?: "None") + ", for the widget's second + button and the app icon shortcut") {
                    pickQuick = true
                }
            }
            item {
                NavRow("Budget month starts on", if (prefs.startOfMonthDay == 1) "The 1st" else "Day ${prefs.startOfMonthDay}") {
                    editStartDay = true
                }
            }

            item { SectionTitle("Google Sheet") }
            item {
                NavRow(
                    "Sheet sync",
                    if (prefs.sheetUrl.isBlank()) "Not set up yet"
                    else ((if (prefs.syncHours == 0) "Only when you tap. " else "Every ${prefs.syncHours} hours. ") + prefs.lastSyncMessage).trim(),
                ) { nav.navigate("sheet") }
            }

            item { SectionTitle("Find payments automatically") }
            item {
                NavRow(
                    "Read banking app notifications",
                    if (listenerOn) "On. The banking apps you link are read on the phone."
                    else "Off. Tap to allow Hisaab to read your banking apps' notifications.",
                ) { nav.navigate("detection") }
            }
            item {
                NavRow("Banking apps", "Link HBL, Meezan, JazzCash or any other bank or wallet app, and banks that send email alerts") { nav.navigate("bankapps") }
            }
            item {
                SwitchRow(
                    "Read bank SMS",
                    if (prefs.smsEnabled && !smsGranted) "Off: Android's SMS permission is missing, which happens after a reinstall. Tap to allow it."
                    else "Picks up payment SMS as they arrive. Old messages are never read.",
                    prefs.smsEnabled && smsGranted,
                ) { on ->
                    if (on && !smsGranted) {
                        smsPerm.launch(Manifest.permission.RECEIVE_SMS)
                    } else repo.prefs.edit { putBoolean("smsEnabled", on) }
                }
            }
            item {
                SwitchRow(
                    "Add found payments without asking",
                    "When off, they wait in your inbox for a tap to confirm",
                    prefs.autoAccept,
                ) { on -> repo.prefs.edit { putBoolean("autoAccept", on) } }
            }
            item { NavRow("Detection log and message tester", "See what was read and fix what's missed") { nav.navigate("detection") } }
            item { NavRow("Recycle bin", "Restore deleted payments, tasks and reminders") { nav.navigate("bin") } }

            item { SectionTitle("Privacy") }
            item {
                val canLock = remember { com.hashir.hisaab.AppLock.canUse(ctx) }
                SwitchRow(
                    "Lock the app",
                    if (canLock) "Ask for your fingerprint, face or screen lock when you open Hisaab"
                    else "Set a screen lock on your phone first to use this",
                    prefs.appLock,
                ) { on -> if (!on || canLock) { repo.prefs.edit { putBoolean("appLock", on) }; com.hashir.hisaab.widget.HisaabWidget.refresh(ctx) } }
            }

            item { SectionTitle("Reminders") }
            item { NavRow("Keep Hisaab working", "Battery steps for this phone, so reminders and payment reading aren't put to sleep") { nav.navigate("battery") } }

            item { SectionTitle("Start over") }
            item { NavRow("Start from scratch", "Delete payments, tasks and reminders on this phone. Settings and your Sheet stay") { nav.navigate("reset") } }

            item {
                Text(
                    "Hisaab ${BuildConfigShim.versionName(ctx)}. Your tasks and reminders stay on this phone. " +
                        "Transactions go only to your own Google Sheet.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (pickQuick) AlertDialog(
        onDismissRequest = { pickQuick = false },
        title = { Text("Quick-add account") },
        text = {
            Column {
                prefs.accounts.forEach { a ->
                    TextButton(onClick = {
                        repo.prefs.edit { putString("quickAccount", a) }
                        pickQuick = false
                        com.hashir.hisaab.widget.HisaabWidget.refresh(ctx)
                        com.hashir.hisaab.widget.QuickShortcut.update(ctx)
                    }) { Text(a) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { pickQuick = false }) { Text("Cancel") } },
    )
    if (editCurrency) TextPrompt("Currency label", prefs.currency, onDismiss = { editCurrency = false }) { v ->
        if (v.isNotBlank()) repo.prefs.edit { putString("currency", v) }
    }
    if (editStartDay) TextPrompt("Day of the month your budget starts (1 to 28)", prefs.startOfMonthDay.toString(), numeric = true,
        onDismiss = { editStartDay = false }) { v ->
        v.toIntOrNull()?.let { d -> repo.prefs.edit { putInt("startOfMonthDay", d.coerceIn(1, 28)) } }
    }
}
