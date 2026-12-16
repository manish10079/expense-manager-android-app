package com.mknlabs.expensetracker.data.local.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mknlabs.expensetracker.data.local.room.entities.NotificationHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationHistoryDao {

    /** Insert a notification history entry (does not overwrite existing) */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(notification: NotificationHistoryEntity)

    /** Insert multiple notifications (does not overwrite existing) */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(vararg notifications: NotificationHistoryEntity)

    /** Get all notifications, ordered by timestamp descending */
    @Query("SELECT * FROM notification_history ORDER BY timestamp DESC")
    fun getAll(): Flow<List<NotificationHistoryEntity>>

    /** Get notifications filtered by type */
    @Query("SELECT * FROM notification_history WHERE type = :type ORDER BY timestamp DESC")
    fun getByType(type: String): Flow<List<NotificationHistoryEntity>>

    /** Get unread notifications */
    @Query("SELECT * FROM notification_history WHERE is_read = 0 ORDER BY timestamp DESC")
    fun getUnread(): Flow<List<NotificationHistoryEntity>>

    /** Mark a notification as read */
    @Query("UPDATE notification_history SET is_read = 1 WHERE id = :id")
    suspend fun markAsRead(id: Long)

    /** Mark all notifications as read */
    @Query("UPDATE notification_history SET is_read = 1 WHERE is_read = 0")
    suspend fun markAllAsRead()

    /** Delete a specific notification */
    @Query("DELETE FROM notification_history WHERE id = :id")
    suspend fun delete(id: Long)

    /** Delete all read notifications */
    @Query("DELETE FROM notification_history WHERE is_read = 1")
    suspend fun deleteAllRead()

    /** Delete all read notifications older than a given timestamp */
    @Query("DELETE FROM notification_history WHERE is_read = 1 AND timestamp < :timestamp")
    suspend fun deleteReadOlderThan(timestamp: Long)

    /** Get oldest read notification IDs for rotating out excess history */
    @Query("SELECT id FROM notification_history WHERE is_read = 1 ORDER BY timestamp ASC LIMIT :limit")
    suspend fun getOldestReadIds(limit: Int): List<Long>

    /** Get oldest notification IDs regardless of read state */
    @Query("SELECT id FROM notification_history ORDER BY timestamp ASC LIMIT :limit")
    suspend fun getOldestIds(limit: Int): List<Long>

    /** Delete notifications by ID list */
    @Query("DELETE FROM notification_history WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    /** Get current total notification count */
    @Query("SELECT COUNT(*) FROM notification_history")
    suspend fun getCountOnce(): Int

    /** Get count of total notifications */
    @Query("SELECT COUNT(*) FROM notification_history")
    fun getCount(): Flow<Int>

    /** Get count of unread notifications */
    @Query("SELECT COUNT(*) FROM notification_history WHERE is_read = 0")
    fun getUnreadCount(): Flow<Int>
}
