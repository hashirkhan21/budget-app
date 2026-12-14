package com.hashir.hisaab.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.navigation.NavHostController
import com.hashir.hisaab.detect.BankCatalog
import com.hashir.hisaab.repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An app on the phone that has an icon in the app drawer. */
private class PhoneApp(val pkg: String, val label: String, val icon: ImageBitmap?, val bank: BankCatalog.Bank?)

/**
 * Pick which banking and wallet apps Hisaab reads, and which account each one is.
 * Banks it recognises are listed first; any other app can be found by name.
 */
@Composable
fun BankAppsScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    val apps by produceState<List<PhoneApp>?>(null) {
        value = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                .distinctBy { it.activityInfo.packageName }
                .filter { it.activityInfo.packageName != ctx.packageName }
                .map { ri ->
                    val pkg = ri.activityInfo.packageName
                    val label = ri.loadLabel(pm).toString()
                    val icon = try { ri.loadIcon(pm).toBitmap(96, 96).asImageBitmap() } catch (_: Exception) { null }
                    PhoneApp(pkg, label, icon, BankCatalog.match(pkg, label))
                }
                .sortedBy { it.label.lowercase() }
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var picking by remember { mutableStateOf<PhoneApp?>(null) }
    var removing by remember { mutableStateOf<String?>(null) }
    val watched = prefs.watchedApps

    Scaffold(topBar = { BackBar("Banking apps", { nav.popBackStack() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                Text(
                    "Hisaab reads payment notifications only from the apps linked here, and adds each payment to the " +
                        "account you pick. Everything is read on the phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }

            item { SectionTitle("Linked") }
            if (watched.isEmpty()) item {
                Text("No apps linked yet.", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(watched.entries.toList(), key = { "w-" + it.key }) { (pkg, account) ->
                val app = apps?.firstOrNull { it.pkg == pkg }
                AppRow(
                    icon = app?.icon,
                    title = app?.label ?: pkg,
                    subtitle = if (app == null) "Not installed · goes to $account" else "Goes to $account",
                ) {
                    TextButton(onClick = {
                        picking = app ?: PhoneApp(pkg, pkg, null, BankCatalog.match(pkg, pkg))
                    }) { Text("Change") }
                    TextButton(onClick = { removing = pkg }) { Text("Remove") }
                }
            }

            val list = apps
            if (list == null) {
                item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            } else {
                val banks = list.filter { it.bank != null && it.pkg !in watched }
                item { SectionTitle("Banking apps on your phone") }
                if (banks.isEmpty()) item {
                    Text(
                        "No other bank or wallet apps found. If yours isn't recognised, search for it below.",
                        Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(banks, key = { "b-" + it.pkg }) { app ->
                    AppRow(app.icon, app.label, "Looks like ${app.bank!!.account}") {
                        Button(onClick = { picking = app }) { Text("Link") }
                    }
                }

                item { SectionTitle("Any other app") }
                item {
                    OutlinedTextField(
                        query, { query = it }, label = { Text("Search apps by name") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    )
                }
                if (query.isNotBlank()) {
                    val found = list.filter {
                        it.pkg !in watched && it.bank == null &&
                            (it.label.contains(query.trim(), true) || it.pkg.contains(query.trim(), true))
                    }
                    if (found.isEmpty()) item {
                        Text("No app with that name.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(found, key = { "o-" + it.pkg }) { app ->
                        AppRow(app.icon, app.label, app.pkg) {
                            OutlinedButton(onClick = { picking = app }) { Text("Link") }
                        }
                    }
                }
            }
            item {
                Text(
                    "After linking, make a small payment or wait for the next one, then check Settings > Find payments to " +
                        "see that it was read. If it isn't, copy it from the log there and send it over.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }

    picking?.let { app ->
        val suggested = watched[app.pkg] ?: app.bank?.account ?: app.label
        var newName by remember(app.pkg) { mutableStateOf(suggested) }
        val existing = prefs.accounts.firstOrNull { it.equals(newName.trim(), true) }
        AlertDialog(
            onDismissRequest = { picking = null },
            title = { Text("Which account is ${app.label}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Payments it shows go to this account.", style = MaterialTheme.typography.bodySmall)
                    prefs.accounts.forEach { a ->
                        TextButton(onClick = {
                            repo.prefs.setWatchedApps(watched + (app.pkg to a))
                            Toast.makeText(ctx, "${app.label} linked to $a", Toast.LENGTH_SHORT).show()
                            picking = null
                        }) { Text(a, fontWeight = if (a == existing) FontWeight.SemiBold else FontWeight.Normal) }
                    }
                    OutlinedTextField(newName, { newName = it }, label = { Text("Or a new account") }, singleLine = true)
                }
            },
            confirmButton = {
                val name = newName.trim().replace("|", "")
                TextButton(
                    enabled = name.isNotEmpty(),
                    onClick = {
                        scope.launch {
                            val account = existing ?: name.also { repo.addAccount(it) }
                            repo.prefs.setWatchedApps(repo.prefs.now.watchedApps + (app.pkg to account))
                            Toast.makeText(ctx, "${app.label} linked to $account", Toast.LENGTH_SHORT).show()
                            picking = null
                        }
                    },
                ) { Text(if (existing != null) "Use $existing" else "Add $name") }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text("Cancel") } },
        )
    }

    removing?.let { pkg ->
        val label = apps?.firstOrNull { it.pkg == pkg }?.label ?: pkg
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Stop reading $label?") },
            text = { Text("Payments already added stay. New notifications from this app are ignored.") },
            confirmButton = {
                TextButton(onClick = { repo.prefs.setWatchedApps(watched - pkg); removing = null }) { Text("Stop reading") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AppRow(icon: ImageBitmap?, title: String, subtitle: String, actions: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) Image(icon, null, Modifier.size(40.dp)) else Spacer(Modifier.size(40.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        actions()
    }
}
