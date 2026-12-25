package com.hashir.hisaab.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.hashir.hisaab.data.Reminder
import com.hashir.hisaab.data.TaskItem
import com.hashir.hisaab.data.Txn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Which editor is open. Editors float over every screen, so the quick-add shortcut works anywhere. */
class UiState(private val scope: CoroutineScope) {
    val snackbar = SnackbarHostState()

    var txn by mutableStateOf<Txn?>(null)
    var txnIsNew by mutableStateOf(false)
    /** The alert a payment is being added from, so saving it teaches Hisaab that wording. */
    var txnFrom by mutableStateOf<com.hashir.hisaab.data.DetectionEntry?>(null)
    var task by mutableStateOf<TaskItem?>(null)
    var taskIsNew by mutableStateOf(false)
    var reminder by mutableStateOf<Reminder?>(null)
    var reminderIsNew by mutableStateOf(false)

    fun openTxn(t: Txn, isNew: Boolean, from: com.hashir.hisaab.data.DetectionEntry? = null) { txn = t; txnIsNew = isNew; txnFrom = from }
    fun openTask(t: TaskItem, isNew: Boolean) { task = t; taskIsNew = isNew }
    fun openReminder(r: Reminder, isNew: Boolean) { reminder = r; reminderIsNew = isNew }

    /** Deletes [what] (into the Recycle bin) and offers Undo for a few seconds. */
    fun deleteWithUndo(what: String, delete: suspend () -> Unit, undo: suspend () -> Unit) {
        scope.launch {
            delete()
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar("$what moved to the Recycle bin", actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) undo()
        }
    }

    /** Does [act], shows [message] with Undo for a few seconds, and runs [undo] if it's pressed. */
    fun withUndo(message: String, act: suspend () -> Unit, undo: suspend () -> Unit) {
        scope.launch {
            act()
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) undo()
        }
    }
}

val LocalUi = staticCompositionLocalOf<UiState> { error("No UiState") }

@Composable
fun Editors(ui: UiState) {
    // Keyed on the item opened, so opening another one (like the widget's + while an edit is open)
    // starts a fresh editor instead of keeping the last one's typed values.
    ui.txn?.let { androidx.compose.runtime.key(System.identityHashCode(it)) { TxnEditor(it, ui.txnIsNew) { ui.txn = null; ui.txnFrom = null } } }
    ui.task?.let { androidx.compose.runtime.key(System.identityHashCode(it)) { TaskEditor(it, ui.taskIsNew) { ui.task = null } } }
    ui.reminder?.let { androidx.compose.runtime.key(System.identityHashCode(it)) { ReminderEditor(it, ui.reminderIsNew) { ui.reminder = null } } }
}
