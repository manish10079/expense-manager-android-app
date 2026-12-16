package com.mknlabs.expensetracker.notifications

import android.content.Context
import com.mknlabs.expensetracker.data.local.room.ExpenseTrackerDatabase
import com.mknlabs.expensetracker.data.local.room.dao.NotificationHistoryDao
import com.mknlabs.expensetracker.data.local.room.entities.NotificationHistoryEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Persists posted notifications into the local `notification_history` Room table
 * asynchronously so callers like [NotificationHelper] stay non-blocking.
 */
object NotificationHistoryRecorder {

    const val MAX_STORED_NOTIFICATIONS = 100

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun record(
        context: Context,
        type: String,
        title: String,
        message: String,
        timestamp: Long = System.currentTimeMillis()
    ) {
        val appContext = runCatching { context.applicationContext }.getOrNull() ?: return
        scope.launch {
            runCatching {
                val dao = ExpenseTrackerDatabase.getInstance(appContext).notificationHistoryDao()
                recordToDao(dao, type, title, message, timestamp)
            }
        }
    }

    internal suspend fun recordToDao(
        dao: NotificationHistoryDao,
        type: String,
        title: String,
        message: String,
        timestamp: Long = System.currentTimeMillis(),
        maxStored: Int = MAX_STORED_NOTIFICATIONS
    ) {
        if (title.isBlank() && message.isBlank()) return
        dao.insert(
            NotificationHistoryEntity(
                type = type,
                title = title,
                message = message,
                timestamp = timestamp,
                isRead = false
            )
        )
        val overflow = dao.getCountOnce() - maxStored
        if (overflow > 0) {
            val readToDelete = dao.getOldestReadIds(overflow)
            if (readToDelete.isNotEmpty()) {
                dao.deleteByIds(readToDelete)
            }
            val remainingOverflow = dao.getCountOnce() - maxStored
            if (remainingOverflow > 0) {
                val oldestToDelete = dao.getOldestIds(remainingOverflow)
                if (oldestToDelete.isNotEmpty()) {
                    dao.deleteByIds(oldestToDelete)
                }
            }
        }
    }
}
