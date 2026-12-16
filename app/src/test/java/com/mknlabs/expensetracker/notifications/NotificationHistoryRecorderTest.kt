package com.mknlabs.expensetracker.notifications

import com.mknlabs.expensetracker.data.local.room.dao.NotificationHistoryDao
import com.mknlabs.expensetracker.data.local.room.entities.NotificationHistoryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationHistoryRecorderTest {

    @Test
    fun `recordToDao inserts unread notification and rotates oldest read entries first`() = runTest {
        val dao = InMemoryNotificationHistoryDao()
        dao.insert(
            NotificationHistoryEntity(id = 1L, type = "generic", title = "Unread Old", message = "M1", timestamp = 10L, isRead = false),
            NotificationHistoryEntity(id = 2L, type = "generic", title = "Read Old", message = "M2", timestamp = 20L, isRead = true),
            NotificationHistoryEntity(id = 3L, type = "budget_alert", title = "Unread New", message = "M3", timestamp = 30L, isRead = false)
        )

        NotificationHistoryRecorder.recordToDao(
            dao = dao,
            type = "large_transaction",
            title = "Large Spend",
            message = "Spent 500",
            timestamp = 40L,
            maxStored = 3
        )

        val current = dao.snapshot()
        assertEquals(3, current.size)
        assertFalse(current.any { it.id == 2L })
        assertTrue(current.any { it.title == "Large Spend" && !it.isRead })
    }

    @Test
    fun `recordToDao skips blank title and message`() = runTest {
        val dao = InMemoryNotificationHistoryDao()

        NotificationHistoryRecorder.recordToDao(
            dao = dao,
            type = "generic",
            title = "   ",
            message = "",
            timestamp = 100L
        )

        assertEquals(0, dao.snapshot().size)
    }

    private class InMemoryNotificationHistoryDao : NotificationHistoryDao {
        private val items = MutableStateFlow<List<NotificationHistoryEntity>>(emptyList())
        private var nextId = 100L

        fun snapshot(): List<NotificationHistoryEntity> = items.value

        suspend fun insert(vararg notifications: NotificationHistoryEntity) = insertAll(*notifications)

        override suspend fun insert(notification: NotificationHistoryEntity) {
            val entity = if (notification.id == 0L) notification.copy(id = nextId++) else notification
            items.value = (items.value + entity).sortedByDescending { it.timestamp }
        }

        override suspend fun insertAll(vararg notifications: NotificationHistoryEntity) {
            notifications.forEach { insert(it) }
        }

        override fun getAll(): Flow<List<NotificationHistoryEntity>> = items
        override fun getByType(type: String): Flow<List<NotificationHistoryEntity>> =
            items.map { list -> list.filter { it.type == type } }
        override fun getUnread(): Flow<List<NotificationHistoryEntity>> =
            items.map { list -> list.filter { !it.isRead } }
        override suspend fun markAsRead(id: Long) {
            items.value = items.value.map { if (it.id == id) it.copy(isRead = true) else it }
        }
        override suspend fun markAllAsRead() {
            items.value = items.value.map { it.copy(isRead = true) }
        }
        override suspend fun delete(id: Long) {
            items.value = items.value.filterNot { it.id == id }
        }
        override suspend fun deleteAllRead() {
            items.value = items.value.filterNot { it.isRead }
        }
        override suspend fun deleteReadOlderThan(timestamp: Long) {
            items.value = items.value.filterNot { it.isRead && it.timestamp < timestamp }
        }
        override suspend fun getOldestReadIds(limit: Int): List<Long> =
            items.value.filter { it.isRead }.sortedBy { it.timestamp }.take(limit).map { it.id }
        override suspend fun getOldestIds(limit: Int): List<Long> =
            items.value.sortedBy { it.timestamp }.take(limit).map { it.id }
        override suspend fun deleteByIds(ids: List<Long>) {
            val idSet = ids.toSet()
            items.value = items.value.filterNot { it.id in idSet }
        }
        override suspend fun getCountOnce(): Int = items.value.size
        override fun getCount(): Flow<Int> = items.map { it.size }
        override fun getUnreadCount(): Flow<Int> = items.map { list -> list.count { !it.isRead } }
    }
}
