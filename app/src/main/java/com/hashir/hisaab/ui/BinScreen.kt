package com.hashir.hisaab.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.hashir.hisaab.data.Money
import com.hashir.hisaab.data.TxnType
import com.hashir.hisaab.repo
import kotlinx.coroutines.launch

/** Everything you deleted in the last 30 days, with Restore and Delete forever. */
@Composable
fun RecycleBinScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    val txns by remember { repo.db.txns().binned() }.collectAsState(initial = emptyList())
    val tasks by remember { repo.db.tasks().binned() }.collectAsState(initial = emptyList())
    val reminders by remember { repo.db.reminders().binned() }.collectAsState(initial = emptyList())
    var askEmpty by remember { mutableStateOf(false) }
    val empty = txns.isEmpty() && tasks.isEmpty() && reminders.isEmpty()

    Scaffold(topBar = {
        BackBar("Recycle bin", { nav.popBackStack() }) {
            if (!empty) TextButton(onClick = { askEmpty = true }) { Text("Empty") }
        }
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                Text(
                    "Deleted payments, tasks and reminders wait here for ${repo.binDays} days, then go for good. " +
                        "A restored payment goes back into your totals and your Google Sheet.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (empty) item { EmptyState("🗑️", "The Recycle bin is empty", "Swipe a row left and tap Delete to move it here.") }

            if (txns.isNotEmpty()) item { SectionTitle("Payments") }
            items(txns, key = { "t" + it.id }) { t ->
                val sign = when (t.type) { TxnType.INCOME -> "+"; TxnType.EXPENSE -> "−"; else -> "" }
                BinRow(
                    title = "$sign${Money.fmt(t.amount, prefs.currency)} · ${t.merchant.ifBlank { t.account }}",
                    sub = "${Fmt.day(t.timestamp)} · deleted ${Fmt.day(t.deletedAt ?: 0)}",
                    onRestore = { scope.launch { repo.restoreTxn(t) } },
                    onForever = { scope.launch { repo.deleteTxnForever(t) } },
                )
            }
            if (tasks.isNotEmpty()) item { SectionTitle("Tasks") }
            items(tasks, key = { "k" + it.id }) { t ->
                BinRow(
                    title = t.title.ifBlank { "Untitled task" },
                    sub = "Deleted ${Fmt.day(t.deletedAt ?: 0)}",
                    onRestore = { scope.launch { repo.restoreTask(t) } },
                    onForever = { scope.launch { repo.deleteTaskForever(t) } },
                )
            }
            if (reminders.isNotEmpty()) item { SectionTitle("Reminders") }
            items(reminders, key = { "r" + it.id }) { r ->
                BinRow(
                    title = r.title.ifBlank { "Reminder" },
                    sub = "${Fmt.dayTime(ctx, r.at)} · deleted ${Fmt.day(r.deletedAt ?: 0)}",
                    onRestore = { scope.launch { repo.restoreReminder(r) } },
                    onForever = { scope.launch { repo.deleteReminderForever(r) } },
                )
            }
            item { Spacer(Modifier.height(48.dp)) }
        }
    }

    if (askEmpty) AlertDialog(
        onDismissRequest = { askEmpty = false },
        title = { Text("Empty the Recycle bin?") },
        text = { Text("Everything in it is deleted for good. This can't be undone.") },
        confirmButton = { TextButton(onClick = { askEmpty = false; scope.launch { repo.emptyBin() } }) { Text("Empty") } },
        dismissButton = { TextButton(onClick = { askEmpty = false }) { Text("Cancel") } },
    )
}

@Composable
private fun BinRow(title: String, sub: String, onRestore: () -> Unit, onForever: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onRestore) { Text("Restore") }
        TextButton(onClick = onForever) { Text("Delete", color = MaterialTheme.colorScheme.error) }
    }
}
