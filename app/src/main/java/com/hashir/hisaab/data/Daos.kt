package com.hashir.hisaab.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TxnDao {
    @Query("SELECT * FROM transactions WHERE deleted = 0 AND status = 'CONFIRMED' AND timestamp >= :from AND timestamp < :to ORDER BY timestamp DESC")
    fun confirmedBetween(from: Long, to: Long): Flow<List<Txn>>

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND status = 'CONFIRMED' AND timestamp >= :from AND timestamp < :to")
    suspend fun confirmedBetweenOnce(from: Long, to: Long): List<Txn>

    @Query("SELECT * FROM transactions WHERE deleted = 0 ORDER BY timestamp DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<Txn>>

    @Query("SELECT * FROM transactions WHERE deleted = 0 ORDER BY timestamp DESC")
    fun all(): Flow<List<Txn>>

    @Query("SELECT * FROM transactions WHERE deleted = 0 ORDER BY timestamp DESC")
    suspend fun allOnce(): List<Txn>

    @Query("SELECT COUNT(*) FROM transactions WHERE deleted = 0")
    fun count(): Flow<Int>

    /**
     * The transactions list with its filters and search done in the database, newest first, at most [limit] rows.
     * [like] is the search wrapped in % with % and _ escaped by a backslash, or empty for no search.
     * The amount is matched as typed, like 250.50, so a search for 250 finds 250.00 and 1250.00.
     */
    @Query("""SELECT * FROM transactions WHERE deleted = 0
        AND (:type = 'ALL' OR type = :type)
        AND (:account IS NULL OR account = :account OR toAccount = :account)
        AND (:cat < 0 OR categoryId = :cat)
        AND (:like = '' OR merchant LIKE :like ESCAPE '\' OR note LIKE :like ESCAPE '\'
            OR categoryId IN (SELECT id FROM categories WHERE name LIKE :like ESCAPE '\')
            OR printf('%d.%02d', ABS(amount) / 100, ABS(amount) % 100) LIKE :like ESCAPE '\')
        ORDER BY timestamp DESC, id DESC LIMIT :limit""")
    fun search(type: String, account: String?, cat: Long, like: String, limit: Int): Flow<List<Txn>>

    @Query("""SELECT * FROM transactions WHERE deleted = 0
        AND (:type = 'ALL' OR type = :type)
        AND (:account IS NULL OR account = :account OR toAccount = :account)
        AND (:cat < 0 OR categoryId = :cat)
        AND (:like = '' OR merchant LIKE :like ESCAPE '\' OR note LIKE :like ESCAPE '\'
            OR categoryId IN (SELECT id FROM categories WHERE name LIKE :like ESCAPE '\')
            OR printf('%d.%02d', ABS(amount) / 100, ABS(amount) % 100) LIKE :like ESCAPE '\')
        ORDER BY timestamp DESC, id DESC""")
    suspend fun searchAll(type: String, account: String?, cat: Long, like: String): List<Txn>

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND status = 'PENDING' ORDER BY timestamp DESC")
    fun pending(): Flow<List<Txn>>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun get(id: String): Txn?

    @Query("SELECT * FROM transactions WHERE dirty = 1")
    suspend fun dirty(): List<Txn>

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND amount = :amount AND timestamp BETWEEN :from AND :to LIMIT 1")
    suspend fun findSimilar(amount: Long, from: Long, to: Long): Txn?

    /** Every kept payment of this amount in the window, so the duplicate check can look at all of them. */
    @Query("SELECT * FROM transactions WHERE deleted = 0 AND amount = :amount AND timestamp BETWEEN :from AND :to")
    suspend fun findSimilarAll(amount: Long, from: Long, to: Long): List<Txn>

    /** Counts a recurring bill already added for this due time, deleted ones too, so it's never added twice. */
    /** The category of the most recent payment with this name (any case, spaces trimmed) and type. */
    @Query("""SELECT categoryId FROM transactions WHERE deleted = 0 AND status = 'CONFIRMED' AND type = :type
        AND categoryId IS NOT NULL AND LOWER(TRIM(merchant)) = :key ORDER BY timestamp DESC, updatedAt DESC LIMIT 1""")
    suspend fun latestCategoryFor(key: String, type: String): Long?

    @Query("SELECT COUNT(*) FROM transactions WHERE source = 'RECURRING' AND merchant = :name AND timestamp = :at")
    suspend fun recurringAddedAt(name: String, at: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(t: Txn): Long

    @Upsert
    suspend fun upsert(t: Txn)

    @Query("UPDATE transactions SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markClean(id: String, updatedAt: Long)

    /** Removes binned payments older than [before], once the Sheet has heard they were deleted. */
    @Query("DELETE FROM transactions WHERE deleted = 1 AND dirty = 0 AND IFNULL(deletedAt, 0) < :before")
    suspend fun purgeDeleted(before: Long)

    @Query("SELECT * FROM transactions WHERE deleted = 1 AND deletedAt > 0 ORDER BY deletedAt DESC")
    fun binned(): Flow<List<Txn>>

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun hardDelete(id: String)

    /** The latest payments in or out of one account. */
    @Query("""SELECT * FROM transactions WHERE deleted = 0 AND (account = :account OR toAccount = :account)
        ORDER BY timestamp DESC LIMIT 15""")
    fun recentFor(account: String): Flow<List<Txn>>

    /** Money in minus money out per account, counting transfers out. Transfers in are in [transfersIn]. */
    @Query("""SELECT account AS name, SUM(CASE WHEN type = 'INCOME' THEN amount ELSE -amount END) AS total
        FROM transactions WHERE deleted = 0 AND status = 'CONFIRMED' GROUP BY account""")
    fun netByAccount(): Flow<List<NameTotal>>

    @Query("""SELECT toAccount AS name, SUM(amount) AS total FROM transactions
        WHERE deleted = 0 AND status = 'CONFIRMED' AND type = 'TRANSFER' AND toAccount != '' GROUP BY toAccount""")
    fun transfersIn(): Flow<List<NameTotal>>

    @Query("""SELECT account AS name, SUM(CASE WHEN type = 'INCOME' THEN amount ELSE -amount END) AS total
        FROM transactions WHERE deleted = 0 AND status = 'CONFIRMED' GROUP BY account""")
    suspend fun netByAccountOnce(): List<NameTotal>

    @Query("""SELECT toAccount AS name, SUM(amount) AS total FROM transactions
        WHERE deleted = 0 AND status = 'CONFIRMED' AND type = 'TRANSFER' AND toAccount != '' GROUP BY toAccount""")
    suspend fun transfersInOnce(): List<NameTotal>

    /** Payees you've paid at least twice, most used first, with the amount you paid last time. */
    @Query("""SELECT merchant, categoryId, account, type, amount, COUNT(*) AS n, MAX(timestamp) AS last
        FROM transactions WHERE deleted = 0 AND status = 'CONFIRMED' AND merchant != '' AND type != 'TRANSFER'
        GROUP BY lower(merchant), type HAVING COUNT(*) >= 2 ORDER BY n DESC, last DESC LIMIT 8""")
    fun templates(): Flow<List<Template>>
}

@Dao
interface MerchantRuleDao {
    @Query("SELECT * FROM merchant_rules WHERE merchant = :merchant")
    suspend fun get(merchant: String): MerchantRule?

    @Upsert
    suspend fun upsert(r: MerchantRule)

    @Query("DELETE FROM merchant_rules WHERE categoryId = :categoryId")
    suspend fun deleteForCategory(categoryId: Long)
}

@Dao
interface CategoryGroupDao {
    @Query("SELECT * FROM category_groups ORDER BY sortOrder, name")
    fun all(): Flow<List<CategoryGroup>>

    @Query("SELECT * FROM category_groups ORDER BY sortOrder, name")
    suspend fun allOnce(): List<CategoryGroup>

    @Upsert
    suspend fun upsert(g: CategoryGroup): Long

    @Delete
    suspend fun delete(g: CategoryGroup)

    @Query("UPDATE categories SET groupId = NULL WHERE groupId = :id")
    suspend fun unlink(id: Long)
}

@Dao
interface GoalDao {
    @Query("SELECT * FROM goals ORDER BY done, createdAt")
    fun all(): Flow<List<Goal>>

    @Upsert
    suspend fun upsert(g: Goal): Long

    @Delete
    suspend fun delete(g: Goal)
}

@Dao
interface DebtDao {
    @Query("SELECT * FROM debts ORDER BY settled, CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt, createdAt DESC")
    fun all(): Flow<List<Debt>>

    @Upsert
    suspend fun upsert(d: Debt): Long

    @Delete
    suspend fun delete(d: Debt)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY isIncome, sortOrder, name")
    fun all(): Flow<List<Category>>

    @Query("SELECT * FROM categories ORDER BY isIncome, sortOrder, name")
    suspend fun allOnce(): List<Category>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Upsert
    suspend fun upsert(c: Category): Long

    @Insert
    suspend fun insertAll(list: List<Category>)

    @Delete
    suspend fun delete(c: Category)

    @Query("UPDATE transactions SET categoryId = NULL, dirty = 1, updatedAt = :now WHERE categoryId = :id")
    suspend fun clearFromTxns(id: Long, now: Long)
}

@Dao
interface RecurringDao {
    @Query("SELECT * FROM recurring ORDER BY dayOfMonth")
    fun all(): Flow<List<Recurring>>

    @Query("SELECT * FROM recurring WHERE active = 1")
    suspend fun activeOnce(): List<Recurring>

    /** Unlinks bills from a category that is being deleted, so they don't point at nothing. */
    @Query("UPDATE recurring SET categoryId = NULL WHERE categoryId = :categoryId")
    suspend fun unlinkCategory(categoryId: Long)

    @Upsert
    suspend fun upsert(r: Recurring): Long

    @Delete
    suspend fun delete(r: Recurring)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL ORDER BY done, CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt, priority DESC, createdAt DESC")
    fun all(): Flow<List<TaskItem>>

    @Query("SELECT * FROM tasks WHERE deletedAt IS NULL AND done = 0 AND remind = 1 AND dueAt IS NOT NULL")
    suspend fun withReminders(): List<TaskItem>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: Long): TaskItem?

    @Insert
    suspend fun insert(t: TaskItem): Long

    @Update
    suspend fun update(t: TaskItem)

    @Delete
    suspend fun delete(t: TaskItem)

    /** "Clear done" moves finished tasks to the Recycle bin. */
    @Query("UPDATE tasks SET deletedAt = :at WHERE done = 1 AND deletedAt IS NULL")
    suspend fun clearDone(at: Long)

    @Query("SELECT * FROM tasks WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun binned(): Flow<List<TaskItem>>

    @Query("DELETE FROM tasks WHERE deletedAt IS NOT NULL AND deletedAt < :before")
    suspend fun purge(before: Long)
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders WHERE deletedAt IS NULL ORDER BY enabled DESC, at")
    fun all(): Flow<List<Reminder>>

    @Query("SELECT * FROM reminders WHERE deletedAt IS NULL AND enabled = 1")
    suspend fun enabledOnce(): List<Reminder>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun get(id: Long): Reminder?

    @Insert
    suspend fun insert(r: Reminder): Long

    @Update
    suspend fun update(r: Reminder)

    @Delete
    suspend fun delete(r: Reminder)

    @Query("SELECT * FROM reminders WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun binned(): Flow<List<Reminder>>

    @Query("DELETE FROM reminders WHERE deletedAt IS NOT NULL AND deletedAt < :before")
    suspend fun purge(before: Long)
}

data class TxnText(val txnId: String, val text: String)

@Dao
interface DetectionDao {
    /** The alert a payment was read from, if any. */
    @Query("SELECT * FROM detection_log WHERE txnId = :txnId ORDER BY at DESC LIMIT 1")
    suspend fun byTxn(txnId: String): DetectionEntry?

    @Query("SELECT * FROM detection_log WHERE hidden = 0 ORDER BY at DESC LIMIT 200")
    fun recent(): Flow<List<DetectionEntry>>

    /** Takes one entry off the list. Its record stays, so the same message isn't read again. */
    @Query("UPDATE detection_log SET hidden = 1 WHERE id = :id")
    suspend fun hide(id: Long)

    @Query("UPDATE detection_log SET hidden = 0 WHERE id = :id")
    suspend fun unhide(id: Long)

    /** Empties the list. The records stay, so nothing already read comes back as a new payment. */
    @Query("UPDATE detection_log SET hidden = 1 WHERE hidden = 0")
    suspend fun hideAll(): Int

    @Query("UPDATE detection_log SET hidden = 0 WHERE hidden = 1 AND id IN (:ids)")
    suspend fun unhideAll(ids: List<Long>)

    /** The alert text behind each of these payments, for transaction numbers and transfer pairing. */
    @Query("SELECT txnId, text FROM detection_log WHERE txnId IN (:ids)")
    suspend fun textsFor(ids: List<String>): List<TxnText>

    @Query("SELECT id FROM detection_log WHERE hidden = 0")
    suspend fun visibleIds(): List<Long>

    @Query("UPDATE detection_log SET txnId = :txnId, parsedAmount = :amount, parsedType = :type WHERE id = :id")
    suspend fun linkTxn(id: Long, txnId: String, amount: Long, type: String)

    @Query("SELECT COUNT(*) FROM detection_log WHERE hash = :hash AND at > :since")
    suspend fun seen(hash: String, since: Long): Int

    @Insert
    suspend fun insert(e: DetectionEntry): Long

    @Query("DELETE FROM detection_log WHERE at < :before")
    suspend fun trim(before: Long)

    @Query("DELETE FROM detection_log")
    suspend fun clear()
}

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY sortOrder, id")
    suspend fun allOnce(): List<Account>

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(list: List<Account>)

    @Query("DELETE FROM accounts")
    suspend fun clear()

    @Query("UPDATE transactions SET account = :newName, dirty = 1, updatedAt = :now WHERE account = :old")
    suspend fun renameInTxns(old: String, newName: String, now: Long)

    @Query("UPDATE transactions SET toAccount = :newName, dirty = 1, updatedAt = :now WHERE toAccount = :old")
    suspend fun renameInTransfers(old: String, newName: String, now: Long)

    @Query("UPDATE recurring SET account = :newName WHERE account = :old")
    suspend fun renameInRecurring(old: String, newName: String)
}

/** Everything a full backup holds, read and written in one go. */
@Dao
interface BackupDao {
    @Query("SELECT * FROM transactions WHERE NOT (deleted = 1 AND IFNULL(deletedAt, 0) = 0)") suspend fun txns(): List<Txn>
    @Query("SELECT * FROM categories") suspend fun categories(): List<Category>
    @Query("SELECT * FROM category_groups") suspend fun groups(): List<CategoryGroup>
    @Query("SELECT * FROM recurring") suspend fun recurring(): List<Recurring>
    @Query("SELECT * FROM tasks") suspend fun tasks(): List<TaskItem>
    @Query("SELECT * FROM reminders") suspend fun reminders(): List<Reminder>
    @Query("SELECT * FROM goals") suspend fun goals(): List<Goal>
    @Query("SELECT * FROM debts") suspend fun debts(): List<Debt>
    @Query("SELECT * FROM merchant_rules") suspend fun rules(): List<MerchantRule>

    @Query("DELETE FROM transactions") suspend fun clearTxns()
    @Query("DELETE FROM categories") suspend fun clearCategories()
    @Query("DELETE FROM category_groups") suspend fun clearGroups()
    @Query("DELETE FROM recurring") suspend fun clearRecurring()
    @Query("DELETE FROM tasks") suspend fun clearTasks()
    @Query("DELETE FROM reminders") suspend fun clearReminders()
    @Query("DELETE FROM goals") suspend fun clearGoals()
    @Query("DELETE FROM debts") suspend fun clearDebts()
    @Query("DELETE FROM merchant_rules") suspend fun clearRules()

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putTxns(l: List<Txn>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putCategories(l: List<Category>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putGroups(l: List<CategoryGroup>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putRecurring(l: List<Recurring>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putTasks(l: List<TaskItem>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putReminders(l: List<Reminder>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putGoals(l: List<Goal>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putDebts(l: List<Debt>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putRules(l: List<MerchantRule>)
}
