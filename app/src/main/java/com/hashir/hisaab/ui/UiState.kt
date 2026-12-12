package com.hashir.hisaab.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.hashir.hisaab.data.Reminder
import com.hashir.hisaab.data.TaskItem
import com.hashir.hisaab.data.Txn

/** Which editor is open. Editors float over every screen, so the quick-add shortcut works anywhere. */
class UiState {
    var txn by mutableStateOf<Txn?>(null)
    var txnIsNew by mutableStateOf(false)
    var task by mutableStateOf<TaskItem?>(null)
    var taskIsNew by mutableStateOf(false)
    var reminder by mutableStateOf<Reminder?>(null)
    var reminderIsNew by mutableStateOf(false)

    fun openTxn(t: Txn, isNew: Boolean) { txn = t; txnIsNew = isNew }
    fun openTask(t: TaskItem, isNew: Boolean) { task = t; taskIsNew = isNew }
    fun openReminder(r: Reminder, isNew: Boolean) { reminder = r; reminderIsNew = isNew }
}

val LocalUi = staticCompositionLocalOf<UiState> { error("No UiState") }

@Composable
fun Editors(ui: UiState) {
    ui.txn?.let { TxnEditor(it, ui.txnIsNew) { ui.txn = null } }
    ui.task?.let { TaskEditor(it, ui.taskIsNew) { ui.task = null } }
    ui.reminder?.let { ReminderEditor(it, ui.reminderIsNew) { ui.reminder = null } }
}
