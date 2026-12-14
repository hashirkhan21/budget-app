package com.hashir.hisaab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.hashir.hisaab.repo
import com.hashir.hisaab.sync.Backup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The word to type before Start from scratch deletes anything. */
private const val RESET_WORD = "DELETE"

@Composable
fun ResetScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    Scaffold(topBar = { BackBar("Start from scratch", { nav.popBackStack() }) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("This empties the app on this phone so you can start again.", fontWeight = FontWeight.SemiBold)
            Text(
                "Deleted: every payment (and the Recycle bin), tasks, reminders, savings goals, lent and borrowed money, " +
                    "and the What was read list.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Kept: your settings, the Sheet link, which banking apps are read, accounts and starting amounts, " +
                    "categories with their budgets, monthly bills and the payee categories the app has learned.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Your Google Sheet isn't changed. Automatic backup waits until you tap Back up now, so the backup in " +
                    "your Sheet stays as it is and Restore everything can still bring it all back.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (prefs.sheetUrl.isNotBlank()) {
                Text(
                    if (prefs.lastBackupAt > 0) "Last full backup: ${Fmt.dayTime(ctx, prefs.lastBackupAt)}" else "No full backup yet",
                    style = MaterialTheme.typography.labelLarge,
                )
                OutlinedButton(enabled = !busy, onClick = {
                    busy = true; status = "Backing up…"
                    scope.launch {
                        status = try {
                            val info = withContext(Dispatchers.IO) { Backup(repo).save()!! }
                            "Backed up ${info.counts["txn"] ?: 0} payments and everything else."
                        } catch (e: Exception) { "Backup didn't work: ${e.message ?: e.javaClass.simpleName}" }
                        busy = false
                    }
                }) { Text("Back up now first") }
            } else {
                Text("There's no Sheet linked, so nothing deleted here can be brought back.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            OutlinedTextField(
                value = typed, onValueChange = { typed = it },
                label = { Text("Type $RESET_WORD to confirm") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                enabled = !busy && typed.trim().equals(RESET_WORD, ignoreCase = true),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError,
                ),
                onClick = {
                    busy = true; status = "Deleting…"
                    scope.launch {
                        status = try {
                            withContext(Dispatchers.IO) { repo.resetData() }
                            typed = ""
                            "Done. The app is empty and ready to start again."
                        } catch (e: Exception) { "Didn't work: ${e.message ?: e.javaClass.simpleName}" }
                        busy = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Delete everything on this phone") }
            status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
