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

private val palette = listOf(
    0xFFE57373, 0xFFF06292, 0xFFBA68C8, 0xFF7986CB, 0xFF64B5F6, 0xFF4DD0E1,
    0xFF4DB6AC, 0xFF81C784, 0xFFDCE775, 0xFFFFD54F, 0xFFFFB74D, 0xFFA1887F, 0xFF90A4AE,
)

/** Re-reads a value whenever the screen comes back into view (for example after visiting system settings). */
@Composable
private fun <T> rememberOnResume(read: () -> T): T {
    var v by remember { mutableStateOf(read()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { v = read() }
    }
    return v
}

fun hasNotificationAccess(ctx: Context) =
    NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

private fun Context.tryStart(vararg intents: Intent): Boolean {
    for (i in intents) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) { }
    }
    Toast.makeText(this, "Couldn't open that screen on this phone", Toast.LENGTH_SHORT).show()
    return false
}

private fun Context.appDetails() =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

@Composable
private fun NavRow(title: String, sub: String? = null, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (sub != null) { { Text(sub) } } else null,
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun SwitchRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (sub != null) { { Text(sub) } } else null,
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
    )
}

@Composable
private fun TextPrompt(title: String, initial: String, numeric: Boolean = false, onDismiss: () -> Unit, onSave: (String) -> Unit) {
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
    val listenerOn = rememberOnResume { hasNotificationAccess(ctx) }
    val smsPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        repo.prefs.edit { putBoolean("smsEnabled", granted) }
        if (!granted) Toast.makeText(ctx, "SMS permission wasn't given. See the Xiaomi steps if it's greyed out.", Toast.LENGTH_LONG).show()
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
                    "Read bank SMS", "Picks up payment SMS as they arrive. Old messages are never read.",
                    prefs.smsEnabled,
                ) { on ->
                    if (on && ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECEIVE_SMS) != PackageManager.PERMISSION_GRANTED) {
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
            item { NavRow("Keep reminders on time on Xiaomi", "Autostart, battery saver and notification steps") { nav.navigate("battery") } }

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

    if (editCurrency) TextPrompt("Currency label", prefs.currency, onDismiss = { editCurrency = false }) { v ->
        if (v.isNotBlank()) repo.prefs.edit { putString("currency", v) }
    }
    if (editStartDay) TextPrompt("Day of the month your budget starts (1 to 28)", prefs.startOfMonthDay.toString(), numeric = true,
        onDismiss = { editStartDay = false }) { v ->
        v.toIntOrNull()?.let { d -> repo.prefs.edit { putInt("startOfMonthDay", d.coerceIn(1, 28)) } }
    }
}

// ---------------- Categories ----------------

@Composable
fun CategoriesScreen(nav: NavHostController) {
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    val cats by remember { repo.db.categories().all() }.collectAsState(initial = emptyList())
    val groups by remember { repo.db.groups().all() }.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<Category?>(null) }
    var editingGroup by remember { mutableStateOf<CategoryGroup?>(null) }
    Scaffold(
        topBar = { BackBar("Categories and budgets", { nav.popBackStack() }) },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editing = Category(name = "", emoji = "🏷️", color = palette[cats.size % palette.size], sortOrder = cats.size)
            }) { Icon(Icons.Filled.Add, "New category") }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            val total = cats.filter { !it.isIncome }.sumOf { it.budget }
            item {
                Text(
                    if (total > 0) "Monthly budget across categories: ${Money.fmt(total, prefs.currency)}"
                    else "Tap a category to give it a monthly budget. You'll get a heads-up at 80% and when you go over.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
                )
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Main categories", Modifier.weight(1f))
                    TextButton(onClick = {
                        editingGroup = CategoryGroup(name = "", color = palette[groups.size % palette.size], sortOrder = groups.size)
                    }, modifier = Modifier.padding(end = 8.dp)) { Text("New main category") }
                }
            }
            if (groups.isEmpty()) item {
                Text(
                    "A main category holds other categories, like Office with office travel and office food under it. " +
                        "The dashboard then shows totals for each main category.",
                    Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            groups.forEach { g ->
                item(key = "g${g.id}") {
                    val subs = cats.filter { it.groupId == g.id }
                    val budget = subs.sumOf { it.budget }
                    ListItem(
                        leadingContent = { EmojiDot(g.emoji, Color(g.color)) },
                        headlineContent = { Text(g.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = {
                            Text(buildString {
                                append(if (subs.isEmpty()) "No categories linked yet" else "${subs.size} categor${if (subs.size == 1) "y" else "ies"}")
                                if (budget > 0) append(" · budget ${Money.fmt(budget, prefs.currency)}")
                            })
                        },
                        modifier = Modifier.clickable { editingGroup = g },
                    )
                }
                items(cats.filter { it.groupId == g.id }, key = { "c${it.id}" }) { c ->
                    Box(Modifier.padding(start = 32.dp)) { CatRow(c, prefs.currency) { editing = c } }
                }
            }
            item { SectionTitle("Spending") }
            items(cats.filter { !it.isIncome && (it.groupId == null || groups.none { g -> g.id == it.groupId }) }, key = { it.id }) { c ->
                CatRow(c, prefs.currency) { editing = c }
            }
            item { SectionTitle("Income") }
            items(cats.filter { it.isIncome && (it.groupId == null || groups.none { g -> g.id == it.groupId }) }, key = { it.id }) { c ->
                CatRow(c, prefs.currency) { editing = c }
            }
            item { Spacer(Modifier.height(96.dp)) }
        }
    }
    editing?.let { c ->
        CategoryDialog(c, groups, onDismiss = { editing = null },
            onSave = { scope.launch { repo.db.categories().upsert(it) } },
            onDelete = {
                scope.launch {
                    repo.db.categories().clearFromTxns(c.id, System.currentTimeMillis())
                    repo.db.rules().deleteForCategory(c.id)
                    repo.db.recurring().unlinkCategory(c.id)
                    repo.db.categories().delete(c)
                }
            })
    }
    editingGroup?.let { g ->
        GroupDialog(g, cats, onDismiss = { editingGroup = null },
            onSave = { saved, linked ->
                scope.launch {
                    val id = if (saved.id == 0L) repo.db.groups().upsert(saved) else { repo.db.groups().upsert(saved); saved.id }
                    cats.forEach { c ->
                        val want = c.id in linked
                        if (want && c.groupId != id) repo.db.categories().upsert(c.copy(groupId = id))
                        if (!want && c.groupId == id) repo.db.categories().upsert(c.copy(groupId = null))
                    }
                }
            },
            onDelete = { scope.launch { repo.db.groups().unlink(g.id); repo.db.groups().delete(g) } })
    }
}

@Composable
private fun CatRow(c: Category, cur: String, onClick: () -> Unit) {
    ListItem(
        leadingContent = { EmojiDot(c.emoji, Color(c.color)) },
        headlineContent = { Text(c.name) },
        supportingContent = { if (!c.isIncome) Text(if (c.budget > 0) "Budget ${Money.fmt(c.budget, cur)} a month" else "No budget") },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun GroupDialog(
    g: CategoryGroup, cats: List<Category>, onDismiss: () -> Unit,
    onSave: (CategoryGroup, Set<Long>) -> Unit, onDelete: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(g.name) }
    var emoji by rememberSaveable { mutableStateOf(g.emoji) }
    var color by rememberSaveable { mutableStateOf(g.color) }
    var linked by remember { mutableStateOf(cats.filter { g.id != 0L && it.groupId == g.id }.map { it.id }.toSet()) }
    var askDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (g.id == 0L) "New main category" else "Edit main category") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(emoji, { emoji = it.take(4) }, label = { Text("Icon") }, singleLine = true,
                        modifier = Modifier.width(80.dp))
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(name, { name = it }, label = { Text("Name, like Office") }, singleLine = true)
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    palette.forEach { p ->
                        Box(
                            Modifier.size(28.dp).background(Color(p), CircleShape)
                                .then(if (p == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                .clickable { color = p }
                        )
                    }
                }
                Text("Categories under it", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                Text("Tip: make separate categories like \"Office travel\" and \"Office food\" so they don't mix with your personal ones.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    cats.forEach { c ->
                        FilterChip(c.id in linked, {
                            linked = if (c.id in linked) linked - c.id else linked + c.id
                        }, { Text("${c.emoji} ${c.name}") })
                    }
                }
                if (g.id != 0L) TextButton(onClick = { askDelete = true }) { Text("Delete main category", color = ExpenseRed) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(g.copy(name = name.trim(), emoji = emoji.ifBlank { "🗂️" }, color = color), linked)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (askDelete) AlertDialog(
        onDismissRequest = { askDelete = false },
        title = { Text("Delete ${g.name}?") },
        text = { Text("Its categories and their transactions stay. They just won't be grouped any more.") },
        confirmButton = { TextButton(onClick = { onDelete(); askDelete = false; onDismiss() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Cancel") } },
    )
}

@Composable
private fun CategoryDialog(c: Category, groups: List<CategoryGroup>, onDismiss: () -> Unit, onSave: (Category) -> Unit, onDelete: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(c.name) }
    var emoji by rememberSaveable { mutableStateOf(c.emoji) }
    var budget by rememberSaveable { mutableStateOf(if (c.budget > 0) formatPlain(c.budget) else "") }
    var color by rememberSaveable { mutableStateOf(c.color) }
    var income by rememberSaveable { mutableStateOf(c.isIncome) }
    var groupId by rememberSaveable { mutableStateOf(c.groupId) }
    var askDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (c.id == 0L) "New category" else "Edit category") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(emoji, { emoji = it.take(4) }, label = { Text("Icon") }, singleLine = true,
                        modifier = Modifier.width(80.dp))
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!income, { income = false }, { Text("Spending") })
                    FilterChip(income, { income = true }, { Text("Income") })
                }
                if (!income) OutlinedTextField(
                    budget, { s -> budget = s.filter { it.isDigit() || it == '.' } },
                    label = { Text("Monthly budget (leave empty for none)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (groups.isNotEmpty()) {
                    Text("Main category", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(groupId == null, { groupId = null }, { Text("None") })
                        groups.forEach { g -> FilterChip(groupId == g.id, { groupId = g.id }, { Text("${g.emoji} ${g.name}") }) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    palette.forEach { p ->
                        Box(
                            Modifier.size(28.dp).background(Color(p), CircleShape)
                                .then(if (p == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                .clickable { color = p }
                        )
                    }
                }
                if (c.id != 0L) TextButton(onClick = { askDelete = true }) { Text("Delete category", color = ExpenseRed) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(c.copy(name = name.trim(), emoji = emoji.ifBlank { "🏷️" }, color = color, isIncome = income,
                    budget = if (income) 0.0 else Money.parse(budget) ?: 0.0, groupId = groupId))
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (askDelete) AlertDialog(
        onDismissRequest = { askDelete = false },
        title = { Text("Delete ${c.name}?") },
        text = { Text("Its transactions stay, without a category.") },
        confirmButton = { TextButton(onClick = { onDelete(); askDelete = false; onDismiss() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Cancel") } },
    )
}

// ---------------- Recurring bills ----------------

@Composable
fun RecurringScreen(nav: NavHostController) {
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    val list by remember { repo.db.recurring().all() }.collectAsState(initial = emptyList())
    val cats by remember { repo.db.categories().all() }.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<Recurring?>(null) }
    Scaffold(
        topBar = { BackBar("Recurring bills", { nav.popBackStack() }) },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editing = Recurring(name = "", amount = 0.0, dayOfMonth = 1, account = prefs.accounts.firstOrNull() ?: "Cash")
            }) { Icon(Icons.Filled.Add, "New recurring bill") }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                Text(
                    "Each month on the due day, the bill is added for you (or waits in your inbox), and you get a reminder before it's due.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (list.isEmpty()) item { EmptyState("🔁", "No recurring bills", "Add rent, internet, phone or subscriptions.") }
            items(list, key = { it.id }) { r ->
                val c = cats.firstOrNull { it.id == r.categoryId }
                ListItem(
                    leadingContent = { EmojiDot(c?.emoji ?: "🔁", c?.let { Color(it.color) } ?: Color.Gray) },
                    headlineContent = { Text(r.name) },
                    supportingContent = {
                        Text("${Money.fmt(r.amount, prefs.currency)} on day ${r.dayOfMonth} · ${r.account}" +
                            if (!r.active) " · Paused" else "")
                    },
                    modifier = Modifier.clickable { editing = r },
                )
            }
        }
    }
    editing?.let { r ->
        RecurringDialog(r, cats, prefs.accounts, onDismiss = { editing = null },
            onSave = { scope.launch { repo.db.recurring().upsert(it) } },
            onDelete = { scope.launch { repo.db.recurring().delete(r) } })
    }
}

@Composable
private fun RecurringDialog(
    r: Recurring, cats: List<Category>, accounts: List<String>,
    onDismiss: () -> Unit, onSave: (Recurring) -> Unit, onDelete: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(r.name) }
    var amount by rememberSaveable { mutableStateOf(if (r.amount > 0) formatPlain(r.amount) else "") }
    var type by rememberSaveable { mutableStateOf(r.type) }
    var catId by rememberSaveable { mutableStateOf(r.categoryId) }
    var account by rememberSaveable { mutableStateOf(r.account) }
    var day by rememberSaveable { mutableStateOf(r.dayOfMonth.toString()) }
    var remind by rememberSaveable { mutableIntStateOf(r.remindDaysBefore) }
    var auto by rememberSaveable { mutableStateOf(r.autoAdd) }
    var active by rememberSaveable { mutableStateOf(r.active) }
    val valid = name.isNotBlank() && (Money.parse(amount) ?: 0.0) > 0 && (day.toIntOrNull() ?: 0) in 1..31
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (r.id == 0L) "New recurring bill" else "Edit recurring bill") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name, like Rent or Internet") }, singleLine = true)
                OutlinedTextField(amount, { s -> amount = s.filter { it.isDigit() || it == '.' } }, label = { Text("Amount") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(day, { s -> day = s.filter { it.isDigit() }.take(2) }, label = { Text("Day of the month it's due") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(type == TxnType.EXPENSE, { type = TxnType.EXPENSE; catId = null }, { Text("Bill") })
                    FilterChip(type == TxnType.INCOME, { type = TxnType.INCOME; catId = null }, { Text("Income") })
                }
                Text("Category", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cats.filter { it.isIncome == (type == TxnType.INCOME) }.forEach { c ->
                        FilterChip(catId == c.id, { catId = c.id }, { Text("${c.emoji} ${c.name}") })
                    }
                }
                Text("Paid from", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    accounts.forEach { a -> FilterChip(account == a, { account = a }, { Text(a) }) }
                }
                Text("Remind me", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "No reminder", 1 to "1 day before", 3 to "3 days before", 7 to "A week before").forEach { (d, l) ->
                        FilterChip(remind == d, { remind = d }, { Text(l) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Add it automatically on the day", Modifier.weight(1f))
                    Switch(auto, { auto = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Active", Modifier.weight(1f))
                    Switch(active, { active = it })
                }
                if (r.id != 0L) TextButton(onClick = { onDelete(); onDismiss() }) { Text("Delete", color = ExpenseRed) }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                onSave(r.copy(name = name.trim(), amount = Money.parse(amount) ?: 0.0, type = type, categoryId = catId,
                    account = account, dayOfMonth = day.toInt().coerceIn(1, 31), remindDaysBefore = remind,
                    autoAdd = auto, active = active))
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------- Accounts ----------------

@Composable
fun AccountsScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    var newName by rememberSaveable { mutableStateOf("") }
    val net by remember { repo.db.txns().netByAccount() }.collectAsState(initial = emptyList())
    val tIn by remember { repo.db.txns().transfersIn() }.collectAsState(initial = emptyList())
    val balances = Budgets.balances(prefs.accounts, prefs.openingBalances, net, tIn).toMap()
    var setting by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<String?>(null) }
    Scaffold(topBar = { BackBar("Accounts", { nav.popBackStack() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                Text("The first account is picked by default when you add something. " +
                    "Tap an account to enter what's in it now, and Hisaab keeps its balance up to date from there. " +
                    "Renaming an account renames it on all its payments too.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
            items(prefs.accounts) { a ->
                val i = prefs.accounts.indexOf(a)
                ListItem(
                    headlineContent = { Text(a) },
                    supportingContent = { Text("Balance " + Money.fmt(balances[a] ?: 0.0, prefs.currency)) },
                    modifier = Modifier.clickable { setting = a },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (i > 0) TextButton(onClick = { scope.launch { repo.makeDefaultAccount(a) } }) { Text("Default") }
                            IconButton(onClick = { renaming = a }) { Icon(Icons.Filled.Edit, "Rename $a") }
                            IconButton(onClick = { scope.launch { repo.removeAccount(a) } }, enabled = prefs.accounts.size > 1) {
                                Icon(Icons.Filled.Delete, "Remove $a")
                            }
                        }
                    },
                )
            }
            item {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newName, { newName = it.replace("|", "") }, label = { Text("New account") },
                        singleLine = true, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Button(enabled = newName.isNotBlank() && prefs.accounts.none { it.equals(newName.trim(), true) }, onClick = {
                        val n = newName.trim(); newName = ""
                        scope.launch { repo.addAccount(n) }
                    }) { Text("Add") }
                }
            }
        }
    }
    setting?.let { a ->
        TextPrompt("How much is in $a right now?", formatPlain(balances[a] ?: 0.0), numeric = true,
            onDismiss = { setting = null }) { v ->
            val want = Money.parse(v) ?: return@TextPrompt
            val counted = (balances[a] ?: 0.0) - (prefs.openingBalances[a] ?: 0.0)
            scope.launch { repo.setOpening(a, want - counted) }
        }
    }
    renaming?.let { a ->
        TextPrompt("New name for $a", a, onDismiss = { renaming = null }) { v ->
            scope.launch {
                if (!repo.renameAccount(a, v)) Toast.makeText(ctx, "That name is empty or already used", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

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
                FilterChip(prefs.autoBackup, { repo.prefs.edit { putBoolean("autoBackup", true) } }, { Text("Once a day") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy && url.isNotBlank(), onClick = {
                    saveFields(); busy = true; status = "Syncing…"
                    scope.launch {
                        status = try {
                            val r = withContext(Dispatchers.IO) { SyncEngine(repo).sync() }
                            val msg = "Synced. Sent ${r.pushed} change${if (r.pushed == 1) "" else "s"}" +
                                if (r.imported > 0) ", ${r.imported} new from email" else ""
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
                "and your settings. With Once a day, it also happens after a sync. Notification and SMS text stays on the phone.",
                style = MaterialTheme.typography.bodySmall)
            Text(if (prefs.lastBackupAt > 0) "Last backup: ${Fmt.dayTime(ctx, prefs.lastBackupAt)}" else "No backup yet",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (prefs.backupProblem.isNotBlank()) Text("Last automatic backup didn't work: ${friendlyBackupError(prefs.backupProblem)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Button(enabled = !busy && url.isNotBlank(), onClick = {
                saveFields(); busy = true; status = "Backing up…"
                scope.launch {
                    status = try {
                        val info = withContext(Dispatchers.IO) {
                            SyncEngine(repo).sync()
                            Backup(repo).save()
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
                            val n = withContext(Dispatchers.IO) { Backup(repo).restore(f) }
                            Workers.schedule(ctx)
                            "Restored. $n payments and everything else are back."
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
                                "This usually happens after an update or when Xiaomi's battery saver closes the app. " +
                                    "Tap Reconnect. If this card stays red, turn Hisaab off and on again under Notification access, " +
                                    "and turn on Autostart.",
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
                            if (!healthy) OutlinedButton(onClick = { nav.navigate("battery") }) { Text("Autostart") }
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
                        "SadaPay may not show a notification when you send money from inside its app, so there's nothing to read. " +
                            "Use the widget's + SadaPay button for those.",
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
                        val p = TxnParser.parse(test, fromWallet = true)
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
                    "Learn mode",
                    "Also logs notifications from other apps when they mention an amount, so you can add a missing bank app",
                    prefs.learnMode,
                ) { on -> repo.prefs.edit { putBoolean("learnMode", on) } }
            }

            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("What was read (last 30 days)", Modifier.weight(1f))
                    if (log.isNotEmpty()) TextButton(onClick = { scope.launch { repo.db.detection().clear() } },
                        modifier = Modifier.padding(end = 8.dp)) { Text("Clear") }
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
                        Text("${prefs.watchedApps[e.sender] ?: e.sender} · ${Fmt.dayTime(ctx, e.at)}",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(e.text, style = MaterialTheme.typography.bodySmall, maxLines = 6)
                        Text(
                            when {
                                e.parsedAmount != null && e.txnId != null ->
                                    "Added: ${if (e.parsedType == TxnType.INCOME) "received" else "spent"} ${Money.fmt(e.parsedAmount, prefs.currency)}"
                                e.parsedAmount != null -> "Recognised, but it matched one already in the app"
                                !watched -> "Not from a listed app"
                                else -> "Not recognised as a payment"
                            },
                            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                        )
                        Row {
                            TextButton(onClick = {
                                val cm = ctx.getSystemService(ClipboardManager::class.java)
                                cm.setPrimaryClip(ClipData.newPlainText("message", Detector.mask(e.text)))
                                Toast.makeText(ctx, "Copied with long numbers hidden", Toast.LENGTH_SHORT).show()
                            }) { Text("Copy") }
                            TextButton(onClick = { test = e.text }) { Text("Test it") }
                            if (!watched && e.source == "NOTIFICATION") TextButton(onClick = { watchPkg = e.sender }) { Text("Read this app") }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }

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
                        }) { Text(a) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { watchPkg = null }) { Text("Cancel") } },
        )
    }
}

// ---------------- Xiaomi battery help ----------------

@Composable
fun BatteryHelpScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val notifOk = rememberOnResume { NotificationManagerCompat.from(ctx).areNotificationsEnabled() }
    Scaffold(topBar = { BackBar("Reminders on time", { nav.popBackStack() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Hisaab doesn't run in the background. Android wakes it at each reminder's time and every few hours for the " +
                    "Sheet sync, so it uses very little battery. Xiaomi's battery saver can still block it, so these four " +
                    "settings make reminders dependable.",
                style = MaterialTheme.typography.bodyMedium,
            )
            HelpStep("1. Notifications", if (notifOk) "On" else "Off. Turn them on so reminders can show.", "Open notification settings") {
                ctx.tryStart(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            }
            HelpStep("2. Autostart", "Turn on Autostart for Hisaab, so reminders come back after the phone restarts.", "Open Autostart") {
                ctx.tryStart(
                    Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
                    ctx.appDetails(),
                )
            }
            HelpStep("3. Battery saver", "In App info > Battery saver (or Battery), choose \"No restrictions\" for Hisaab.", "Open App info") {
                ctx.tryStart(ctx.appDetails())
            }
            HelpStep("4. Lock it in recent apps",
                "Open recent apps, long-press Hisaab and tap the lock icon. This stops the cleaner from closing it.", null) {}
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
