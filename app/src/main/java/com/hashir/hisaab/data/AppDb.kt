package com.hashir.hisaab.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        Txn::class, Category::class, Recurring::class, TaskItem::class, Reminder::class, DetectionEntry::class,
        MerchantRule::class, Goal::class, Debt::class, CategoryGroup::class, Account::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class AppDb : RoomDatabase() {
    abstract fun txns(): TxnDao
    abstract fun categories(): CategoryDao
    abstract fun recurring(): RecurringDao
    abstract fun tasks(): TaskDao
    abstract fun reminders(): ReminderDao
    abstract fun detection(): DetectionDao
    abstract fun rules(): MerchantRuleDao
    abstract fun goals(): GoalDao
    abstract fun debts(): DebtDao
    abstract fun groups(): CategoryGroupDao
    abstract fun accounts(): AccountDao
    abstract fun backup(): BackupDao

    companion object {
        @Volatile private var instance: AppDb? = null
        /** The encrypted database. Older builds used a plain file called hisaab.db. */
        const val NAME = "hisaab-secure.db"

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: open(context.applicationContext).also { instance = it }
        }

        private fun open(ctx: Context): AppDb {
            System.loadLibrary("sqlcipher")
            var key = DbKey.get(ctx)
            if (key == null) {
                // The phone can no longer unlock the old key (rare, for example after a system reset of
                // the Keystore). Set the unreadable file aside and start empty; Restore everything brings
                // the data back from the Sheet.
                val f = ctx.getDatabasePath(NAME)
                if (f.exists()) f.renameTo(java.io.File(f.parentFile, "$NAME.unreadable-${System.currentTimeMillis()}"))
                java.io.File(f.path + "-wal").delete(); java.io.File(f.path + "-shm").delete()
                key = DbKey.newKey(ctx)
            }
            return Room.databaseBuilder(ctx, AppDb::class.java, NAME)
                .openHelperFactory(SupportOpenHelperFactory(key))
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
        }
    }
}

/**
 * Version 2 adds transfers, learned payee categories, savings goals, lent/borrowed money and main
 * categories. It only adds columns and tables, so everything already in the app is kept.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `toAccount` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `categories` ADD COLUMN `groupId` INTEGER")
        db.execSQL("CREATE TABLE IF NOT EXISTS `category_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `color` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `merchant_rules` (`merchant` TEXT NOT NULL, `categoryId` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`merchant`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `goals` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `target` REAL NOT NULL, `saved` REAL NOT NULL, `targetDate` INTEGER, `createdAt` INTEGER NOT NULL, `done` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `debts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `person` TEXT NOT NULL, `original` REAL NOT NULL, `remaining` REAL NOT NULL, `theyOweMe` INTEGER NOT NULL, `note` TEXT NOT NULL, `dueAt` INTEGER, `createdAt` INTEGER NOT NULL, `settled` INTEGER NOT NULL)")
    }
}

/** Version 3 adds the Recycle bin: a deletion time on payments, tasks and reminders. Nothing is removed. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `deletedAt` INTEGER")
        db.execSQL("UPDATE `transactions` SET `deletedAt` = `updatedAt` WHERE `deleted` = 1")
        db.execSQL("ALTER TABLE `tasks` ADD COLUMN `deletedAt` INTEGER")
        db.execSQL("ALTER TABLE `reminders` ADD COLUMN `deletedAt` INTEGER")
    }
}

/**
 * Version 4 adds the accounts table. It starts empty and the app fills it from your saved account
 * list on the next start (Repo.ensureAccounts), so nothing is lost.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `opening` REAL NOT NULL, `sortOrder` INTEGER NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_accounts_name` ON `accounts` (`name`)")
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
