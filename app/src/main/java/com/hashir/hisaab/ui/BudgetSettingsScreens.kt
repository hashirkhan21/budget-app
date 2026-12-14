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
                    budget = if (income) 0L else Money.parse(budget) ?: 0L, groupId = groupId))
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
                editing = Recurring(name = "", amount = 0L, dayOfMonth = 1, account = prefs.accounts.firstOrNull() ?: "Cash")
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
            onSave = { scope.launch { repo.db.recurring().upsert(com.hashir.hisaab.data.Budgets.startingBill(it, System.currentTimeMillis())) } },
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
    val valid = name.isNotBlank() && (Money.parse(amount) ?: 0L) > 0 && (day.toIntOrNull() ?: 0) in 1..31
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
                onSave(r.copy(name = name.trim(), amount = Money.parse(amount) ?: 0L, type = type, categoryId = catId,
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
    var removeProblem by remember { mutableStateOf<String?>(null) }
    removeProblem?.let { msg ->
        AlertDialog(
            onDismissRequest = { removeProblem = null },
            confirmButton = { TextButton(onClick = { removeProblem = null }) { Text("OK") } },
            title = { Text("Can't remove this account yet") },
            text = { Text(msg) },
        )
    }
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
                    supportingContent = { Text("Balance " + Money.fmt(balances[a] ?: 0L, prefs.currency)) },
                    modifier = Modifier.clickable { setting = a },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (i > 0) TextButton(onClick = { scope.launch { repo.makeDefaultAccount(a) } }) { Text("Default") }
                            IconButton(onClick = { renaming = a }) { Icon(Icons.Filled.Edit, "Rename $a") }
                            IconButton(onClick = { scope.launch { removeProblem = repo.removeAccount(a) } }, enabled = prefs.accounts.size > 1) {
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
        TextPrompt("How much is in $a right now?", formatPlain(balances[a] ?: 0L), numeric = true,
            onDismiss = { setting = null }) { v ->
            val want = Money.parse(v) ?: return@TextPrompt
            val counted = (balances[a] ?: 0L) - (prefs.openingBalances[a] ?: 0L)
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
