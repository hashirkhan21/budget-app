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

// ---------------- Google Sheet ----------------

@Composable
fun SheetSetupScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    var url by rememberSaveable { mutableStateOf(prefs.sheetUrl) }
    var token by rememberSaveable { mutableStateOf(prefs.sheetToken) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<Backup.Fetched?>(null) }

    fun saveFields() {
        url = com.hashir.hisaab.sync.SheetLink.clean(url)
        repo.prefs.edit { putString("sheetUrl", url); putString("sheetToken", token.trim()) }
        Workers.schedule(ctx)
    }

    Scaffold(topBar = { BackBar("Google Sheet", { nav.popBackStack() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Your transactions are copied to a Google Sheet in your own account. Hisaab sends what changed every few hours " +
                    "when you're online, and brings back UBL payments the Sheet's script finds in your Gmail.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Set up once", fontWeight = FontWeight.SemiBold)
                    Text("1. Make a new Google Sheet, then open Extensions > Apps Script.")
                    Text("2. Paste in the script from SETUP.md, and set your own secret word on the TOKEN line.")
                    Text("3. Deploy > New deployment > Web app. Execute as: Me. Who has access: Anyone.")
                    Text("4. Copy the web app link and your secret word into the boxes below.")
                }
            }
            OutlinedTextField(url, { url = it }, label = { Text("Web app link (script.google.com/macros/s/…/exec)") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(token, { token = it }, label = { Text("Secret word") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Sync", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 3, 6, 12).forEach { h ->
                    FilterChip(prefs.syncHours == h, {
                        repo.prefs.edit { putInt("syncHours", h) }; Workers.schedule(ctx)
                    }, { Text(if (h == 0) "Only when I tap" else "Every $h hours") })
                }
            }
            if (prefs.syncHours == 0) Text("Payments reach the Sheet, and UBL emails reach the app, when you tap Save and sync now.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Full backup", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!prefs.autoBackup, { repo.prefs.edit { putBoolean("autoBackup", false) } }, { Text("Only when I tap") })
                FilterChip(prefs.autoBackup, { repo.prefs.edit { putBoolean("autoBackup", true) } }, { Text("After each sync") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy && url.isNotBlank(), onClick = {
                    saveFields(); busy = true; status = "Syncing…"
                    scope.launch {
                        status = try {
                            val r = withContext(Dispatchers.IO) { SyncEngine(repo).sync() }
                            val msg = r.message()
                            repo.prefs.edit { putLong("lastSyncAt", System.currentTimeMillis()); putString("lastSyncMessage", msg) }
                            msg
                        } catch (e: Exception) { "Didn't work: ${e.message ?: e.javaClass.simpleName}" }
                        busy = false
                    }
                }) { Text("Save and sync now") }
                OutlinedButton(enabled = !busy, onClick = { saveFields(); Toast.makeText(ctx, "Saved", Toast.LENGTH_SHORT).show() }) {
                    Text("Save")
                }
            }
            Text(status ?: prefs.lastSyncMessage.ifBlank { "Not synced yet" }, style = MaterialTheme.typography.bodySmall)
            if (prefs.lastSyncAt > 0) Text("Last successful sync: ${Fmt.dayTime(ctx, prefs.lastSyncAt)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            Text("Full backup", fontWeight = FontWeight.SemiBold)
            Text("Back up now copies everything to a Backup tab in your Sheet: payments, the Recycle bin, " +
                "categories, budgets, accounts and balances, monthly bills, tasks, reminders, goals, lent and borrowed money " +
                "and your settings. With After each sync, it also happens after a sync when something changed. Notification and SMS text stays on the phone.",
                style = MaterialTheme.typography.bodySmall)
            Text(if (prefs.lastBackupAt > 0) "Last backup: ${Fmt.dayTime(ctx, prefs.lastBackupAt)}" else "No backup yet",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (prefs.backupProblem.isNotBlank()) Text("Last automatic backup didn't work: ${friendlyBackupError(prefs.backupProblem)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (prefs.autoBackup && maxOf(prefs.resetAt, prefs.dbSetAsideAt) > prefs.lastBackupAt)
                Text("Automatic backup is waiting, so the full backup in your Sheet isn't replaced by this emptier app. " +
                    "Tap Back up now when you want this phone's data to become the backup.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Button(enabled = !busy && url.isNotBlank(), onClick = {
                saveFields(); busy = true; status = "Backing up…"
                scope.launch {
                    status = try {
                        val info = withContext(Dispatchers.IO) {
                            SyncEngine(repo).sync()
                            Backup(repo).save()!!
                        }
                        "Backed up ${info.counts.values.sum()} items to your Sheet"
                    } catch (e: Exception) { "Didn't work: ${friendlyBackupError(e.message ?: e.javaClass.simpleName)}" }
                    busy = false
                }
            }) { Text("Back up now") }
            HorizontalDivider()
            Text("New phone or reinstalled?", fontWeight = FontWeight.SemiBold)
            Text("Restore everything replaces what's in the app with the backup in your Sheet. " +
                "Payments synced after that backup are brought back too.",
                style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy && url.isNotBlank(), onClick = {
                    saveFields(); busy = true; status = "Reading the backup…"
                    scope.launch {
                        try {
                            val f = withContext(Dispatchers.IO) { Backup(repo).fetch() }
                            if (f.isEmpty) status = "Your Sheet has no backup yet. Tap Back up now on the phone that has your data."
                            else { found = f; status = null }
                        } catch (e: Exception) { status = "Didn't work: ${friendlyBackupError(e.message ?: e.javaClass.simpleName)}" }
                        busy = false
                    }
                }) { Text("Restore everything") }
                OutlinedButton(enabled = !busy && url.isNotBlank(), onClick = {
                    saveFields(); busy = true
                    scope.launch {
                        status = try {
                            val n = withContext(Dispatchers.IO) { SyncEngine(repo).restore() }
                            "Brought back $n transaction${if (n == 1) "" else "s"}"
                        } catch (e: Exception) { "Didn't work: ${e.message}" }
                        busy = false
                    }
                }) { Text("Payments only") }
            }
        }
    }
    found?.let { f ->
        AlertDialog(
            onDismissRequest = { found = null },
            title = { Text("Restore this backup?") },
            text = {
                Text((if (f.at > 0) "Saved ${Fmt.dayTime(ctx, f.at)}.\n" else "") +
                    "${f.count("txn")} payments, ${f.count("category")} categories, ${f.count("account")} accounts, " +
                    "${f.count("recurring")} monthly bills, ${f.count("task")} tasks, ${f.count("reminder")} reminders, " +
                    "${f.count("goal")} goals and ${f.count("debt")} lent or borrowed.\n\n" +
                    "This replaces what's in the app now. Anything added here that isn't in the Sheet yet will be lost.")
            },
            confirmButton = {
                TextButton(onClick = {
                    found = null; busy = true; status = "Restoring…"
                    scope.launch {
                        status = try {
                            val r = withContext(Dispatchers.IO) { Backup(repo).restore(f) }
                            Workers.schedule(ctx)
                            if (r.problem == null) "Restored. ${r.count} payments and everything else are back."
                            else "Restored the backup (${r.count} payments), but payments synced after it couldn't be added: " +
                                "${friendlyBackupError(r.problem)}. Tap Payments only to try again."
                        } catch (e: Exception) { "Didn't work: ${e.message ?: e.javaClass.simpleName}" }
                        busy = false
                    }
                }) { Text("Replace and restore") }
            },
            dismissButton = { TextButton(onClick = { found = null }) { Text("Cancel") } },
        )
    }
}

/** The Sheet's script answers "Unknown action" when it's older than this version of the app. */
private fun friendlyBackupError(msg: String): String =
    if (msg.contains("Unknown action", true))
        "the script in your Sheet needs updating. Paste the new Code.gs from SETUP.md and deploy a new version."
    else msg
