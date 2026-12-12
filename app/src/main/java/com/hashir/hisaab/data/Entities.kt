package com.hashir.hisaab.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

object TxnType {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
}

object TxnStatus {
    const val CONFIRMED = "CONFIRMED"
    /** Detected from a notification, SMS or email and waiting for you to confirm it. */
    const val PENDING = "PENDING"
}

object TxnSource {
    const val MANUAL = "MANUAL"
    const val NOTIFICATION = "NOTIFICATION"
    const val SMS = "SMS"
    const val EMAIL = "EMAIL"
    const val RECURRING = "RECURRING"
}

@Entity(
    tableName = "transactions",
    indices = [Index("timestamp"), Index("status"), Index("dirty")]
)
data class Txn(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val amount: Double,
    val type: String = TxnType.EXPENSE,
    val categoryId: Long? = null,
    val account: String = "Cash",
    val note: String = "",
    val merchant: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val status: String = TxnStatus.CONFIRMED,
    val source: String = TxnSource.MANUAL,
    /** True when this row changed since the last push to the Google Sheet. */
    val dirty: Boolean = true,
    /** Soft delete, so the deletion can reach the Sheet before the row is removed. */
    val deleted: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val emoji: String,
    val color: Long,
    /** Monthly budget for this category. 0 means no budget set. */
    val budget: Double = 0.0,
    val isIncome: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(tableName = "recurring")
data class Recurring(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amount: Double,
    val type: String = TxnType.EXPENSE,
    val categoryId: Long? = null,
    val account: String = "Cash",
    /** Day of the month it is due, 1 to 28 (or 31, clamped to the month's last day). */
    val dayOfMonth: Int,
    val remindDaysBefore: Int = 1,
    /** When true it's added as a confirmed transaction on the due day, otherwise it waits for you in the inbox. */
    val autoAdd: Boolean = false,
    /** yyyyMM of the last month a transaction was created for. */
    val lastAddedMonth: Int = 0,
    /** yyyyMM of the last month a reminder was shown for. */
    val lastRemindedMonth: Int = 0,
    val active: Boolean = true,
)

object Repeat {
    const val NONE = "NONE"
    const val DAILY = "DAILY"
    const val WEEKLY = "WEEKLY"
    const val MONTHLY = "MONTHLY"
    val all = listOf(NONE, DAILY, WEEKLY, MONTHLY)
    fun label(r: String) = when (r) {
        DAILY -> "Every day"
        WEEKLY -> "Every week"
        MONTHLY -> "Every month"
        else -> "Doesn't repeat"
    }
}

@Entity(tableName = "tasks", indices = [Index("done")])
data class TaskItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    /** Due day (and time, when hasTime) in millis, or null for no date. */
    val dueAt: Long? = null,
    val hasTime: Boolean = false,
    /** Whether a notification fires at dueAt. Needs hasTime. */
    val remind: Boolean = false,
    /** 0 none, 1 low, 2 medium, 3 high. */
    val priority: Int = 0,
    val repeat: String = Repeat.NONE,
    val done: Boolean = false,
    val doneAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "reminders")
data class Reminder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val at: Long,
    val repeat: String = Repeat.NONE,
    val enabled: Boolean = true,
)

/** What the notification and SMS readers saw, kept on the phone so you can check and tune detection. */
@Entity(tableName = "detection_log", indices = [Index("hash")])
data class DetectionEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,
    val sender: String,
    val text: String,
    val at: Long = System.currentTimeMillis(),
    val hash: String,
    val parsedAmount: Double? = null,
    val parsedType: String? = null,
    val txnId: String? = null,
)
