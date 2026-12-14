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
    version = 6,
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
            val key = try {
                DbKey.get(ctx)
            } catch (e: DbKey.KeyLost) {
                // The phone's Keystore no longer has the key (for example after a reset of the screen lock
                // or a system restore). Set the unreadable file aside with a copy of its key, start empty,
                // and say so on Home, where Restore everything brings the data back from the Sheet.
                val tag = System.currentTimeMillis().toString()
                val f = ctx.getDatabasePath(NAME)
                if (f.exists()) f.renameTo(java.io.File(f.parentFile, "$NAME.unreadable-$tag"))
                java.io.File(f.path + "-wal").delete(); java.io.File(f.path + "-shm").delete()
                DbKey.keepOldKey(ctx, tag)
                ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putLong("dbSetAsideAt", tag.toLong()).apply()
                DbKey.newKey(ctx)
            }
            return Room.databaseBuilder(ctx, AppDb::class.java, NAME)
                .openHelperFactory(SupportOpenHelperFactory(key))
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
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

/**
 * Version 5 keeps money in paisa (whole numbers) instead of rupees with decimals, so totals add up
 * exactly. SQLite can't change a column's type, so each table with money in it is copied into a new
 * table with the amounts times 100, rounded, and the old one is dropped. Nothing else changes.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    private fun rebuild(db: SupportSQLiteDatabase, table: String, create: String, columns: List<String>, money: Set<String>, indices: List<String>) {
        db.execSQL(create.replace("`$table`", "`${table}_new`"))
        val select = columns.joinToString(", ") { c ->
            if (c in money) "CAST(ROUND(`$c` * 100) AS INTEGER)" else "`$c`"
        }
        db.execSQL("INSERT INTO `${table}_new` (${columns.joinToString(", ") { "`$it`" }}) SELECT $select FROM `$table`")
        db.execSQL("DROP TABLE `$table`")
        db.execSQL("ALTER TABLE `${table}_new` RENAME TO `$table`")
        indices.forEach { db.execSQL(it) }
    }

    override fun migrate(db: SupportSQLiteDatabase) {
        rebuild(db, "transactions",
            "CREATE TABLE IF NOT EXISTS `transactions` (`id` TEXT NOT NULL, `amount` INTEGER NOT NULL, `type` TEXT NOT NULL, `categoryId` INTEGER, `account` TEXT NOT NULL, `note` TEXT NOT NULL, `merchant` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `status` TEXT NOT NULL, `source` TEXT NOT NULL, `dirty` INTEGER NOT NULL, `deleted` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `toAccount` TEXT NOT NULL DEFAULT '', `deletedAt` INTEGER, PRIMARY KEY(`id`))",
            listOf("id", "amount", "type", "categoryId", "account", "note", "merchant", "timestamp", "status", "source", "dirty", "deleted", "updatedAt", "toAccount", "deletedAt"),
            setOf("amount"),
            listOf(
                "CREATE INDEX IF NOT EXISTS `index_transactions_timestamp` ON `transactions` (`timestamp`)",
                "CREATE INDEX IF NOT EXISTS `index_transactions_status` ON `transactions` (`status`)",
                "CREATE INDEX IF NOT EXISTS `index_transactions_dirty` ON `transactions` (`dirty`)",
            ))
        rebuild(db, "categories",
            "CREATE TABLE IF NOT EXISTS `categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `color` INTEGER NOT NULL, `budget` INTEGER NOT NULL, `isIncome` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `groupId` INTEGER)",
            listOf("id", "name", "emoji", "color", "budget", "isIncome", "sortOrder", "groupId"), setOf("budget"), emptyList())
        rebuild(db, "recurring",
            "CREATE TABLE IF NOT EXISTS `recurring` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `amount` INTEGER NOT NULL, `type` TEXT NOT NULL, `categoryId` INTEGER, `account` TEXT NOT NULL, `dayOfMonth` INTEGER NOT NULL, `remindDaysBefore` INTEGER NOT NULL, `autoAdd` INTEGER NOT NULL, `lastAddedMonth` INTEGER NOT NULL, `lastRemindedMonth` INTEGER NOT NULL, `active` INTEGER NOT NULL)",
            listOf("id", "name", "amount", "type", "categoryId", "account", "dayOfMonth", "remindDaysBefore", "autoAdd", "lastAddedMonth", "lastRemindedMonth", "active"),
            setOf("amount"), emptyList())
        rebuild(db, "detection_log",
            "CREATE TABLE IF NOT EXISTS `detection_log` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `source` TEXT NOT NULL, `sender` TEXT NOT NULL, `text` TEXT NOT NULL, `at` INTEGER NOT NULL, `hash` TEXT NOT NULL, `parsedAmount` INTEGER, `parsedType` TEXT, `txnId` TEXT)",
            listOf("id", "source", "sender", "text", "at", "hash", "parsedAmount", "parsedType", "txnId"), setOf("parsedAmount"),
            listOf("CREATE INDEX IF NOT EXISTS `index_detection_log_hash` ON `detection_log` (`hash`)"))
        rebuild(db, "goals",
            "CREATE TABLE IF NOT EXISTS `goals` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `target` INTEGER NOT NULL, `saved` INTEGER NOT NULL, `targetDate` INTEGER, `createdAt` INTEGER NOT NULL, `done` INTEGER NOT NULL)",
            listOf("id", "name", "emoji", "target", "saved", "targetDate", "createdAt", "done"), setOf("target", "saved"), emptyList())
        rebuild(db, "debts",
            "CREATE TABLE IF NOT EXISTS `debts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `person` TEXT NOT NULL, `original` INTEGER NOT NULL, `remaining` INTEGER NOT NULL, `theyOweMe` INTEGER NOT NULL, `note` TEXT NOT NULL, `dueAt` INTEGER, `createdAt` INTEGER NOT NULL, `settled` INTEGER NOT NULL)",
            listOf("id", "person", "original", "remaining", "theyOweMe", "note", "dueAt", "createdAt", "settled"), setOf("original", "remaining"), emptyList())
        rebuild(db, "accounts",
            "CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `opening` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL)",
            listOf("id", "name", "opening", "sortOrder"), setOf("opening"),
            listOf("CREATE UNIQUE INDEX IF NOT EXISTS `index_accounts_name` ON `accounts` (`name`)"))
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

/** Version 6 lets entries in What was read be deleted one at a time or all at once, without reading them again. */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `detection_log` ADD COLUMN `hidden` INTEGER NOT NULL DEFAULT 0")
    }
}
