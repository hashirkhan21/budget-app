@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.hashir.hisaab.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.navigation.NavHostController
import com.hashir.hisaab.data.Category
import com.hashir.hisaab.data.Money
import com.hashir.hisaab.data.Periods
import com.hashir.hisaab.data.Txn
import com.hashir.hisaab.data.TxnSource
import com.hashir.hisaab.data.TxnStatus
import com.hashir.hisaab.data.TxnType
import com.hashir.hisaab.goTab
import com.hashir.hisaab.repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ---------------- Home ----------------

@Composable
fun HomeScreen(nav: NavHostController) {
    val ui = LocalUi.current
    val prefs by repo.prefs.state.collectAsState()
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val period = remember(offset, prefs.startOfMonthDay) { Periods.period(offset, prefs.startOfMonthDay) }
    val txns by remember(period) { repo.db.txns().confirmedBetween(period.start, period.end) }.collectAsState(initial = emptyList())
    val cats by remember { repo.db.categories().all() }.collectAsState(initial = emptyList())
    val pending by remember { repo.db.txns().pending() }.collectAsState(initial = emptyList())
    val cur = prefs.currency

    val expenses = txns.filter { it.type == TxnType.EXPENSE }
    val spent = expenses.sumOf { it.amount }
    val income = txns.filter { it.type == TxnType.INCOME }.sumOf { it.amount }
    val expenseCats = cats.filter { !it.isIncome }
    val totalBudget = expenseCats.sumOf { it.budget }
    val byCat = expenses.groupBy { it.categoryId }.mapValues { e -> e.value.sumOf { it.amount } }
    val catMap = cats.associateBy { it.id }

    Scaffold(
        contentWindowInsets = WindowInsetsNone,
        topBar = {
            TopAppBar(
                title = { Text("Hisaab", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { nav.navigate("settings") }) { Icon(Icons.Filled.Settings, "Settings") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { ui.openTxn(Txn(amount = 0.0, account = prefs.accounts.firstOrNull() ?: "Cash"), true) },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Add") },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { offset-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
                    Text(period.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(onClick = { offset++ }, enabled = offset < 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month")
                    }
                }
            }
            item { SummaryCard(spent, income, totalBudget, cur, period.start, period.end, offset == 0) }
            if (pending.isNotEmpty()) item {
                Card(
                    onClick = { nav.navigate("inbox") },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("📥", fontSize = 24.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${pending.size} payment${if (pending.size == 1) "" else "s"} to confirm", fontWeight = FontWeight.SemiBold)
                            Text("Found in your banking apps and bills", style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                    }
                }
            }
            if (expenses.isNotEmpty()) item { DailyChart(expenses, period.start, period.end, cur) }

            item { SectionTitle("Spending by category") }
            val shown = expenseCats.filter { (byCat[it.id] ?: 0.0) > 0 || it.budget > 0 }
                .sortedByDescending { byCat[it.id] ?: 0.0 }
            if (shown.isEmpty()) item {
                EmptyState("🧾", "Nothing spent yet", "Tap Add to record an expense, or set budgets in Settings.")
            }
            items(shown, key = { it.id }) { c ->
                CategoryBudgetRow(c, byCat[c.id] ?: 0.0, cur) { nav.navigate("money?cat=${c.id}") }
            }
            val uncategorized = byCat[null] ?: 0.0
            if (uncategorized > 0) item {
                CategoryBudgetRow(Category(id = -2, name = "No category", emoji = "❔", color = 0xFFB0BEC5), uncategorized, cur) {}
            }

            val byAccount = expenses.groupBy { it.account }.mapValues { e -> e.value.sumOf { it.amount } }
            if (byAccount.size > 1) {
                item { SectionTitle("Spent from") }
                item {
                    LazyRow(
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(byAccount.entries.sortedByDescending { it.value }.toList()) { (acc, v) ->
                            Card { Column(Modifier.padding(12.dp)) {
                                Text(acc, style = MaterialTheme.typography.labelMedium)
                                Text(Money.fmt(v, cur), fontWeight = FontWeight.SemiBold)
                            } }
                        }
                    }
                }
            }

            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Recent", Modifier.weight(1f))
                    TextButton(onClick = { nav.goTab("money") }, modifier = Modifier.padding(end = 8.dp)) { Text("See all") }
                }
            }
            val recent = txns.take(6)
            if (recent.isEmpty()) item {
                Text("No transactions this month.", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(recent, key = { it.id }) { t -> TxnRow(t, catMap, cur) { ui.openTxn(t, false) } }
            item { Spacer(Modifier.height(96.dp)) }
        }
    }
}

val WindowInsetsNone = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)

@Composable
private fun SummaryCard(spent: Double, income: Double, budget: Double, cur: String, start: Long, end: Long, isCurrent: Boolean) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text("Spent", style = MaterialTheme.typography.labelLarge)
            Text(Money.fmt(spent, cur), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            if (budget > 0) {
                val frac = (spent / budget).toFloat()
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { frac.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = if (frac > 1f) ExpenseRed else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
                Spacer(Modifier.height(6.dp))
                val left = budget - spent
                Text(
                    if (left >= 0) "${Money.fmt(left, cur)} left of ${Money.fmt(budget, cur)}"
                    else "${Money.fmt(-left, cur)} over your ${Money.fmt(budget, cur)} budget",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (isCurrent && left > 0) {
                    val daysLeft = ((end - System.currentTimeMillis()) / 86_400_000L).toInt() + 1
                    if (daysLeft > 0) Text(
                        "About ${Money.fmt(left / daysLeft, cur)} a day for the next $daysLeft day${if (daysLeft == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row {
                Column(Modifier.weight(1f)) {
                    Text("Income", style = MaterialTheme.typography.labelMedium)
                    Text(Money.fmt(income, cur), color = IncomeGreen, fontWeight = FontWeight.SemiBold)
                }
                Column(Modifier.weight(1f)) {
                    Text("Saved", style = MaterialTheme.typography.labelMedium)
                    Text(Money.fmt(income - spent, cur), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun DailyChart(expenses: List<Txn>, start: Long, end: Long, cur: String) {
    val days = ((end - start) / 86_400_000L).toInt().coerceIn(1, 31)
    val totals = DoubleArray(days)
    val cal = Calendar.getInstance()
    expenses.forEach { t ->
        cal.timeInMillis = start
        var i = 0
        while (i < days - 1) {
            cal.add(Calendar.DAY_OF_MONTH, 1)
            if (t.timestamp < cal.timeInMillis) break
            i++
        }
        totals[i] += t.amount
    }
    val max = totals.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    val todayIdx = ((System.currentTimeMillis() - start) / 86_400_000L).toInt()
    val bar = MaterialTheme.colorScheme.primary
    val faint = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("Daily spending", style = MaterialTheme.typography.labelLarge)
            Text("Biggest day: ${Money.fmt(max, cur)}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                val slot = size.width / days
                val w = slot * 0.65f
                for (i in 0 until days) {
                    val h = (totals[i] / max).toFloat() * size.height
                    if (h <= 0f) continue
                    drawRoundRect(
                        color = if (i == todayIdx) bar else faint,
                        topLeft = Offset(i * slot + (slot - w) / 2, size.height - h),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(w / 3, w / 3),
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryBudgetRow(c: Category, spent: Double, cur: String, onClick: () -> Unit) {
    val color = Color(c.color)
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EmojiDot(c.emoji, color)
            Spacer(Modifier.width(12.dp))
            Text(c.name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Text(
                if (c.budget > 0) "${Money.fmt(spent, cur)} / ${Money.fmt(c.budget, cur)}" else Money.fmt(spent, cur),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (c.budget > 0) {
            val frac = (spent / c.budget).toFloat()
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { frac.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(start = 48.dp).height(6.dp),
                color = when {
                    frac >= 1f -> ExpenseRed
                    frac >= 0.8f -> Color(0xFFE6A23C)
                    else -> color
                },
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
    }
}

@Composable
fun EmojiDot(emoji: String, color: Color, size: Int = 36) {
    Box(
        Modifier.size(size.dp).background(color.copy(alpha = 0.22f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(emoji, fontSize = (size * 0.5).sp) }
}

@Composable
fun TxnRow(t: Txn, cats: Map<Long, Category>, cur: String, showDate: Boolean = false, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val c = t.categoryId?.let { cats[it] }
    val title = t.merchant.ifBlank { t.note.ifBlank { c?.name ?: "Transaction" } }
    val sub = buildList {
        if (c != null && title != c.name) add(c.name)
        add(t.account)
        add(if (showDate) Fmt.dayTime(ctx, t.timestamp) else Fmt.time(ctx, t.timestamp))
    }.joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiDot(c?.emoji ?: if (t.type == TxnType.INCOME) "📥" else "📦", c?.let { Color(it.color) } ?: Color.Gray)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                (if (t.type == TxnType.INCOME) "+" else "−") + Money.fmt(t.amount, cur),
                color = if (t.type == TxnType.INCOME) IncomeGreen else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
            if (t.status == TxnStatus.PENDING) Text("To confirm", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary)
        }
    }
}

// ---------------- All transactions ----------------

@Composable
fun TransactionsScreen(nav: NavHostController, catFilter: Long) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    val all by remember { repo.db.txns().all() }.collectAsState(initial = emptyList())
    val cats by remember { repo.db.categories().all() }.collectAsState(initial = emptyList())
    val catMap = cats.associateBy { it.id }
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("ALL") }
    var account by rememberSaveable { mutableStateOf<String?>(null) }
    var cat by rememberSaveable { mutableLongStateOf(catFilter) }

    val q = query.trim().lowercase()
    val list = all.filter { t ->
        (type == "ALL" || t.type == type) &&
            (account == null || t.account == account) &&
            (cat < 0 || t.categoryId == cat) &&
            (q.isEmpty() || t.merchant.lowercase().contains(q) || t.note.lowercase().contains(q) ||
                (t.categoryId?.let { catMap[it]?.name?.lowercase()?.contains(q) } == true) ||
                Money.fmt(t.amount, "").contains(q))
    }
    val groups = list.groupBy { Fmt.day(it.timestamp) }

    Scaffold(
        contentWindowInsets = WindowInsetsNone,
        topBar = {
            TopAppBar(
                title = { Text("Money") },
                actions = {
                    IconButton(onClick = { scope.launch { exportCsv(ctx, list, catMap) } }) {
                        Icon(Icons.Filled.Share, "Export as spreadsheet file")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { ui.openTxn(Txn(amount = 0.0, account = account ?: prefs.accounts.firstOrNull() ?: "Cash",
                    categoryId = cat.takeIf { it >= 0 }), true) },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Add") },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear") } },
                    placeholder = { Text("Search name, note, category or amount") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            item {
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { FilterChip(type == "ALL", { type = "ALL" }, { Text("All") }) }
                    item { FilterChip(type == TxnType.EXPENSE, { type = TxnType.EXPENSE }, { Text("Spent") }) }
                    item { FilterChip(type == TxnType.INCOME, { type = TxnType.INCOME }, { Text("Received") }) }
                    items(prefs.accounts) { a ->
                        FilterChip(account == a, { account = if (account == a) null else a }, { Text(a) })
                    }
                }
            }
            if (cat >= 0) item {
                val c = catMap[cat]
                FilterChip(
                    selected = true, onClick = { cat = -1 },
                    label = { Text("${c?.emoji ?: ""} ${c?.name ?: "Category"}") },
                    trailingIcon = { Icon(Icons.Filled.Close, "Remove filter", Modifier.size(16.dp)) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            if (list.isEmpty()) item {
                EmptyState("🔎", if (all.isEmpty()) "No transactions yet" else "Nothing matches",
                    if (all.isEmpty()) "Tap Add to record your first one." else "Try another search or filter.")
            }
            groups.forEach { (day, txs) ->
                item(key = "h$day") {
                    val net = txs.filter { it.status == TxnStatus.CONFIRMED }
                        .sumOf { if (it.type == TxnType.INCOME) it.amount else -it.amount }
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) {
                        Text(day, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Text(Money.fmt(net, prefs.currency), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(txs, key = { it.id }) { t -> TxnRow(t, catMap, prefs.currency) { ui.openTxn(t, false) } }
            }
            item { Spacer(Modifier.height(96.dp)) }
        }
    }
}

private suspend fun exportCsv(ctx: Context, list: List<Txn>, cats: Map<Long, Category>) {
    val file = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, "hisaab-transactions.csv")
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        fun esc(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        f.bufferedWriter().use { w ->
            w.write("Date,Type,Amount,Category,Account,Name,Note,Status\n")
            list.forEach { t ->
                w.write(listOf(
                    fmt.format(Date(t.timestamp)), t.type, t.amount.toString(),
                    esc(t.categoryId?.let { cats[it]?.name } ?: ""), esc(t.account), esc(t.merchant), esc(t.note), t.status,
                ).joinToString(",") + "\n")
            }
        }
        f
    }
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(Intent.createChooser(send, "Export ${list.size} transactions"))
}

// ---------------- Inbox ----------------

@Composable
fun InboxScreen(nav: NavHostController) {
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    val pending by remember { repo.db.txns().pending() }.collectAsState(initial = emptyList())
    val cats by remember { repo.db.categories().all() }.collectAsState(initial = emptyList())
    val catMap = cats.associateBy { it.id }
    Scaffold(
        topBar = {
            BackBar("To confirm", { nav.popBackStack() }) {
                if (pending.size > 1) TextButton(onClick = { scope.launch { repo.confirmAll() } }) { Text("Confirm all") }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                Text(
                    "These were found in your banking app notifications, SMS, email or recurring bills. " +
                        "Check each one, then confirm it, edit it, or remove it if it isn't real.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (pending.isEmpty()) item { EmptyState("✅", "All caught up", "New payments will show up here.") }
            items(pending, key = { it.id }) { t ->
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    TxnRow(t, catMap, prefs.currency, showDate = true) { ui.openTxn(t, false) }
                    Text(
                        "From " + when (t.source) {
                            TxnSource.NOTIFICATION -> "a notification"
                            TxnSource.SMS -> "an SMS"
                            TxnSource.EMAIL -> "an email"
                            TxnSource.RECURRING -> "a recurring bill"
                            else -> "you"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 64.dp),
                    )
                    Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { scope.launch { repo.deleteTxn(t) } }) { Text("Remove") }
                        TextButton(onClick = { ui.openTxn(t, false) }) { Text("Edit") }
                        Button(onClick = { scope.launch { repo.confirm(t) } }) {
                            Icon(Icons.Filled.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Confirm")
                        }
                    }
                }
            }
        }
    }
}

// ---------------- Add / edit a transaction ----------------

@Composable
fun TxnEditor(initial: Txn, isNew: Boolean, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by repo.prefs.state.collectAsState()
    val cats by remember { repo.db.categories().all() }.collectAsState(initial = emptyList())
    var type by remember { mutableStateOf(initial.type) }
    var amount by remember { mutableStateOf(if (initial.amount > 0) formatPlain(initial.amount) else "") }
    var catId by remember { mutableStateOf(initial.categoryId) }
    var account by remember { mutableStateOf(initial.account) }
    var merchant by remember { mutableStateOf(initial.merchant) }
    var note by remember { mutableStateOf(initial.note) }
    var time by remember { mutableLongStateOf(initial.timestamp) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (isNew) runCatching { focus.requestFocus() } }

    fun save() {
        val v = Money.parse(amount)
        if (v == null || v <= 0) { error = "Enter an amount"; return }
        scope.launch {
            repo.saveTxn(initial.copy(
                amount = v, type = type, categoryId = catId, account = account,
                merchant = merchant.trim(), note = note.trim(), timestamp = time, status = TxnStatus.CONFIRMED,
            ))
            onClose()
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().imePadding()) {
                TopAppBar(
                    title = { Text(if (isNew) "New ${if (type == TxnType.INCOME) "income" else "expense"}" else "Edit") },
                    navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close") } },
                    actions = {
                        if (!isNew) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete") }
                        TextButton(onClick = { save() }) {
                            Text(if (initial.status == TxnStatus.PENDING) "Confirm" else "Save", fontWeight = FontWeight.Bold)
                        }
                    },
                    windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
                )
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(type == TxnType.EXPENSE, {
                            if (type != TxnType.EXPENSE) { type = TxnType.EXPENSE; catId = null }
                        }, { Text("Expense") })
                        FilterChip(type == TxnType.INCOME, {
                            if (type != TxnType.INCOME) { type = TxnType.INCOME; catId = null }
                        }, { Text("Income") })
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { s -> amount = s.filter { it.isDigit() || it == '.' || it == ',' }; error = null },
                        prefix = { Text(prefs.currency + " ") },
                        textStyle = MaterialTheme.typography.headlineMedium,
                        isError = error != null,
                        supportingText = { val e = error; if (e != null) Text(e) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        label = { Text("Amount") },
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )

                    Text("Category", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        cats.filter { it.isIncome == (type == TxnType.INCOME) }.forEach { c ->
                            FilterChip(catId == c.id, { catId = if (catId == c.id) null else c.id }, { Text("${c.emoji} ${c.name}") })
                        }
                    }

                    Text("Account", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (prefs.accounts + listOfNotNull(account.takeIf { it !in prefs.accounts })).forEach { a ->
                            FilterChip(account == a, { account = a }, { Text(a) })
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = merchant, onValueChange = { merchant = it },
                        label = { Text(if (type == TxnType.INCOME) "From (optional)" else "Paid to (optional)") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = note, onValueChange = { note = it },
                        label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { pickDateTime(ctx, time) { time = it } }, modifier = Modifier.fillMaxWidth()) {
                        Text("🗓  " + Fmt.dayTime(ctx, time))
                    }
                    if (initial.status == TxnStatus.PENDING) {
                        Text("Saving confirms this payment.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { save() }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text(if (initial.status == TxnStatus.PENDING) "Confirm" else "Save")
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete this transaction?") },
        text = { Text("It's also removed from your Google Sheet at the next sync.") },
        confirmButton = {
            TextButton(onClick = {
                scope.launch { repo.deleteTxn(initial); confirmDelete = false; onClose() }
                Toast.makeText(ctx, "Deleted", Toast.LENGTH_SHORT).show()
            }) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

fun formatPlain(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()
