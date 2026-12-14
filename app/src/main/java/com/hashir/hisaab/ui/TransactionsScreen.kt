package com.hashir.hisaab.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.hashir.hisaab.data.Category
import com.hashir.hisaab.data.Money
import com.hashir.hisaab.data.Txn
import com.hashir.hisaab.data.TxnStatus
import com.hashir.hisaab.data.TxnType
import com.hashir.hisaab.repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the transactions list is filtered by. */
data class TxnFilter(val type: String = "ALL", val account: String? = null, val cat: Long = -1, val query: String = "") {
    /** The search as a LIKE pattern, or "" for none. Commas are dropped so "1,250" finds 1250. */
    val like: String get() {
        val q = query.trim().replace(",", "")
        if (q.isEmpty()) return ""
        return "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
    }
}

/**
 * Keeps the list's filters and loads it in pages from the database, so a long history stays quick.
 * The list grows by [PAGE] rows each time you scroll near its end.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class TransactionsViewModel(catFilter: Long) : ViewModel() {
    private val _filter = MutableStateFlow(TxnFilter(cat = catFilter))
    val filter: StateFlow<TxnFilter> = _filter
    private val limit = MutableStateFlow(PAGE)

    /** The filters with the search text settled for a moment, so each key press doesn't run a query. */
    private val settled = _filter.debounce { if (it.query.isEmpty()) 0L else 250L }.distinctUntilChanged()

    val list: StateFlow<List<Txn>> = combine(settled, limit) { f, n -> f to n }
        .flatMapLatest { (f, n) -> repo.db.txns().search(f.type, f.account, f.cat, f.like, n) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val anyAtAll: StateFlow<Boolean> = repo.db.txns().count().map { it > 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun update(change: (TxnFilter) -> TxnFilter) {
        _filter.value = change(_filter.value)
        limit.value = PAGE
    }

    /** Loads the next page if the last one came back full. */
    fun loadMore(loaded: Int) {
        if (loaded >= limit.value) limit.value = loaded + PAGE
    }

    suspend fun everything(): List<Txn> = _filter.value.let { f -> repo.db.txns().searchAll(f.type, f.account, f.cat, f.like) }

    companion object { const val PAGE = 150 }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(nav: NavHostController, catFilter: Long) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val vm: TransactionsViewModel = viewModel(key = "txns$catFilter") { TransactionsViewModel(catFilter) }
    val prefs by repo.prefs.state.collectAsState()
    val cats by remember { repo.db.categories().all() }.collectAsState(initial = emptyList())
    val catMap = cats.associateBy { it.id }
    val f by vm.filter.collectAsState()
    val list by vm.list.collectAsState()
    val anyAtAll by vm.anyAtAll.collectAsState()
    val groups = remember(list) { list.groupBy { Fmt.day(it.timestamp) } }

    val state = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= state.layoutInfo.totalItemsCount - 10
        }
    }
    LaunchedEffect(nearEnd, list.size) { if (nearEnd && list.isNotEmpty()) vm.loadMore(list.size) }

    Scaffold(
        contentWindowInsets = WindowInsetsNone,
        topBar = {
            TopAppBar(
                title = { Text("Money") },
                actions = {
                    IconButton(onClick = { scope.launch { exportCsv(ctx, vm.everything(), catMap) } }) {
                        Icon(Icons.Filled.Share, "Export as spreadsheet file")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { ui.openTxn(Txn(amount = 0L, account = f.account ?: prefs.accounts.firstOrNull() ?: "Cash",
                    categoryId = f.cat.takeIf { it >= 0 }), true) },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Add") },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), state = state) {
            item {
                OutlinedTextField(
                    value = f.query, onValueChange = { q -> vm.update { it.copy(query = q) } },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = {
                        if (f.query.isNotEmpty()) IconButton(onClick = { vm.update { it.copy(query = "") } }) { Icon(Icons.Filled.Close, "Clear") }
                    },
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
                    item { FilterChip(f.type == "ALL", { vm.update { it.copy(type = "ALL") } }, { Text("All") }) }
                    item { FilterChip(f.type == TxnType.EXPENSE, { vm.update { it.copy(type = TxnType.EXPENSE) } }, { Text("Spent") }) }
                    item { FilterChip(f.type == TxnType.INCOME, { vm.update { it.copy(type = TxnType.INCOME) } }, { Text("Received") }) }
                    item { FilterChip(f.type == TxnType.TRANSFER, { vm.update { it.copy(type = TxnType.TRANSFER) } }, { Text("Transfers") }) }
                    items(prefs.accounts) { a ->
                        FilterChip(f.account == a, { vm.update { it.copy(account = if (it.account == a) null else a) } }, { Text(a) })
                    }
                }
            }
            if (f.cat >= 0) item {
                val c = catMap[f.cat]
                FilterChip(
                    selected = true, onClick = { vm.update { it.copy(cat = -1) } },
                    label = { Text("${c?.emoji ?: ""} ${c?.name ?: "Category"}") },
                    trailingIcon = { Icon(Icons.Filled.Close, "Remove filter", Modifier.size(16.dp)) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            if (list.isEmpty()) item {
                EmptyState("🔎", if (!anyAtAll) "No transactions yet" else "Nothing matches",
                    if (!anyAtAll) "Tap Add to record your first one." else "Try another search or filter.")
            }
            groups.forEach { (day, txs) ->
                item(key = "h$day") {
                    val net = txs.filter { it.status == TxnStatus.CONFIRMED && it.type != TxnType.TRANSFER }
                        .sumOf { if (it.type == TxnType.INCOME) it.amount else -it.amount }
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) {
                        Text(day, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Text(Money.fmt(net, prefs.currency), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(txs, key = { it.id }) { t ->
                    SwipeToDelete({ ui.deleteWithUndo("Payment", { repo.deleteTxn(t) }, { repo.restoreTxn(t) }) }) {
                        TxnRow(t, catMap, prefs.currency) { ui.openTxn(t, false) }
                    }
                }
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
            w.write("Date,Type,Amount,Category,Account,To account,Name,Note,Status\n")
            list.forEach { t ->
                w.write(listOf(
                    fmt.format(Date(t.timestamp)), t.type, Money.plain(t.amount),
                    esc(t.categoryId?.let { cats[it]?.name } ?: ""), esc(t.account), esc(t.toAccount), esc(t.merchant), esc(t.note), t.status,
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
