@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.hashir.hisaab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.hashir.hisaab.data.Category
import com.hashir.hisaab.data.CategoryGroup
import com.hashir.hisaab.data.Money
import com.hashir.hisaab.data.Periods
import com.hashir.hisaab.data.Txn
import com.hashir.hisaab.data.TxnType
import com.hashir.hisaab.repo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val DAY = 86_400_000L

private data class Range(val start: Long, val end: Long, val label: String)

private fun rangeFor(key: String, startDay: Int, customStart: Long, customEnd: Long): Range {
    val fmt = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
    return when (key) {
        "last" -> Periods.period(-1, startDay).let { Range(it.start, it.end, it.label) }
        "3m" -> Range(Periods.period(-2, startDay).start, Periods.period(0, startDay).end, "Last 3 months")
        "6m" -> Range(Periods.period(-5, startDay).start, Periods.period(0, startDay).end, "Last 6 months")
        "year" -> {
            val c = Calendar.getInstance()
            c.set(Calendar.DAY_OF_YEAR, 1); Periods.startOfDay(c)
            val s = c.timeInMillis
            c.add(Calendar.YEAR, 1)
            Range(s, c.timeInMillis, "This year")
        }
        "all" -> Range(0, System.currentTimeMillis() + 3650 * DAY, "All time")
        "custom" -> Range(customStart, customEnd + DAY, fmt.format(Date(customStart)) + " to " + fmt.format(Date(customEnd)))
        else -> Periods.period(0, startDay).let { Range(it.start, it.end, it.label) }
    }
}

/** One line on the dashboard: a main category with its categories, or a category on its own. */
private data class Bucket(
    val key: String, val name: String, val emoji: String, val color: Long, val total: Long,
    val subs: List<Pair<Category, Long>>, val group: CategoryGroup?,
)

@Composable
fun DashboardScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val ui = LocalUi.current
    val prefs by repo.prefs.state.collectAsState()
    val cats by remember { repo.db.categories().all() }.collectAsState(initial = emptyList())
    val groups by remember { repo.db.groups().all() }.collectAsState(initial = emptyList())
    var key by rememberSaveable { mutableStateOf("month") }
    var customStart by rememberSaveable { mutableLongStateOf(Periods.startOfToday() - 30 * DAY) }
    var customEnd by rememberSaveable { mutableLongStateOf(Periods.startOfToday()) }
    var account by rememberSaveable { mutableStateOf<String?>(null) }
    var showIncome by rememberSaveable { mutableStateOf(false) }
    var focus by rememberSaveable { mutableStateOf<String?>(null) }
    val range = remember(key, prefs.startOfMonthDay, customStart, customEnd) { rangeFor(key, prefs.startOfMonthDay, customStart, customEnd) }
    val all by remember(range) { repo.db.txns().confirmedBetween(range.start, range.end) }.collectAsState(initial = emptyList())
    val cur = prefs.currency

    val txns = all.filter { account == null || it.account == account }
    // For the in-and-out chart: spending against income. With one account picked, money moved out of it
    // and into it counts too; across all accounts a move between your own accounts is neither.
    val moneyOut = all.filter {
        (it.type == TxnType.EXPENSE && (account == null || it.account == account)) ||
            (it.type == TxnType.TRANSFER && account != null && it.account == account)
    }
    val moneyIn = all.filter {
        (it.type == TxnType.INCOME && (account == null || it.account == account)) ||
            (it.type == TxnType.TRANSFER && account != null && it.toAccount == account)
    }
    val spentList = txns.filter { it.type == TxnType.EXPENSE }
    val incomeList = txns.filter { it.type == TxnType.INCOME }
    val spent = spentList.sumOf { it.amount }
    val income = incomeList.sumOf { it.amount }
    val catMap = cats.associateBy { it.id }
    val groupMap = groups.associateBy { it.id }

    val list = if (showIncome) incomeList else spentList
    val byCat = list.groupBy { it.categoryId }.mapValues { e -> e.value.sumOf { it.amount } }
    val buckets = buildList {
        groups.forEach { g ->
            val subs = cats.filter { it.groupId == g.id }.map { it to (byCat[it.id] ?: 0L) }.filter { it.second > 0 }
                .sortedByDescending { it.second }
            if (subs.isNotEmpty()) add(Bucket("g${g.id}", g.name, g.emoji, g.color, subs.sumOf { it.second }, subs, g))
        }
        byCat.forEach { (id, v) ->
            val c = id?.let { catMap[it] }
            if (c == null) add(Bucket("none", "No category", "❔", 0xFFB0BEC5, v, emptyList(), null))
            else if (c.groupId == null || groupMap[c.groupId] == null) add(Bucket("c${c.id}", c.name, c.emoji, c.color, v, emptyList(), null))
        }
    }.sortedByDescending { it.total }
    val listTotal = buckets.sumOf { it.total }
    val focused = buckets.firstOrNull { it.key == focus }
    fun inBucket(t: Txn, b: Bucket?): Boolean = when {
        b == null -> true
        b.group != null -> t.categoryId?.let { catMap[it]?.groupId } == b.group.id
        b.key == "none" -> t.categoryId == null || catMap[t.categoryId] == null
        else -> "c${t.categoryId}" == b.key
    }
    val focusList = list.filter { inBucket(it, focused) }

    Scaffold(topBar = { BackBar("Dashboard", { nav.popBackStack() }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val keys = listOf("month" to "This month", "last" to "Last month", "3m" to "3 months",
                        "6m" to "6 months", "year" to "This year", "all" to "All time", "custom" to "Pick dates")
                    items(keys) { (k, label) ->
                        FilterChip(key == k, {
                            if (k == "custom") {
                                pickDate(ctx, customStart) { s ->
                                    pickDate(ctx, maxOf(s, customEnd)) { e ->
                                        customStart = minOf(s, e); customEnd = maxOf(s, e); key = "custom"
                                    }
                                }
                            } else key = k
                        }, { Text(label) })
                    }
                }
            }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(account == null, { account = null }, { Text("All accounts") }) }
                    items(prefs.accounts) { a -> FilterChip(account == a, { account = if (account == a) null else a }, { Text(a) }) }
                }
            }
            item {
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(range.label, style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(8.dp))
                        Row {
                            Stat("Spent", Money.fmt(spent, cur), Modifier.weight(1f))
                            Stat("Received", Money.fmt(income, cur), Modifier.weight(1f), IncomeGreen)
                            Stat("Saved", Money.fmt(income - spent, cur), Modifier.weight(1f))
                        }
                        val days = ((minOf(range.end, System.currentTimeMillis() + DAY) - maxOf(range.start,
                            all.minOfOrNull { it.timestamp } ?: range.start)) / DAY).coerceAtLeast(1)
                        Spacer(Modifier.height(8.dp))
                        Text("${txns.size} transactions · about ${Money.fmt(spent / days, cur)} spent a day",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!showIncome, { showIncome = false; focus = null }, { Text("Spending") })
                    FilterChip(showIncome, { showIncome = true; focus = null }, { Text("Income") })
                }
            }
            if (buckets.isEmpty()) item {
                EmptyState("📭", "Nothing here yet", "Try a longer date range, or another account.")
            } else {
                item { Donut(buckets, listTotal, cur, if (showIncome) "received" else "spent") }
                item {
                    Text("Tap a main category to see what's inside it.",
                        Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            buckets.forEach { b ->
                item(key = "b${b.key}") {
                    BucketRow(b, listTotal, cur, expanded = focus == b.key) {
                        focus = if (focus == b.key) null else b.key
                    }
                }
                if (focus == b.key) {
                    b.subs.forEach { (c, v) ->
                        item(key = "s${b.key}${c.id}") {
                            Row(
                                Modifier.fillMaxWidth().clickable { nav.navigate("money?cat=${c.id}") }
                                    .padding(start = 64.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${c.emoji} ${c.name}", Modifier.weight(1f))
                                Text(Money.fmt(v, cur), style = MaterialTheme.typography.bodyMedium)
                                Text("  ${pct(v, b.total)}", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if (moneyOut.isNotEmpty() || moneyIn.isNotEmpty()) {
                item { SectionTitle("Money in and out") }
                item { InOutChart(moneyOut, moneyIn, range, cur) }
            }
            if (focusList.isNotEmpty()) {
                item { SectionTitle(if (focused != null) "${focused.name} over time" else "Over time") }
                item { TrendChart(focusList, range, cur) }
                val payees = focusList.filter { it.merchant.isNotBlank() }
                    .groupBy { it.merchant.trim().lowercase() }
                    .map { (_, v) -> v.first().merchant to v.sumOf { it.amount } }
                    .sortedByDescending { it.second }.take(5)
                if (payees.isNotEmpty()) {
                    item { SectionTitle(if (showIncome) "Top sources" else "Top payees") }
                    items(payees) { (name, v) ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                            Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Money.fmt(v, cur), fontWeight = FontWeight.Medium)
                        }
                    }
                }
                item { SectionTitle(if (focused != null) "Biggest in ${focused.name}" else "Biggest") }
                items(focusList.sortedByDescending { it.amount }.take(8), key = { "t" + it.id }) { t ->
                    TxnRow(t, catMap, cur, showDate = true) { ui.openTxn(t, false) }
                }
            }
            item { Spacer(Modifier.height(48.dp)) }
        }
    }
}

private fun pct(v: Long, total: Long) = if (total <= 0) "" else "${Math.round(v * 100.0 / total)}%"

@Composable
private fun Stat(label: String, value: String, modifier: Modifier, color: Color = Color.Unspecified) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)
    }
}

@Composable
private fun Donut(buckets: List<Bucket>, total: Long, cur: String, verb: String) {
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(180.dp)) {
            val stroke = 28.dp.toPx()
            val d = size.minDimension - stroke
            var start = -90f
            buckets.forEach { b ->
                val sweep = (b.total.toDouble() / total * 360).toFloat()
                drawArc(
                    color = Color(b.color), startAngle = start, sweepAngle = (sweep - 1.5f).coerceAtLeast(0.5f),
                    useCenter = false, topLeft = Offset(stroke / 2, stroke / 2), size = Size(d, d),
                    style = Stroke(width = stroke, cap = StrokeCap.Butt),
                )
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Money.fmt(total, cur), fontWeight = FontWeight.Bold)
            Text(verb, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BucketRow(b: Bucket, total: Long, cur: String, expanded: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EmojiDot(b.emoji, Color(b.color))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(b.name, fontWeight = FontWeight.Medium)
                if (b.group != null) Text("${b.subs.size} categor${if (b.subs.size == 1) "y" else "ies"}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Money.fmt(b.total, cur), fontWeight = FontWeight.SemiBold)
                Text(pct(b.total, total), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null,
                Modifier.padding(start = 4.dp))
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { (b.total.toDouble() / total).toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().padding(start = 48.dp).height(6.dp),
            color = Color(b.color), strokeCap = StrokeCap.Round,
        )
    }
}

/** Money out and money in side by side, per day for short ranges and per month for long ones. */
@Composable
private fun InOutChart(out: List<Txn>, inn: List<Txn>, range: Range, cur: String) {
    val both = out + inn
    val first = maxOf(range.start, both.minOf { it.timestamp })
    val last = minOf(range.end, maxOf(System.currentTimeMillis(), both.maxOf { it.timestamp }) + 1)
    val byMonth = last - first > 62 * DAY
    val labelFmt = SimpleDateFormat(if (byMonth) "MMM" else "d MMM", Locale.getDefault())
    val keys = mutableListOf<Long>()
    val c = Calendar.getInstance().apply { timeInMillis = first; Periods.startOfDay(this); if (byMonth) set(Calendar.DAY_OF_MONTH, 1) }
    while (c.timeInMillis < last && keys.size < 400) {
        keys.add(c.timeInMillis)
        if (byMonth) c.add(Calendar.MONTH, 1) else c.add(Calendar.DAY_OF_MONTH, 1)
    }
    fun sum(list: List<Txn>): List<Long> {
        val v = LongArray(keys.size)
        list.forEach { t ->
            val i = keys.indexOfLast { it <= t.timestamp }
            if (i >= 0) v[i] += t.amount
        }
        return v.toList()
    }
    val outV = sum(out)
    val inV = sum(inn)
    val max = (outV + inV).maxOrNull()?.takeIf { it > 0 } ?: 1L
    val outColor = ExpenseRed
    val inColor = IncomeGreen
    val totalOut = out.sumOf { it.amount }
    val totalIn = inn.sumOf { it.amount }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Out", style = MaterialTheme.typography.labelMedium, color = outColor)
                    Text(Money.fmt(totalOut, cur), fontWeight = FontWeight.SemiBold)
                }
                Column(Modifier.weight(1f)) {
                    Text("In", style = MaterialTheme.typography.labelMedium, color = inColor)
                    Text(Money.fmt(totalIn, cur), fontWeight = FontWeight.SemiBold)
                }
                Column(Modifier.weight(1f)) {
                    Text("Difference", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text((if (totalIn >= totalOut) "+" else "−") + Money.fmt(kotlin.math.abs(totalIn - totalOut), cur), fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(10.dp))
            Canvas(Modifier.fillMaxWidth().height(130.dp)) {
                val n = keys.size.coerceAtLeast(1)
                val slot = size.width / n
                val w = (slot * 0.38f).coerceAtLeast(1f)
                for (i in 0 until n) {
                    val x = i * slot + slot * 0.1f
                    val ho = (outV.getOrElse(i) { 0L }.toFloat() / max) * size.height
                    val hi = (inV.getOrElse(i) { 0L }.toFloat() / max) * size.height
                    if (ho > 0f) drawRoundRect(outColor, Offset(x, size.height - ho), Size(w, ho), CornerRadius(w / 4, w / 4))
                    if (hi > 0f) drawRoundRect(inColor, Offset(x + w, size.height - hi), Size(w, hi), CornerRadius(w / 4, w / 4))
                }
            }
            if (keys.isNotEmpty()) Row(Modifier.fillMaxWidth()) {
                Text(labelFmt.format(Date(keys.first())), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                Text(labelFmt.format(Date(keys.last())), style = MaterialTheme.typography.labelSmall)
            }
            Text(
                "Out is spending" + (if (out.any { it.type == TxnType.TRANSFER }) " and transfers sent" else "") +
                    ". In is income and transfers received.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** Bars per day for short ranges, per month for long ones. */
@Composable
private fun TrendChart(list: List<Txn>, range: Range, cur: String) {
    val first = maxOf(range.start, list.minOf { it.timestamp })
    val last = minOf(range.end, maxOf(System.currentTimeMillis(), list.maxOf { it.timestamp }) + 1)
    val byMonth = last - first > 62 * DAY
    val labelFmt = SimpleDateFormat(if (byMonth) "MMM" else "d", Locale.getDefault())
    val buckets = linkedMapOf<Long, Long>()
    val c = Calendar.getInstance().apply { timeInMillis = first; Periods.startOfDay(this); if (byMonth) set(Calendar.DAY_OF_MONTH, 1) }
    while (c.timeInMillis < last && buckets.size < 400) {
        buckets[c.timeInMillis] = 0L
        if (byMonth) c.add(Calendar.MONTH, 1) else c.add(Calendar.DAY_OF_MONTH, 1)
    }
    val keys = buckets.keys.toList()
    list.forEach { t ->
        val k = keys.lastOrNull { it <= t.timestamp } ?: return@forEach
        buckets[k] = (buckets[k] ?: 0L) + t.amount
    }
    val values = buckets.values.toList()
    val max = values.maxOrNull()?.takeIf { it > 0 } ?: 1L
    val bar = MaterialTheme.colorScheme.primary
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("Highest ${if (byMonth) "month" else "day"}: ${Money.fmt(values.maxOrNull() ?: 0L, cur)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Canvas(Modifier.fillMaxWidth().height(110.dp)) {
                val n = values.size.coerceAtLeast(1)
                val slot = size.width / n
                val w = slot * 0.65f
                values.forEachIndexed { i, v ->
                    val h = v.toFloat() / max * size.height
                    if (h > 0f) drawRoundRect(bar, Offset(i * slot + (slot - w) / 2, size.height - h), Size(w, h), CornerRadius(w / 4, w / 4))
                }
            }
            if (keys.isNotEmpty()) Row(Modifier.fillMaxWidth()) {
                Text(labelFmt.format(Date(keys.first())), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                Text(labelFmt.format(Date(keys.last())), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
