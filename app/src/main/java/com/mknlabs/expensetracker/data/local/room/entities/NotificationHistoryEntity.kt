package com.mknlabs.expensetracker.data.local.room.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "notification_history",
    indices = [
        Index(value = ["timestamp"], orders = [Index.Order.DESC]),
        Index(value = ["type"])
    ]
)
data class NotificationHistoryEntity(

    /** Unique identifier for this notification history entry */
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /** Notification type: budget_alert, goal_milestone, large_transaction, weekly_summary,
     *  sync_failed, auto_backup_failed, financial_insight, generic */
    val type: String,

    /** Notification title */
    val title: String,

    /** Notification message/text */
    val message: String,

    /** Timestamp when the notification was created (unix epoch milliseconds) */
    val timestamp: Long,

    /** Whether the user has viewed/cleared this notification */
    @ColumnInfo(name = "is_read", defaultValue = "0")
    val isRead: Boolean = false
)