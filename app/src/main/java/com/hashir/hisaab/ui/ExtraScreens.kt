@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.hashir.hisaab.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.hashir.hisaab.data.Budgets
import com.hashir.hisaab.data.Debt
import com.hashir.hisaab.data.Goal
import com.hashir.hisaab.data.Money
import com.hashir.hisaab.data.Periods
import com.hashir.hisaab.data.TxnType
import com.hashir.hisaab.data.shortLabel
import com.hashir.hisaab.repo
import kotlinx.coroutines.launch
import java.util.Calendar

// ---------------- Lock ----------------

@Composable
fun LockScreen(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Filled.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text("Hisaab is locked", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlock) { Text("Unlock") }
        }
    }
}

// ---------------- Reports ----------------

@Composable
fun ReportsScreen(nav: NavHostController) {
    val prefs by repo.prefs.state.collectAsState()
    val cur = prefs.currency
    val periods = remember(prefs.startOfMonthDay) { (-5..0).map { Periods.period(it, prefs.startOfMonthDay) } }
    val txns by remember(periods) { repo.db.txns().confirmedBetween(periods.first().start, periods.last().end) }
        .collectAsState(initial = emptyList())
    val cats by remember { repo.db.categories().all() }.collectAsState(initial = emptyList())
    val catMap = cats.associateBy { it.id }

    val monthly = periods.map { p ->
        val inP = txns.filter { it.timestamp >= p.start && it.timestamp < p.end }
        Triple(p, inP.filter { it.type == TxnType.EXPENSE }.sumOf { it.amount }, inP.filter { it.type == TxnType.INCOME }.sumOf { it.amount })
    }
    val now = periods.last()
    val prev = periods[periods.size - 2]
    val thisM = txns.filter { it.type == TxnType.EXPENSE && it.timestamp >= now.start }
    val lastM = txns.filter { it.type == TxnType.EXPENSE && it.timestamp >= prev.start && it.timestamp < prev.end }
    val spentNow = thisM.sumOf { it.amount }
    val daysGone = ((System.currentTimeMillis() - now.start) / 86_400_000L + 1).coerceAtLeast(1)
    val daysAll = ((now.end - now.start) / 86_400_000L).coerceAtLeast(1)
    val forecast = spentNow / daysGone * daysAll
    // The same budget Home shows: with rollover on, last month's leftover is included.
    val budget = Budgets.total(cats, Budgets.carry(cats, txns.filter { it.timestamp >= prev.start && it.timestamp < prev.end }, prefs.rollover))
    val avgSpend = monthly.dropLast(1).map { it.second }.filter { it > 0 }.average().takeIf { !it.isNaN() }

    val a = thisM.groupBy { it.categoryId }.mapValues { e -> e.value.sumOf { it.amount } }
    val b = lastM.groupBy { it.categoryId }.mapValues { e -> e.value.sumOf { it.amount } }
    val changes = (a.keys + b.keys).map { id -> id to ((a[id] ?: 0.0) - (b[id] ?: 0.0)) }
        .filter { kotlin.math.abs(it.second) > 0.0 }.sortedByDescending { kotlin.math.abs(it.second) }.take(6)

    Scaffold(topBar = { BackBar("Reports", { nav.popBackStack() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Where this month is heading", style = MaterialTheme.typography.labelLarge)
                        Text(Money.fmt(forecast, cur), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text(
                            buildString {
                                append("At your pace so far (${Money.fmt(spentNow / daysGone, cur)} a day).")
                                if (budget > 0) append(if (forecast <= budget) " That's within your ${Money.fmt(budget, cur)} budget."
                                    else " That's ${Money.fmt(forecast - budget, cur)} over your budget.")
                                if (avgSpend != null) append(" You usually spend ${Money.fmt(avgSpend, cur)} a month.")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            item { SectionTitle("Last 6 months") }
            item { MonthBars(monthly.map { Triple(Periods.shortLabel(it.first.start), it.second, it.third) }, cur) }
            item { SectionTitle("Compared with last month") }
            if (changes.isEmpty()) item {
                Text("Nothing to compare yet.", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(changes) { (id, diff) ->
                val c = id?.let { catMap[it] }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    EmojiDot(c?.emoji ?: "❔", c?.let { Color(it.color) } ?: Color.Gray, 32)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c?.name ?: "No category")
                        Text("${Money.fmt(a[id] ?: 0.0, cur)} now, ${Money.fmt(b[id] ?: 0.0, cur)} last month",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text((if (diff > 0) "+" else "") + Money.fmt(diff, cur),
                        color = if (diff > 0) ExpenseRed else IncomeGreen, fontWeight = FontWeight.SemiBold)
                }
            }
            item { Spacer(Modifier.height(48.dp)) }
        }
    }
}

@Composable
private fun MonthBars(rows: List<Triple<String, Double, Double>>, cur: String) {
    val max = rows.maxOfOrNull { maxOf(it.second, it.third) }?.takeIf { it > 0 } ?: 1.0
    val spend = MaterialTheme.colorScheme.primary
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row {
                Text("■ Spent  ", color = spend, style = MaterialTheme.typography.labelMedium)
                Text("■ Received", color = IncomeGreen, style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(8.dp))
            Canvas(Modifier.fillMaxWidth().height(120.dp)) {
                val slot = size.width / rows.size
                val w = slot * 0.3f
                rows.forEachIndexed { i, r ->
                    val hs = (r.second / max).toFloat() * size.height
                    val hi = (r.third / max).toFloat() * size.height
                    val x = i * slot + slot * 0.18f
                    if (hs > 0) drawRoundRect(spend, Offset(x, size.height - hs), Size(w, hs), CornerRadius(w / 4, w / 4))
                    if (hi > 0) drawRoundRect(IncomeGreen, Offset(x + w + 2f, size.height - hi), Size(w, hi), CornerRadius(w / 4, w / 4))
                }
            }
            Row(Modifier.fillMaxWidth()) {
                rows.forEach { r ->
                    Text(r.first, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("This month so far: ${Money.fmt(rows.last().second, cur)} spent, ${Money.fmt(rows.last().third, cur)} received",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------- Savings goals ----------------

@Composable
fun GoalsScreen(nav: NavHostController) {
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    val goals by remember { repo.db.goals().all() }.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<Goal?>(null) }
    var adding by remember { mutableStateOf<Goal?>(null) }
    val cur = prefs.currency
    Scaffold(
        topBar = { BackBar("Savings goals", { nav.popBackStack() }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = Goal(name = "", target = 0.0) }) { Icon(Icons.Filled.Add, "New goal") }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            if (goals.isEmpty()) item {
                EmptyState("🎯", "No goals yet", "Saving for a phone, a trip or an emergency fund? Add a goal and put money towards it.")
            }
            items(goals, key = { it.id }) { g ->
                val frac = if (g.target > 0) (g.saved / g.target).toFloat() else 0f
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable { editing = g }) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(g.emoji, fontSize = 24.sp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(g.name, fontWeight = FontWeight.SemiBold)
                                Text("${Money.fmt(g.saved, cur)} of ${Money.fmt(g.target, cur)}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (g.done || frac >= 1f) Text("Reached 🎉", color = IncomeGreen, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(progress = { frac.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(8.dp),
                            strokeCap = StrokeCap.Round)
                        val left = g.target - g.saved
                        val date = g.targetDate
                        if (left > 0 && date != null) {
                            val months = monthsUntil(date)
                            Text(
                                if (months <= 0) "The date has passed. ${Money.fmt(left, cur)} to go."
                                else "Put aside ${Money.fmt(left / months, cur)} a month to reach it by ${Fmt.day(date)}.",
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        if (left > 0) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                            OutlinedButton(onClick = { adding = g }) { Text("Add money") }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(96.dp)) }
        }
    }
    editing?.let { g -> GoalDialog(g, cur, { editing = null },
        onSave = { scope.launch { repo.db.goals().upsert(it) } },
        onDelete = { scope.launch { repo.db.goals().delete(g) } }) }
    adding?.let { g ->
        AmountDialog("Add to ${g.name}", "Use a minus amount to take money out.", allowNegative = true, onDismiss = { adding = null }) { v ->
            scope.launch {
                val saved = (g.saved + v).coerceAtLeast(0.0)
                repo.db.goals().upsert(g.copy(saved = saved, done = saved >= g.target))
            }
        }
    }
}

private fun monthsUntil(date: Long): Int {
    val a = Calendar.getInstance()
    val b = Calendar.getInstance().apply { timeInMillis = date }
    return (b.get(Calendar.YEAR) - a.get(Calendar.YEAR)) * 12 + (b.get(Calendar.MONTH) - a.get(Calendar.MONTH)) +
        (if (b.get(Calendar.DAY_OF_MONTH) >= a.get(Calendar.DAY_OF_MONTH)) 1 else 0)
}

@Composable
private fun GoalDialog(g: Goal, cur: String, onDismiss: () -> Unit, onSave: (Goal) -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    var name by rememberSaveable { mutableStateOf(g.name) }
    var emoji by rememberSaveable { mutableStateOf(g.emoji) }
    var target by rememberSaveable { mutableStateOf(if (g.target > 0) formatPlain(g.target) else "") }
    var saved by rememberSaveable { mutableStateOf(if (g.saved > 0) formatPlain(g.saved) else "") }
    var date by rememberSaveable { mutableStateOf(g.targetDate) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (g.id == 0L) "New goal" else "Edit goal") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(emoji, { emoji = it.take(4) }, label = { Text("Icon") }, singleLine = true, modifier = Modifier.width(80.dp))
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(name, { name = it }, label = { Text("Saving for") }, singleLine = true)
                }
                OutlinedTextField(target, { s -> target = s.filter { it.isDigit() || it == '.' } }, label = { Text("Target ($cur)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(saved, { s -> saved = s.filter { it.isDigit() || it == '.' } }, label = { Text("Saved so far ($cur)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { pickDate(ctx, date ?: System.currentTimeMillis()) { date = it } }) {
                        Text(date?.let { "By " + Fmt.day(it) } ?: "Pick a target date")
                    }
                    if (date != null) TextButton(onClick = { date = null }) { Text("No date") }
                }
                if (g.id != 0L) TextButton(onClick = { onDelete(); onDismiss() }) { Text("Delete goal", color = ExpenseRed) }
            }
        },
        confirmButton = {
            val t = Money.parse(target)
            TextButton(enabled = name.isNotBlank() && t != null && t > 0, onClick = {
                val s = Money.parse(saved) ?: 0.0
                onSave(g.copy(name = name.trim(), emoji = emoji.ifBlank { "🎯" }, target = t ?: 0.0, saved = s,
                    targetDate = date, done = s >= (t ?: 0.0)))
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AmountDialog(title: String, hint: String?, allowNegative: Boolean = false, initial: String = "", onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    var v by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(v, { s -> v = s.filter { it.isDigit() || it == '.' || (allowNegative && it == '-') } },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        },
        confirmButton = {
            TextButton(onClick = { Money.parse(v)?.let { onSave(it) }; onDismiss() }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------- Lent and borrowed ----------------

@Composable
fun DebtsScreen(nav: NavHostController) {
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    val debts by remember { repo.db.debts().all() }.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<Debt?>(null) }
    var paying by remember { mutableStateOf<Debt?>(null) }
    var showSettled by remember { mutableStateOf(false) }
    val cur = prefs.currency
    val open = debts.filter { !it.settled }
    val owedToMe = open.filter { it.theyOweMe }.sumOf { it.remaining }
    val iOwe = open.filter { !it.theyOweMe }.sumOf { it.remaining }

    Scaffold(
        topBar = { BackBar("Lent and borrowed", { nav.popBackStack() }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = Debt(person = "", original = 0.0, remaining = 0.0, theyOweMe = true) }) {
                Icon(Icons.Filled.Add, "Add")
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Card(Modifier.weight(1f)) { Column(Modifier.padding(12.dp)) {
                        Text("People owe you", style = MaterialTheme.typography.labelMedium)
                        Text(Money.fmt(owedToMe, cur), color = IncomeGreen, fontWeight = FontWeight.Bold)
                    } }
                    Card(Modifier.weight(1f)) { Column(Modifier.padding(12.dp)) {
                        Text("You owe", style = MaterialTheme.typography.labelMedium)
                        Text(Money.fmt(iOwe, cur), color = ExpenseRed, fontWeight = FontWeight.Bold)
                    } }
                }
            }
            if (open.isEmpty()) item {
                EmptyState("🤝", "All square", "Add money you lent a friend or borrowed, and tick it off as it's paid back.")
            }
            items(open, key = { it.id }) { d -> DebtRow(d, cur, { editing = d }, { paying = d }) }
            val settled = debts.filter { it.settled }
            if (settled.isNotEmpty()) item {
                TextButton(onClick = { showSettled = !showSettled }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(if (showSettled) "Hide settled (${settled.size})" else "Show settled (${settled.size})")
                }
            }
            if (showSettled) items(settled, key = { it.id }) { d -> DebtRow(d, cur, { editing = d }, null) }
            item { Spacer(Modifier.height(96.dp)) }
        }
    }
    editing?.let { d -> DebtDialog(d, cur, { editing = null },
        onSave = { scope.launch { repo.db.debts().upsert(it) } },
        onDelete = { scope.launch { repo.db.debts().delete(d) } }) }
    paying?.let { d ->
        AmountDialog(
            if (d.theyOweMe) "${d.person} paid you back" else "You paid ${d.person} back",
            "${Money.fmt(d.remaining, cur)} is still open.", initial = formatPlain(d.remaining),
            onDismiss = { paying = null },
        ) { v ->
            scope.launch {
                val left = (d.remaining - v).coerceAtLeast(0.0)
                repo.db.debts().upsert(d.copy(remaining = left, settled = left <= 0.0))
            }
        }
    }
}

@Composable
private fun DebtRow(d: Debt, cur: String, onClick: () -> Unit, onPay: (() -> Unit)?) {
    val overdue = !d.settled && d.dueAt != null && d.dueAt < System.currentTimeMillis()
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(d.person, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildString {
                        append(if (d.theyOweMe) "Owes you" else "You owe")
                        if (d.remaining != d.original) append(" · ${Money.fmt(d.original, cur)} at first")
                        if (d.note.isNotBlank()) append(" · ${d.note}")
                        d.dueAt?.let { append(" · due ${Fmt.day(it)}") }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (overdue) ExpenseRed else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Money.fmt(d.remaining, cur), fontWeight = FontWeight.Bold,
                    color = if (d.settled) MaterialTheme.colorScheme.onSurfaceVariant else if (d.theyOweMe) IncomeGreen else ExpenseRed)
                if (onPay != null) TextButton(onClick = onPay) { Text("Paid back") }
                else if (d.settled) Text("Settled", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun DebtDialog(d: Debt, cur: String, onDismiss: () -> Unit, onSave: (Debt) -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    var person by rememberSaveable { mutableStateOf(d.person) }
    var amount by rememberSaveable { mutableStateOf(if (d.remaining > 0) formatPlain(d.remaining) else "") }
    var theyOweMe by rememberSaveable { mutableStateOf(d.theyOweMe) }
    var note by rememberSaveable { mutableStateOf(d.note) }
    var due by rememberSaveable { mutableStateOf(d.dueAt) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (d.id == 0L) "Lent or borrowed" else "Edit") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(theyOweMe, { theyOweMe = true }, { Text("I lent money") })
                    FilterChip(!theyOweMe, { theyOweMe = false }, { Text("I borrowed money") })
                }
                OutlinedTextField(person, { person = it }, label = { Text("Who") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(amount, { s -> amount = s.filter { it.isDigit() || it == '.' } },
                    label = { Text(if (d.id == 0L) "Amount ($cur)" else "Still open ($cur)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { pickDate(ctx, due ?: System.currentTimeMillis()) { due = it } }) {
                        Text(due?.let { "Due " + Fmt.day(it) } ?: "Add a due date")
                    }
                    if (due != null) TextButton(onClick = { due = null }) { Text("No date") }
                }
                if (d.id != 0L) TextButton(onClick = { onDelete(); onDismiss() }) { Text("Delete", color = ExpenseRed) }
            }
        },
        confirmButton = {
            val v = Money.parse(amount)
            TextButton(enabled = person.isNotBlank() && v != null && v > 0, onClick = {
                val amt = v ?: 0.0
                onSave(d.copy(person = person.trim(), theyOweMe = theyOweMe, note = note.trim(), dueAt = due,
                    remaining = amt, original = if (d.id == 0L) amt else maxOf(d.original, amt), settled = false))
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
