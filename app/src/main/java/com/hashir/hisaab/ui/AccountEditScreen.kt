package com.hashir.hisaab.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.hashir.hisaab.data.Budgets
import com.hashir.hisaab.data.Money
import com.hashir.hisaab.repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The route for one account's settings. */
fun accountRoute(name: String) = "account/" + Uri.encode(name)

/**
 * Everything about one wallet or bank account in one place: its name, balance, the apps, SMS senders and
 * alert emails that feed it, its latest payments, and removing it.
 */
@Composable
fun AccountEditScreen(nav: NavHostController, name: String) {
    val ctx = LocalContext.current
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    val net by remember { repo.db.txns().netByAccount() }.collectAsState(initial = emptyList())
    val tIn by remember { repo.db.txns().transfersIn() }.collectAsState(initial = emptyList())
    val recent by remember(name) { repo.db.txns().recentFor(name) }.collectAsState(initial = emptyList())
    val cats by remember { repo.db.categories().all() }.collectAsState(initial = emptyList())
    val catMap = cats.associateBy { it.id }
    val balance = Budgets.balances(prefs.accounts, prefs.openingBalances, net, tIn).toMap()[name] ?: 0L
    var labels by remember { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(prefs.watchedApps) {
        labels = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            prefs.watchedApps.keys.associateWith { pkg ->
                try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
            }
        }
    }

    var newName by rememberSaveable(name) { mutableStateOf(name) }
    var setting by remember { mutableStateOf(false) }
    var sender by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var askRemove by remember { mutableStateOf(false) }

    if (name !in prefs.accounts) {
        Scaffold(topBar = { BackBar("Account", { nav.popBackStack() }) }) { pad ->
            Text("This account isn't on your list any more.", Modifier.padding(pad).padding(16.dp))
        }
        return
    }
    val isDefault = prefs.accounts.firstOrNull() == name
    val apps = prefs.watchedApps.filterValues { it == name }.keys.toList()
    val senders = prefs.smsSenders.filterValues { it == name }.keys.toList()
    val emails = prefs.emailSources.filterValues { it == name }.keys.toList()

    Scaffold(topBar = { BackBar(name, { nav.popBackStack() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Balance", style = MaterialTheme.typography.labelLarge)
                    Text(Money.fmt(balance, prefs.currency), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { setting = true }) { Text("Set balance") }
                        if (!isDefault) OutlinedButton(onClick = { scope.launch { repo.makeDefaultAccount(name) } }) { Text("Make default") }
                    }
                    if (isDefault) Text("This is the account picked first when you add something.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            item { SectionTitle("Name") }
            item {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newName, { newName = it.replace("|", "").replace("=", "") }, singleLine = true,
                        label = { Text("Name") }, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Button(enabled = newName.trim().isNotEmpty() && newName.trim() != name, onClick = {
                        val n = newName.trim()
                        scope.launch {
                            if (repo.renameAccount(name, n)) {
                                nav.popBackStack()
                                nav.navigate(accountRoute(n))
                            } else Toast.makeText(ctx, "That name is empty or already used", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("Rename") }
                }
            }
            item {
                Text("Renaming changes it on all its payments, bills, apps and senders too.",
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            item { SectionTitle("Apps that feed it") }
            if (apps.isEmpty()) item {
                Text("No app is linked. Payments from its app's notifications won't be added here.",
                    Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(apps, key = { "app-$it" }) { pkg ->
                ListItem(
                    headlineContent = { Text(labels[pkg] ?: pkg) },
                    trailingContent = {
                        TextButton(onClick = { repo.prefs.setWatchedApps(prefs.watchedApps - pkg) }) { Text("Unlink") }
                    },
                )
            }
            item {
                TextButton(onClick = { nav.navigate("bankapps") }, Modifier.padding(horizontal = 8.dp)) { Text("Link an app") }
            }

            item { SectionTitle("SMS senders") }
            item {
                Text("SMS from these senders always go to $name. Use the name or number the bank's SMS comes from, like 8558 or HBL.",
                    Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(senders, key = { "sms-$it" }) { s ->
                ListItem(
                    headlineContent = { Text(s) },
                    trailingContent = { TextButton(onClick = { repo.prefs.setSmsSenders(prefs.smsSenders - s) }) { Text("Remove") } },
                )
            }
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(sender, { sender = it.replace("=", "").replace("\n", "") }, singleLine = true,
                        label = { Text("Sender") }, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Button(enabled = sender.trim().length >= 2, onClick = {
                        repo.prefs.setSmsSenders(prefs.smsSenders + (sender.trim() to name)); sender = ""
                    }) { Text("Add") }
                }
            }

            item { SectionTitle("Alert emails") }
            items(emails, key = { "mail-$it" }) { s ->
                ListItem(
                    headlineContent = { Text(s) },
                    trailingContent = { TextButton(onClick = { repo.prefs.setEmailSources(prefs.emailSources - s) }) { Text("Remove") } },
                )
            }
            item {
                val e = email.trim().removePrefix("@").lowercase()
                val ok = Regex("^[a-z0-9._+-]+(@[a-z0-9.-]+)?$").matches(e) && '.' in e && e.length in 3..80
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(email, { email = it }, singleLine = true, isError = email.isNotBlank() && !ok,
                            label = { Text("Sender's email or domain") }, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Button(enabled = ok, onClick = { repo.prefs.setEmailSources(prefs.emailSources + (e to name)); email = "" }) { Text("Add") }
                    }
                    Text("For banks that email you about payments. Your Sheet reads these emails and the next sync brings them here.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            item { SectionTitle("Latest payments") }
            if (recent.isEmpty()) item {
                Text("Nothing yet.", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(recent, key = { "t-" + it.id }) { t -> TxnRow(t, catMap, prefs.currency, showDate = true) { ui.openTxn(t, false) } }

            item {
                Column(Modifier.padding(16.dp)) {
                    Button(
                        enabled = prefs.accounts.size > 1,
                        onClick = { askRemove = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) { Text("Remove $name") }
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }

    if (setting) TextPrompt("How much is in $name right now?", formatPlain(balance), numeric = true,
        onDismiss = { setting = false }) { v ->
        val want = Money.parse(v) ?: return@TextPrompt
        val counted = balance - (prefs.openingBalances[name] ?: 0L)
        scope.launch { repo.setOpening(name, want - counted) }
    }
    if (askRemove) AlertDialog(
        onDismissRequest = { askRemove = false },
        title = { Text("Remove $name?") },
        text = { Text("It leaves your list. Its past payments keep its name, and its apps and SMS senders are unlinked.") },
        confirmButton = {
            TextButton(onClick = {
                askRemove = false
                scope.launch {
                    val why = repo.removeAccount(name)
                    if (why == null) nav.popBackStack() else problem = why
                }
            }) { Text("Remove") }
        },
        dismissButton = { TextButton(onClick = { askRemove = false }) { Text("Cancel") } },
    )
    problem?.let { msg ->
        AlertDialog(
            onDismissRequest = { problem = null },
            confirmButton = { TextButton(onClick = { problem = null }) { Text("OK") } },
            title = { Text("Can't remove this account yet") },
            text = { Text(msg) },
        )
    }
}
