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

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND status = 'PENDING' ORDER BY timestamp DESC")
    fun pending(): Flow<List<Txn>>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun get(id: String): Txn?

    @Query("SELECT * FROM transactions WHERE dirty = 1")
    suspend fun dirty(): List<Txn>

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND amount = :amount AND timestamp BETWEEN :from AND :to LIMIT 1")
    suspend fun findSimilar(amount: Double, from: Long, to: Long): Txn?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(t: Txn): Long

    @Upsert
    suspend fun upsert(t: Txn)

    @Query("UPDATE transactions SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markClean(id: String, updatedAt: Long)

    @Query("DELETE FROM transactions WHERE deleted = 1 AND dirty = 0")
    suspend fun purgeDeleted()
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

    @Upsert
    suspend fun upsert(r: Recurring): Long

    @Delete
    suspend fun delete(r: Recurring)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY done, CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt, priority DESC, createdAt DESC")
    fun all(): Flow<List<TaskItem>>

    @Query("SELECT * FROM tasks WHERE done = 0 AND remind = 1 AND dueAt IS NOT NULL")
    suspend fun withReminders(): List<TaskItem>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: Long): TaskItem?

    @Insert
    suspend fun insert(t: TaskItem): Long

    @Update
    suspend fun update(t: TaskItem)

    @Delete
    suspend fun delete(t: TaskItem)

    @Query("DELETE FROM tasks WHERE done = 1")
    suspend fun clearDone()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY enabled DESC, at")
    fun all(): Flow<List<Reminder>>

    @Query("SELECT * FROM reminders WHERE enabled = 1")
    suspend fun enabledOnce(): List<Reminder>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun get(id: Long): Reminder?

    @Insert
    suspend fun insert(r: Reminder): Long

    @Update
    suspend fun update(r: Reminder)

    @Delete
    suspend fun delete(r: Reminder)
}

@Dao
interface DetectionDao {
    @Query("SELECT * FROM detection_log ORDER BY at DESC LIMIT 200")
    fun recent(): Flow<List<DetectionEntry>>

    @Query("SELECT COUNT(*) FROM detection_log WHERE hash = :hash AND at > :since")
    suspend fun seen(hash: String, since: Long): Int

    @Insert
    suspend fun insert(e: DetectionEntry): Long

    @Query("DELETE FROM detection_log WHERE at < :before")
    suspend fun trim(before: Long)

    @Query("DELETE FROM detection_log")
    suspend fun clear()
}
