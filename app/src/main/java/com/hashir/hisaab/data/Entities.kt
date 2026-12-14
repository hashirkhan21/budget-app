package com.hashir.hisaab.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

object TxnType {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
    /** Money moved between two of your own accounts. Not spending and not income. */
    const val TRANSFER = "TRANSFER"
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
    /** In paisa: Rs 250.50 is 25050. Whole numbers add up exactly. */
    val amount: Long,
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
    /** For a transfer, the account the money went to. Empty otherwise. */
    @ColumnInfo(defaultValue = "") val toAccount: String = "",
    /** When it went to the Recycle bin. 0 means deleted for good, waiting for the Sheet to hear about it. */
    val deletedAt: Long? = null,
)

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val emoji: String,
    val color: Long,
    /** Monthly budget for this category, in paisa. 0 means no budget set. */
    val budget: Long = 0,
    val isIncome: Boolean = false,
    val sortOrder: Int = 0,
    /** The main category this one sits under, such as Office for "Office travel". Null when it has none. */
    val groupId: Long? = null,
)

/** A main category that groups other categories, such as Office over office travel and office food. */
@Entity(tableName = "category_groups")
data class CategoryGroup(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val emoji: String = "🗂️",
    val color: Long = 0xFF7986CB,
    val sortOrder: Int = 0,
)

@Entity(tableName = "recurring")
data class Recurring(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** In paisa. */
    val amount: Long,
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
    /** When it went to the Recycle bin, or null when it's in your list. */
    val deletedAt: Long? = null,
)

@Entity(tableName = "reminders")
data class Reminder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val at: Long,
    val repeat: String = Repeat.NONE,
    val enabled: Boolean = true,
    /** When it went to the Recycle bin, or null when it's in your list. */
    val deletedAt: Long? = null,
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
    /** In paisa. */
    val parsedAmount: Long? = null,
    val parsedType: String? = null,
    val txnId: String? = null,
    /** Deleted from the What was read list. The row stays a while so the same message isn't read again. */
    @ColumnInfo(defaultValue = "0") val hidden: Boolean = false,
)

/** The category you last picked for a payee, so the next payment to them is filled in for you. */
@Entity(tableName = "merchant_rules")
data class MerchantRule(
    /** Payee name, lowercased and trimmed. */
    @PrimaryKey val merchant: String,
    val categoryId: Long,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "goals")
data class Goal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val emoji: String = "🎯",
    /** In paisa. */
    val target: Long,
    val saved: Long = 0,
    val targetDate: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val done: Boolean = false,
)

/** Money you lent to someone or borrowed from them (udhaar). */
@Entity(tableName = "debts")
data class Debt(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val person: String,
    /** In paisa. */
    val original: Long,
    val remaining: Long,
    /** True when they owe you, false when you owe them. */
    val theyOweMe: Boolean,
    val note: String = "",
    val dueAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val settled: Boolean = false,
)

/**
 * One of your money accounts, such as Cash or SadaPay. Payments point at an account by its name,
 * so renaming one renames it on every payment, bill and app link at once (see Repo.renameAccount).
 */
@Entity(tableName = "accounts", indices = [Index(value = ["name"], unique = true)])
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Starting amount in paisa, so the balance matches what the banking app shows. */
    val opening: Long = 0,
    /** 0 is the default account, picked first when you add something. */
    val sortOrder: Int = 0,
)

/** A sum per account, used for balances. */
data class NameTotal(val name: String, val total: Long)

/** A payment you make often, offered as a one-tap shortcut when adding. */
data class Template(
    val merchant: String,
    val categoryId: Long?,
    val account: String,
    val type: String,
    val amount: Long,
    val n: Int,
    val last: Long,
)
