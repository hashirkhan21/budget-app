package com.hashir.hisaab.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [Txn::class, Category::class, Recurring::class, TaskItem::class, Reminder::class, DetectionEntry::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDb : RoomDatabase() {
    abstract fun txns(): TxnDao
    abstract fun categories(): CategoryDao
    abstract fun recurring(): RecurringDao
    abstract fun tasks(): TaskDao
    abstract fun reminders(): ReminderDao
    abstract fun detection(): DetectionDao

    companion object {
        @Volatile private var instance: AppDb? = null
        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "hisaab.db")
                .build().also { instance = it }
        }
    }
}

object DefaultCategories {
    fun list(): List<Category> {
        var i = 0
        fun c(name: String, emoji: String, color: Long, income: Boolean = false) =
            Category(name = name, emoji = emoji, color = color, isIncome = income, sortOrder = i++)
        return listOf(
            c("Food", "🍔", 0xFFE57373),
            c("Groceries", "🛒", 0xFF81C784),
            c("Transport", "🚗", 0xFF64B5F6),
            c("Bills", "💡", 0xFFFFB74D),
            c("Mobile & Internet", "📱", 0xFF4DD0E1),
            c("Shopping", "🛍️", 0xFFBA68C8),
            c("Health", "💊", 0xFFF06292),
            c("Education", "📚", 0xFF7986CB),
            c("Entertainment", "🎬", 0xFFFF8A65),
            c("Family & Gifts", "🎁", 0xFFA1887F),
            c("Transfers", "🔁", 0xFF90A4AE),
            c("Other", "📦", 0xFFB0BEC5),
            c("Salary", "💼", 0xFF4CAF50, income = true),
            c("Freelance", "💻", 0xFF26A69A, income = true),
            c("Received", "📥", 0xFF66BB6A, income = true),
            c("Other income", "➕", 0xFF9CCC65, income = true),
        )
    }
}
