@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.hashir.hisaab.ui

import android.os.Build
import android.app.AlarmManager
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavHostController
import com.hashir.hisaab.data.Periods
import com.hashir.hisaab.data.Reminder
import com.hashir.hisaab.data.Repeat
import com.hashir.hisaab.data.TaskItem
import com.hashir.hisaab.repo
import kotlinx.coroutines.launch
import java.util.Calendar

private val priorityColors = listOf(Color.Transparent, Color(0xFF64B5F6), Color(0xFFFFB74D), Color(0xFFE57373))
private val priorityNames = listOf("None", "Low", "Medium", "High")

private fun endOfToday(): Long = Periods.startOfToday() + 86_400_000L

// ---------------- Tasks ----------------

@Composable
fun TasksScreen(nav: NavHostController) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val tasks by remember { repo.db.tasks().all() }.collectAsState(initial = emptyList())
    var filter by rememberSaveable { mutableStateOf("TODAY") }
    var quick by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }

    val eod = endOfToday()
    val open = tasks.filter { !it.done }
    val shown = when (filter) {
        "TODAY" -> open.filter { it.dueAt != null && it.dueAt < eod }
        "UPCOMING" -> open.filter { it.dueAt != null && it.dueAt >= eod }
        "ANYTIME" -> open.filter { it.dueAt == null }
        "DONE" -> tasks.filter { it.done }.sortedByDescending { it.doneAt ?: 0 }
        else -> open
    }

    fun addQuick() {
        val title = quick.trim()
        if (title.isEmpty()) return
        val due = if (filter == "TODAY") Periods.startOfToday() else null
        scope.launch { repo.addTask(TaskItem(title = title, dueAt = due)) }
        quick = ""
    }

    Scaffold(
        contentWindowInsets = WindowInsetsNone,
        topBar = {
            TopAppBar(
                title = { Text("Tasks") },
                actions = {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Clear completed tasks") }, onClick = {
                            menu = false; scope.launch { repo.db.tasks().clearDone(System.currentTimeMillis()) }
                        })
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                val due = if (filter == "TODAY") Periods.startOfToday() else null
                ui.openTask(TaskItem(title = "", dueAt = due), true)
            }) { Icon(Icons.Filled.Add, "New task with details") }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item {
                OutlinedTextField(
                    value = quick, onValueChange = { quick = it },
                    placeholder = { Text(if (filter == "TODAY") "Add a to-do for today" else "Add a to-do") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Sentences),
                    keyboardActions = KeyboardActions(onDone = { addQuick() }),
                    trailingIcon = { if (quick.isNotBlank()) IconButton(onClick = { addQuick() }) { Icon(Icons.Filled.Add, "Add") } },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            item {
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val counts = mapOf(
                        "TODAY" to open.count { it.dueAt != null && it.dueAt < eod },
                        "UPCOMING" to open.count { it.dueAt != null && it.dueAt >= eod },
                        "ANYTIME" to open.count { it.dueAt == null },
                    )
                    listOf("TODAY" to "Today", "UPCOMING" to "Upcoming", "ANYTIME" to "Anytime", "ALL" to "All", "DONE" to "Done")
                        .forEach { (k, label) ->
                            item {
                                val n = counts[k]
                                FilterChip(filter == k, { filter = k }, { Text(if (n != null && n > 0) "$label $n" else label) })
                            }
                        }
                }
            }
            if (shown.isEmpty()) item {
                EmptyState(
                    if (filter == "DONE") "🗂️" else "🎉",
                    when (filter) { "TODAY" -> "Nothing due today"; "DONE" -> "No finished tasks yet"; else -> "No tasks here" },
                    "Type above to add a to-do, or tap + for one with a date, time and reminder.",
                )
            }
            items(shown, key = { it.id }) { t ->
                SwipeToDelete({ ui.deleteWithUndo("Task", { repo.deleteTask(t) }, { repo.restoreTask(t) }) }) {
                    TaskRow(t, onToggle = { scope.launch { repo.toggleTask(t) } }, onClick = { ui.openTask(t, false) })
                }
            }
            item { Spacer(Modifier.height(96.dp)) }
        }
    }
}

@Composable
private fun TaskRow(t: TaskItem, onToggle: () -> Unit, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val overdue = !t.done && t.dueAt != null &&
        (if (t.hasTime) t.dueAt < System.currentTimeMillis() else t.dueAt < Periods.startOfToday())
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = t.done, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f)) {
            Text(
                t.title, fontWeight = FontWeight.Medium,
                textDecoration = if (t.done) TextDecoration.LineThrough else null,
                color = if (t.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            val bits = buildList {
                t.dueAt?.let { add(if (t.hasTime) Fmt.dayTime(ctx, it) else Fmt.day(it)) }
                if (t.repeat != Repeat.NONE) add(Repeat.label(t.repeat))
                if (t.notes.isNotBlank()) add(t.notes.lines().first())
            }
            if (bits.isNotEmpty()) Text(
                bits.joinToString(" · "), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                color = if (overdue) ExpenseRed else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (t.remind && t.hasTime && !t.done) Icon(Icons.Filled.Notifications, "Has reminder", Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary)
        if (t.priority > 0) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(10.dp).background(priorityColors[t.priority], CircleShape))
        }
    }
}

@Composable
fun TaskEditor(initial: TaskItem, isNew: Boolean, onClose: () -> Unit) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf(initial.title) }
    var notes by rememberSaveable { mutableStateOf(initial.notes) }
    var due by rememberSaveable { mutableStateOf(initial.dueAt) }
    var hasTime by rememberSaveable { mutableStateOf(initial.hasTime) }
    var remind by rememberSaveable { mutableStateOf(initial.remind || (isNew && initial.hasTime)) }
    var priority by rememberSaveable { mutableIntStateOf(initial.priority) }
    var repeat by rememberSaveable { mutableStateOf(initial.repeat) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (isNew) runCatching { focus.requestFocus() } }

    fun save() {
        if (title.isBlank()) return
        val t = initial.copy(
            title = title.trim(), notes = notes.trim(), dueAt = due, hasTime = hasTime && due != null,
            remind = remind && hasTime && due != null, priority = priority,
            repeat = if (due == null) Repeat.NONE else repeat,
        )
        scope.launch { if (isNew) repo.addTask(t) else repo.updateTask(t); onClose() }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().imePadding()) {
                TopAppBar(
                    title = { Text(if (isNew) "New task" else "Edit task") },
                    navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close") } },
                    actions = {
                        if (!isNew) IconButton(onClick = { val t = initial; ui.deleteWithUndo("Task", { repo.deleteTask(t) }, { repo.restoreTask(t) }); onClose() }) {
                            Icon(Icons.Filled.Delete, "Delete")
                        }
                        TextButton(onClick = { save() }, enabled = title.isNotBlank()) { Text("Save", fontWeight = FontWeight.Bold) }
                    },
                    windowInsets = WindowInsetsNone,
                )
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    OutlinedTextField(
                        value = title, onValueChange = { title = it }, label = { Text("What needs doing?") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") },
                        minLines = 2, modifier = Modifier.fillMaxWidth(),
                    )

                    Text("When", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val today = Periods.startOfToday()
                        FilterChip(due == null, { due = null; hasTime = false }, { Text("No date") })
                        FilterChip(due != null && sameDay(due!!, today), { due = keepTime(today, due, hasTime) }, { Text("Today") })
                        FilterChip(due != null && sameDay(due!!, today + 86_400_000L),
                            { due = keepTime(today + 86_400_000L, due, hasTime) }, { Text("Tomorrow") })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        OutlinedButton(onClick = {
                            pickDate(ctx, due ?: System.currentTimeMillis()) { d -> due = keepTime(d, due, hasTime) }
                        }, modifier = Modifier.weight(1f)) { Text(due?.let { Fmt.day(it) } ?: "Pick a day") }
                        OutlinedButton(onClick = {
                            val base = due ?: Periods.startOfToday()
                            val start = if (hasTime) base else base + 9 * 3_600_000L
                            pickTime(ctx, start) { d -> due = d; hasTime = true; remind = true }
                        }, modifier = Modifier.weight(1f)) {
                            Text(if (hasTime && due != null) Fmt.time(ctx, due!!) else "Add a time")
                        }
                    }
                    if (hasTime && due != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("Remind me")
                                Text("A notification at that time", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = remind, onCheckedChange = { remind = it })
                        }
                        TextButton(onClick = { hasTime = false; remind = false; due = due?.let { startOfDayOf(it) } }) {
                            Text("Remove time")
                        }
                    }
                    if (due != null) {
                        Text("Repeat", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Repeat.all.forEach { r -> FilterChip(repeat == r, { repeat = r }, { Text(Repeat.label(r)) }) }
                        }
                    }

                    Text("Priority", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        priorityNames.forEachIndexed { i, n -> FilterChip(priority == i, { priority = i }, { Text(n) }) }
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { save() }, enabled = title.isNotBlank(), modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text("Save")
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

private fun sameDay(a: Long, b: Long) = startOfDayOf(a) == startOfDayOf(b)

private fun startOfDayOf(t: Long): Long =
    Calendar.getInstance().apply { timeInMillis = t; Periods.startOfDay(this) }.timeInMillis

/** Moves to a new day but keeps the time of day that was already set. */
private fun keepTime(day: Long, old: Long?, hasTime: Boolean): Long {
    if (old == null || !hasTime) return startOfDayOf(day)
    return startOfDayOf(day) + (old - startOfDayOf(old))
}

// ---------------- Reminders ----------------

@Composable
fun RemindersScreen(nav: NavHostController) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val list by remember { repo.db.reminders().all() }.collectAsState(initial = emptyList())
    val exactOk = Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    val notifOk = androidx.core.app.NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    Scaffold(
        contentWindowInsets = WindowInsetsNone,
        topBar = { TopAppBar(title = { Text("Reminders") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                ui.openReminder(Reminder(title = "", at = System.currentTimeMillis() + 3_600_000L), true)
            }) { Icon(Icons.Filled.Add, "New reminder") }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            if (!notifOk || !exactOk) item {
                Card(
                    onClick = { nav.navigate("battery") },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(if (!notifOk) "Notifications are off for Hisaab" else "Reminders may arrive late",
                            fontWeight = FontWeight.SemiBold)
                        Text("Tap to fix this so reminders show on time.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (!batteryUnrestricted(ctx)) item {
                Card(
                    onClick = { nav.navigate("battery") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Text(
                        "Your phone's battery saver can make reminders late. Tap for the steps for this phone.",
                        Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (list.isEmpty()) item {
                EmptyState("⏰", "No reminders yet", "Tap + and pick a time. You'll get a notification then, nothing else.")
            }
            items(list, key = { it.id }) { r ->
                val past = !r.enabled || r.at < System.currentTimeMillis()
                SwipeToDelete({ ui.deleteWithUndo("Reminder", { repo.deleteReminder(r) }, { repo.restoreReminder(r) }) }) {
                Row(
                    Modifier.fillMaxWidth().clickable { ui.openReminder(r, false) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(r.title, fontWeight = FontWeight.Medium,
                            color = if (past) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        Text(
                            Fmt.dayTime(ctx, r.at) + if (r.repeat != Repeat.NONE) " · " + Repeat.label(r.repeat) else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = r.enabled, onCheckedChange = { on ->
                        scope.launch {
                            var at = r.at
                            if (on && at < System.currentTimeMillis()) {
                                at = Periods.nextOccurrence(at, r.repeat) ?: (at + 86_400_000L * ((System.currentTimeMillis() - at) / 86_400_000L + 1))
                            }
                            repo.updateReminder(r.copy(enabled = on, at = at))
                        }
                    })
                }
                }
            }
            item { Spacer(Modifier.height(96.dp)) }
        }
    }
}

@Composable
fun ReminderEditor(initial: Reminder, isNew: Boolean, onClose: () -> Unit) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf(initial.title) }
    var at by rememberSaveable { mutableLongStateOf(initial.at) }
    var repeat by rememberSaveable { mutableStateOf(initial.repeat) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (isNew) runCatching { focus.requestFocus() } }
    val inPast = at <= System.currentTimeMillis() && repeat == Repeat.NONE

    fun save() {
        if (title.isBlank()) return
        var time = at
        if (time <= System.currentTimeMillis()) time = Periods.nextOccurrence(time, repeat) ?: time
        val r = initial.copy(title = title.trim(), at = time, repeat = repeat, enabled = time > System.currentTimeMillis())
        scope.launch { if (isNew) repo.addReminder(r) else repo.updateReminder(r); onClose() }
    }

    fun preset(hour: Int, dayOffset: Int): Long = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_MONTH, dayOffset)
        set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().imePadding()) {
                TopAppBar(
                    title = { Text(if (isNew) "New reminder" else "Edit reminder") },
                    navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close") } },
                    actions = {
                        if (!isNew) IconButton(onClick = { val r = initial; ui.deleteWithUndo("Reminder", { repo.deleteReminder(r) }, { repo.restoreReminder(r) }); onClose() }) {
                            Icon(Icons.Filled.Delete, "Delete")
                        }
                        TextButton(onClick = { save() }, enabled = title.isNotBlank() && !inPast) { Text("Save", fontWeight = FontWeight.Bold) }
                    },
                    windowInsets = WindowInsetsNone,
                )
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    OutlinedTextField(
                        value = title, onValueChange = { title = it }, label = { Text("Remind me to…") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                    Text("When", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(false, { at = System.currentTimeMillis() + 30 * 60_000L }, { Text("In 30 min") })
                        FilterChip(false, { at = System.currentTimeMillis() + 60 * 60_000L }, { Text("In 1 hour") })
                        val tonight = preset(21, 0)
                        if (tonight > System.currentTimeMillis()) FilterChip(false, { at = tonight }, { Text("Tonight 9 PM") })
                        FilterChip(false, { at = preset(9, 1) }, { Text("Tomorrow 9 AM") })
                    }
                    OutlinedButton(onClick = { pickDateTime(ctx, at) { at = it } }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text("🗓  " + Fmt.dayTime(ctx, at))
                    }
                    if (inPast) Text("That time has passed. Pick a later one.", color = ExpenseRed,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    Text("Repeat", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Repeat.all.forEach { r -> FilterChip(repeat == r, { repeat = r }, { Text(Repeat.label(r)) }) }
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { save() }, enabled = title.isNotBlank() && !inPast, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text("Save")
                    }
                }
            }
        }
    }
}
