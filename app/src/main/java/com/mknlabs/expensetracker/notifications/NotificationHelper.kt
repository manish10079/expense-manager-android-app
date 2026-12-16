package com.mknlabs.expensetracker.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.mknlabs.expensetracker.BuildConfig
import com.mknlabs.expensetracker.MainActivity
import com.mknlabs.expensetracker.R
import com.mknlabs.expensetracker.utils.AppLocaleHelper

object NotificationHelper {

    const val CHANNEL_DAILY_REMINDERS = "daily_reminders"
    const val CHANNEL_BUDGET_ALERTS = "budget_alerts"
    const val CHANNEL_BUDGET_EXCEEDED = "budget_exceeded"
    const val CHANNEL_RECURRING = "recurring_transactions"
    const val CHANNEL_SMS_IMPORT = "sms_import"
    const val CHANNEL_GOAL_REMINDERS = "goal_reminders"
    const val CHANNEL_WEEKLY_REPORTS = "weekly_reports"
    const val CHANNEL_CLOUD_SECURITY = "cloud_security"
    const val CHANNEL_FINANCIAL_INSIGHTS = "financial_insights"
    const val CHANNEL_SYNC_STATUS = "sync_status"
    
    const val EXTRA_NAV_DESTINATION = "nav_destination"
    const val DESTINATION_ADD_TRANSACTION = "add_transaction"
    const val DESTINATION_SMS_CHANGE = "sms_change"

    /**
     * The detected-SMS inbox, focused on one detection (carried alongside this
     * destination in [com.mknlabs.expensetracker.sms.SmsNotificationManager.EXTRA_DETECTION_ID]).
     */
    const val DESTINATION_SMS_INBOX = "sms_inbox"
    const val DESTINATION_GOALS = "goals"
    const val DESTINATION_BUDGET = "budget"
    const val DESTINATION_ANALYTICS = "analytics"

    /** Notification IDs 1-4 are in use; Smart SMS Import takes 5 (plan §8); goals take 6; recurring take 7; budget group summary takes 8. */
    const val NOTIFICATION_ID_SMS_IMPORT = 5
    const val NOTIFICATION_ID_GOAL_REMINDER = 6
    const val NOTIFICATION_ID_RECURRING_UPDATED = 7
    const val NOTIFICATION_ID_BUDGET_SUMMARY = 8
    const val NOTIFICATION_ID_LARGE_TRANSACTION = 9
    const val NOTIFICATION_ID_WEEKLY_SUMMARY = 10
    const val NOTIFICATION_ID_CLOUD_SECURITY = 11
    const val NOTIFICATION_ID_FINANCIAL_INSIGHT = 12
    const val NOTIFICATION_ID_FCM_GENERIC = 13
    const val NOTIFICATION_ID_AUTO_BACKUP_FAILED = 14
    const val NOTIFICATION_ID_SYNC_IN_PROGRESS = 15
    const val NOTIFICATION_ID_SYNC_FAILED = 16
    const val NOTIFICATION_ID_SYNC_PENDING = 17
    const val NOTIFICATION_ID_GOAL_MILESTONE_SUMMARY = 18
    const val NOTIFICATION_ID_RECURRING_BILL_SUMMARY = 19

    /** Offset above every fixed ID for per-goal milestone alerts (goal id hash + base). */
    private const val GOAL_MILESTONE_ID_BASE = 2000

    /** Offset above every fixed ID for per-rule upcoming-bill alerts (rule id hash + window offset). */
    private const val RECURRING_BILL_NOTIFICATION_ID_BASE = 3000

    /**
     * Every budget alert groups under one collapsible shade entry. Children get
     * a per-category ID (base + categoryId + tier offset) so multiple categories
     * never overwrite each other; a single summary notification at
     * [NOTIFICATION_ID_BUDGET_SUMMARY] carries the group.
     */
    const val GROUP_KEY_BUDGET_ALERTS = "budget_alerts_group"

    /** Marker extra riding on every budget-alert child (not the summary). */
    const val EXTRA_BUDGET_CATEGORY_ID = "budget.category_id"

    /**
     * Every goal-milestone alert groups under one collapsible shade entry.
     * Children get a per-goal ID (base + goal id hash) so different goals
     * never overwrite each other; a single summary notification at
     * [NOTIFICATION_ID_GOAL_MILESTONE_SUMMARY] carries the group.
     */
    const val GROUP_KEY_GOAL_MILESTONES = "goal_milestones_group"

    /** Marker extra riding on every goal-milestone child (not the summary). */
    const val EXTRA_GOAL_MILESTONE_GOAL_ID = "goal_milestone.goal_id"

    /**
     * Every upcoming-bill alert groups under one collapsible shade entry.
     * Children get a per-rule ID (base + rule id hash + window offset) so
     * different bills never overwrite each other; a single summary
     * notification at [NOTIFICATION_ID_RECURRING_BILL_SUMMARY] carries the group.
     */
    const val GROUP_KEY_RECURRING_BILLS = "recurring_bills_group"

    /** Marker extra riding on every upcoming-bill child (not the summary). */
    const val EXTRA_RECURRING_BILL_RULE_ID = "recurring_bill.rule_id"

    /**
     * Threshold tiers for budget alerts (notification spec §2): warn at 75%,
     * warn again at 90%, then reached at 100% and exceeded over the limit.
     * Each tier posts to its own ID so crossing a threshold heads-ups the user
     * instead of silently updating the previous warning; [idOffset] spaces the
     * IDs apart per tier (REACHED and EXCEEDED share the top slot — the user is
     * already aware once they hit 100%, so going over only refreshes the alert).
     */
    enum class BudgetAlertTier(val idOffset: Int) {
        WARNING_75(0),
        WARNING_90(100),
        REACHED(200),
        EXCEEDED(200)
    }

    /** Offset above every fixed ID (1-8) for per-category budget alert IDs. */
    private const val BUDGET_NOTIFICATION_ID_BASE = 100

    fun createNotificationChannels(context: Context) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val reminderChannel = NotificationChannel(
                CHANNEL_DAILY_REMINDERS,
                context.getString(R.string.notification_channel_reminders),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notification_channel_reminders_desc)
            }

            // DEFAULT: 75%/90%/100% warnings are informative, not urgent.
            // The spec reserves HIGH importance for Budget Exceeded alone, which
            // posts to its own channel (CHANNEL_BUDGET_EXCEEDED) so only it
            // heads-ups the user.
            val budgetChannel = NotificationChannel(
                CHANNEL_BUDGET_ALERTS,
                context.getString(R.string.notification_channel_budget),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notification_channel_budget_desc)
            }

            // HIGH: the spec marks only Budget Exceeded as urgent (heads-up +
            // sound), so it gets its own channel separate from the warnings.
            val budgetExceededChannel = NotificationChannel(
                CHANNEL_BUDGET_EXCEEDED,
                context.getString(R.string.notification_channel_budget_exceeded),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_budget_exceeded_desc)
            }

            // DEFAULT (not LOW) so auto-added recurring transactions are actually
            // noticed by the user. Note: importance is user-settable on existing
            // installs; this only affects channels created from now on.
            val recurringChannel = NotificationChannel(
                CHANNEL_RECURRING,
                context.getString(R.string.notification_channel_recurring),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notification_channel_recurring_desc)
            }

            // High importance so the Smart SMS Import notification heads-up.
            val smsImportChannel = NotificationChannel(
                CHANNEL_SMS_IMPORT,
                context.getString(R.string.notification_channel_sms_import),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_sms_import_desc)
            }

            // Dedicated channel so Savings Goal nudges are independent from the
            // daily-reminder channel — muting one never mutes the other.
            val goalChannel = NotificationChannel(
                CHANNEL_GOAL_REMINDERS,
                context.getString(R.string.notification_channel_goal_reminders),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notification_channel_goal_reminders_desc)
            }

            // Default importance: weekly reports are informative, not urgent
            // (notification spec: Default for Weekly Reports).
            val weeklyChannel = NotificationChannel(
                CHANNEL_WEEKLY_REPORTS,
                context.getString(R.string.notification_channel_weekly_reports),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notification_channel_weekly_reports_desc)
            }

            // High importance: security events (new-device login, password/
            // email change, recovery attempt) must grab attention (spec: High).
            val cloudSecurityChannel = NotificationChannel(
                CHANNEL_CLOUD_SECURITY,
                context.getString(R.string.notification_channel_cloud_security),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_cloud_security_desc)
            }

            // Low importance: Financial Insights are advisory, not urgent
            // (spec: Insights = Low).
            val financialInsightsChannel = NotificationChannel(
                CHANNEL_FINANCIAL_INSIGHTS,
                context.getString(R.string.notification_channel_financial_insights),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_financial_insights_desc)
            }

            // Low importance: sync status (in progress / pending / failed) is
            // informational — it must never buzz or heads-up on every app open.
            val syncStatusChannel = NotificationChannel(
                CHANNEL_SYNC_STATUS,
                context.getString(R.string.notification_channel_sync_status),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_sync_status_desc)
            }

            notificationManager.createNotificationChannel(reminderChannel)
            notificationManager.createNotificationChannel(budgetChannel)
            notificationManager.createNotificationChannel(budgetExceededChannel)
            notificationManager.createNotificationChannel(recurringChannel)
            notificationManager.createNotificationChannel(smsImportChannel)
            notificationManager.createNotificationChannel(goalChannel)
            notificationManager.createNotificationChannel(weeklyChannel)
            notificationManager.createNotificationChannel(cloudSecurityChannel)
            notificationManager.createNotificationChannel(financialInsightsChannel)
            notificationManager.createNotificationChannel(syncStatusChannel)
        }
    }

    /** Whether the app can currently post notifications (API 33+: the POST_NOTIFICATIONS permission). */
    fun areNotificationsEnabled(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    /** Opens the system settings page for this app's notifications. */
    fun openAppNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        context.startActivity(intent)
    }

    /**
     * Android only applies channel importance when the channel is first created,
     * so settings changes never reach users who installed the app earlier. On
     * every versionCode change this deletes and re-creates the channels so the
     * current settings apply to everyone (one-time per update).
     */
    fun resetChannelsIfVersionChanged(context: Context) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val prefs = context.getSharedPreferences(CHANNEL_PREFS_NAME, Context.MODE_PRIVATE)
        val lastVersion = prefs.getInt(KEY_LAST_CHANNEL_RESET_VERSION, -1)
        val currentVersion = BuildConfig.VERSION_CODE
        if (lastVersion == currentVersion) return

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        listOf(
            CHANNEL_DAILY_REMINDERS,
            CHANNEL_BUDGET_ALERTS,
            CHANNEL_BUDGET_EXCEEDED,
            CHANNEL_RECURRING,
            CHANNEL_SMS_IMPORT,
            CHANNEL_GOAL_REMINDERS,
            CHANNEL_WEEKLY_REPORTS,
            CHANNEL_CLOUD_SECURITY,
            CHANNEL_FINANCIAL_INSIGHTS,
            CHANNEL_SYNC_STATUS
        ).forEach { notificationManager.deleteNotificationChannel(it) }
        createNotificationChannels(context)

        prefs.edit().putInt(KEY_LAST_CHANNEL_RESET_VERSION, currentVersion).apply()
    }

    fun showReminderNotification(context: Context, message: String, userName: String? = null) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            // singleTop + SINGLE_TOP: reuse the existing MainActivity via onNewIntent
            // when the app is alive in the background, instead of CLEAR_TASK which
            // force-restarts the activity and replays the splash screen.
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, DESTINATION_ADD_TRANSACTION)
            putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, NotificationAnalytics.TYPE_DAILY_REMINDER)
        }
        
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (userName.isNullOrBlank()) {
            context.getString(R.string.notification_title_daily_reminder)
        } else {
            context.getString(R.string.notification_title_daily_reminder_personalized, userName.trim())
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_DAILY_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDeleteIntent(dismissPendingIntent(context, 1, NotificationAnalytics.TYPE_DAILY_REMINDER))

        NotificationHistoryRecorder.record(
            context = context,
            type = "generic",
            title = title,
            message = message
        )
        postNotification(context, 1, builder, NotificationAnalytics.TYPE_DAILY_REMINDER)
    }

    /**
     * Shows a budget alert for one category. Each category posts to its own
     * stable ID ([BUDGET_NOTIFICATION_ID_BASE] + categoryId + tier offset), so
     * alerts for different categories STACK instead of overwriting each other
     * — and they all join [GROUP_KEY_BUDGET_ALERTS] under one collapsible
     * summary. Posting a higher [tier] cancels the lower-tier alert for the
     * same category (one budget notification per category in the shade), so
     * each threshold crossing (75% → 90% → 100%/exceeded) heads-up is fresh
     * while repeated saves within a tier stay silent. Tapping opens the
     * Budget screen.
     */
    fun showBudgetAlert(context: Context, message: String, categoryId: Int, tier: BudgetAlertTier) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        val notificationId = budgetAlertIdFor(categoryId, tier)

        // Spec importance tiers: only Budget Exceeded is High (heads-up on its
        // own channel); 75%/90%/100% warnings post to the DEFAULT budget channel.
        val isExceeded = tier == BudgetAlertTier.EXCEEDED
        val channelId = if (isExceeded) CHANNEL_BUDGET_EXCEEDED else CHANNEL_BUDGET_ALERTS
        val priority = if (isExceeded) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT

        val intent = Intent(context, MainActivity::class.java).apply {
            // singleTop + SINGLE_TOP: reuse the existing MainActivity via onNewIntent
            // when the app is alive in the background, instead of CLEAR_TASK which
            // force-restarts the activity and replays the splash screen.            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, DESTINATION_BUDGET)
            putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, NotificationAnalytics.TYPE_BUDGET_ALERT)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, notificationId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Marker extra distinguishing children from the group summary (which
        // carries neither the category id nor a content line).
        val markerExtras = Bundle().apply {
            putInt(EXTRA_BUDGET_CATEGORY_ID, categoryId)
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(context.getString(R.string.notification_title_budget_alert))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(priority)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .addExtras(markerExtras)
            .setOnlyAlertOnce(true)
            .setGroup(GROUP_KEY_BUDGET_ALERTS)
            .setGroupSummary(false)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_ALL)
            .setDeleteIntent(dismissPendingIntent(context, notificationId, NotificationAnalytics.TYPE_BUDGET_ALERT))

        NotificationHistoryRecorder.record(
            context = context,
            type = "budget_alert",
            title = context.getString(R.string.notification_title_budget_alert),
            message = message
        )

        if (InAppNotificationBus.isAppInForeground()) {
            InAppNotificationBus.emit(
                InAppNotificationBus.Event(
                    title = context.getString(R.string.notification_title_budget_alert),
                    message = message,
                    type = NotificationAnalytics.TYPE_BUDGET_ALERT
                )
            )
        } else {
            with(NotificationManagerCompat.from(context)) {
                try {
                    // Replacing a lower tier (e.g. the 75% warning when 90% is
                    // crossed) removes the stale one so the shade never holds two
                    // budget alerts for the same category.

                    cancelLowerBudgetTiers(this, categoryId, tier)
                    notify(notificationId, builder.build())
                    NotificationAnalytics.logShown(context, NotificationAnalytics.TYPE_BUDGET_ALERT, notificationId)
                    // Keep the group summary's category list in sync with the newly
                    // posted/updated child.
                    refreshBudgetGroupSummary(context)
                } catch (e: SecurityException) { }
            }
        }
    }

    /** Removes any lower-tier alert still posted for the same category. */
    private fun cancelLowerBudgetTiers(nm: NotificationManagerCompat, categoryId: Int, tier: BudgetAlertTier) {
        for (lowerTier in BudgetAlertTier.entries) {
            if (lowerTier.idOffset < tier.idOffset) {
                nm.cancel(budgetAlertIdFor(categoryId, lowerTier))
            }
        }
    }

    /**
     * Rebuilds the collapsible summary for pending budget alerts. The summary
     * lives at the fixed [NOTIFICATION_ID_BUDGET_SUMMARY] ID while each child
     * keeps its per-category ID; the shade shows ONE entry per group of alerts
     * that expands to the per-category lines. Cancels itself when the last
     * child is gone.
     */
    private fun refreshBudgetGroupSummary(context: Context) {
        val nm = NotificationManagerCompat.from(context)
        val children = runCatching {
            nm.activeNotifications.filter { child ->
                // Children carry the group key AND the category-id marker; the
                // summary notification has neither.
                child.notification.group == GROUP_KEY_BUDGET_ALERTS &&
                    child.notification.extras?.containsKey(EXTRA_BUDGET_CATEGORY_ID) == true
            }
            // One alert per category: if a stale lower-tier child is still
            // visible while its replacement posts, keep only the highest tier
            // (larger notification id = higher tier offset).
            .groupBy { child -> child.notification.extras?.getInt(EXTRA_BUDGET_CATEGORY_ID, -1) ?: -1 }
            .values
            .mapNotNull { group -> group.maxByOrNull { it.id } }
        }.getOrDefault(emptyList())

        if (children.isEmpty()) {
            nm.cancel(NOTIFICATION_ID_BUDGET_SUMMARY)
            return
        }

        val summaryText = context.resources.getQuantityString(
            R.plurals.notification_format_budget_summary,
            children.size,
            children.size
        )

        // Tapping the summary opens the Budget screen.
        val contentIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_BUDGET_SUMMARY,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_NAV_DESTINATION, DESTINATION_BUDGET)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // The summary expands to a per-category list (InboxStyle) mirroring the
        // content lines of each child notification.
        val inboxStyle = NotificationCompat.InboxStyle()
        for (child in children) {
            val line = child.notification.extras
                ?.getString(Notification.EXTRA_TEXT)
                ?.takeIf { it.isNotBlank() }
            if (line != null) inboxStyle.addLine(line)
        }

        val summary = NotificationCompat.Builder(context, CHANNEL_BUDGET_ALERTS)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(context.getString(R.string.notification_title_budget_alert))
            .setContentText(summaryText)
            .setStyle(inboxStyle)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setGroup(GROUP_KEY_BUDGET_ALERTS)
            .setGroupSummary(true)
            .setOnlyAlertOnce(true)
            .build()

        runCatching {
            nm.notify(NOTIFICATION_ID_BUDGET_SUMMARY, summary)
            NotificationAnalytics.logShown(context, NotificationAnalytics.TYPE_BUDGET_SUMMARY, NOTIFICATION_ID_BUDGET_SUMMARY)
        }
    }

    /**
     * Stable, unique notification ID per budget category + tier (never collides
     * with the fixed IDs 1-8). The tier offset makes each threshold crossing a
     * distinct alert while keeping all tiers of one category close together.
     */
    private fun budgetAlertIdFor(categoryId: Int, tier: BudgetAlertTier): Int =
        BUDGET_NOTIFICATION_ID_BASE + (categoryId and 0x00FFFFFF) + tier.idOffset

    /**
     * PendingIntent request code for the budget group summary's Open intent.
     * Equals the summary's notification ID (8); previously 9, which collided
     * with the large-transaction notification's request code — two "equal"
     * MainActivity intents (extras are ignored for PendingIntent equality)
     * sharing a code made one PendingIntent overwrite the other's extras
     * under FLAG_UPDATE_CURRENT.
     */
    private const val REQUEST_CODE_BUDGET_SUMMARY = 8

    /** PendingIntent request codes for the goal-milestone / recurring-bill summaries. */
    private const val REQUEST_CODE_GOAL_MILESTONE_SUMMARY = 18
    private const val REQUEST_CODE_RECURRING_BILL_SUMMARY = 19

    fun showMissedEntryNotification(context: Context, message: String) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            // singleTop + SINGLE_TOP: reuse the existing MainActivity via onNewIntent
            // when the app is alive in the background, instead of CLEAR_TASK which
            // force-restarts the activity and replays the splash screen.
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, DESTINATION_ADD_TRANSACTION)
            putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, NotificationAnalytics.TYPE_MISSED_ENTRY)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, 3, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_DAILY_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(context.getString(R.string.notification_title_missed_today))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDeleteIntent(dismissPendingIntent(context, 3, NotificationAnalytics.TYPE_MISSED_ENTRY))

        NotificationHistoryRecorder.record(
            context = context,
            type = "generic",
            title = context.getString(R.string.notification_title_missed_today),
            message = message
        )
        postNotification(context, 3, builder, NotificationAnalytics.TYPE_MISSED_ENTRY)
    }

    fun showGoalReminderNotification(context: Context, message: String) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            // singleTop + SINGLE_TOP: reuse the existing MainActivity via onNewIntent
            // when the app is alive in the background, instead of CLEAR_TASK which
            // force-restarts the activity and replays the splash screen.
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, DESTINATION_GOALS)
            putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, NotificationAnalytics.TYPE_GOAL_REMINDER)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, 6, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_GOAL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(context.getString(R.string.title_goal_reminder))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDeleteIntent(dismissPendingIntent(context, NOTIFICATION_ID_GOAL_REMINDER, NotificationAnalytics.TYPE_GOAL_REMINDER))

        NotificationHistoryRecorder.record(
            context = context,
            type = "goal_milestone",
            title = context.getString(R.string.title_goal_reminder),
            message = message
        )
        postNotification(context, NOTIFICATION_ID_GOAL_REMINDER, builder, NotificationAnalytics.TYPE_GOAL_REMINDER)
    }

    fun showGenericNotification(context: Context, title: String, message: String, notificationId: Int = 4) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            // singleTop + SINGLE_TOP: reuse the existing MainActivity via onNewIntent
            // when the app is alive in the background, instead of CLEAR_TASK which
            // force-restarts the activity and replays the splash screen.
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, DESTINATION_HOME)
            putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, NotificationAnalytics.TYPE_GENERIC)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, notificationId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_RECURRING)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDeleteIntent(dismissPendingIntent(context, notificationId, NotificationAnalytics.TYPE_GENERIC))

        NotificationHistoryRecorder.record(
            context = context,
            type = "generic",
            title = title,
            message = message
        )

        if (InAppNotificationBus.isAppInForeground()) {
            InAppNotificationBus.emit(
                InAppNotificationBus.Event(
                    title = title,
                    message = message,
                    type = NotificationAnalytics.TYPE_GENERIC
                )
            )
        } else {
            postNotification(context, notificationId, builder, NotificationAnalytics.TYPE_GENERIC)
        }
    }

    /**
     * Large-expense heads-up (notification spec category 3). Fires at save-time
     * when a single expense crosses the user's configured threshold. Posts to
     * the budget channel (financial alert); a fixed ID means consecutive large
     * transactions replace each other rather than stacking.
     */
    fun showLargeTransactionNotification(context: Context, categoryName: String, amountText: String, thresholdText: String) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, DESTINATION_HOME)
            putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, NotificationAnalytics.TYPE_LARGE_TRANSACTION)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, NOTIFICATION_ID_LARGE_TRANSACTION, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val message = context.getString(
            R.string.notification_format_large_transaction,
            amountText,
            categoryName,
            thresholdText
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_BUDGET_ALERTS)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(context.getString(R.string.notification_title_large_transaction))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDeleteIntent(dismissPendingIntent(context, NOTIFICATION_ID_LARGE_TRANSACTION, NotificationAnalytics.TYPE_LARGE_TRANSACTION))

        NotificationHistoryRecorder.record(
            context = context,
            type = "large_transaction",
            title = context.getString(R.string.notification_title_large_transaction),
            message = message
        )

        if (InAppNotificationBus.isAppInForeground()) {
            InAppNotificationBus.emit(
                InAppNotificationBus.Event(
                    title = context.getString(R.string.notification_title_large_transaction),
                    message = message,
                    type = NotificationAnalytics.TYPE_LARGE_TRANSACTION
                )
            )
        } else {
            postNotification(context, NOTIFICATION_ID_LARGE_TRANSACTION, builder, NotificationAnalytics.TYPE_LARGE_TRANSACTION)
        }
    }

    /**
     * Weekly spending summary (notification spec category 4). Posts to the
     * dedicated Weekly Reports channel; tapping opens the Analytics screen.
     */
    fun showWeeklySummaryNotification(context: Context, message: String) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, DESTINATION_ANALYTICS)
            putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, NotificationAnalytics.TYPE_WEEKLY_SUMMARY)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, NOTIFICATION_ID_WEEKLY_SUMMARY, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_WEEKLY_REPORTS)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(context.getString(R.string.notification_title_weekly_summary))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDeleteIntent(dismissPendingIntent(context, NOTIFICATION_ID_WEEKLY_SUMMARY, NotificationAnalytics.TYPE_WEEKLY_SUMMARY))

        NotificationHistoryRecorder.record(
            context = context,
            type = "weekly_summary",
            title = context.getString(R.string.notification_title_weekly_summary),
            message = message
        )

        if (InAppNotificationBus.isAppInForeground()) {
            InAppNotificationBus.emit(
                InAppNotificationBus.Event(
                    title = context.getString(R.string.notification_title_weekly_summary),
                    message = message,
                    type = NotificationAnalytics.TYPE_WEEKLY_SUMMARY
                )
            )
        } else {
            postNotification(context, NOTIFICATION_ID_WEEKLY_SUMMARY, builder, NotificationAnalytics.TYPE_WEEKLY_SUMMARY)
        }
    }

    /**
     * Savings-goal milestone / achieved / behind-schedule alert (notification
     * spec category 6). Each goal posts to its own stable ID so alerts from
     * different goals stack; tapping opens the Goals screen.
     */
    fun showGoalMilestoneNotification(context: Context, title: String, message: String, goalId: String) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        val notificationId = GOAL_MILESTONE_ID_BASE + (goalId.hashCode() and 0x00FFFFFF)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, DESTINATION_GOALS)
            putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, NotificationAnalytics.TYPE_GOAL_MILESTONE)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, notificationId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Marker extra distinguishing children from the group summary (which
        // carries neither the goal id nor a content line).
        val markerExtras = Bundle().apply {
            putString(EXTRA_GOAL_MILESTONE_GOAL_ID, goalId)
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_GOAL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .addExtras(markerExtras)
            // Grouping: all pending goal alerts collapse under one summary entry
            // (children alert normally so every new milestone still heads-up).
            .setGroup(GROUP_KEY_GOAL_MILESTONES)
            .setGroupSummary(false)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_ALL)
            .setDeleteIntent(dismissPendingIntent(context, notificationId, NotificationAnalytics.TYPE_GOAL_MILESTONE))

        NotificationHistoryRecorder.record(
            context = context,
            type = "goal_milestone",
            title = title,
            message = message
        )

        if (InAppNotificationBus.isAppInForeground()) {
            InAppNotificationBus.emit(
                InAppNotificationBus.Event(
                    title = title,
                    message = message,
                    type = NotificationAnalytics.TYPE_GOAL_MILESTONE
                )
            )
        } else {
            with(NotificationManagerCompat.from(context)) {
                try {
                    notify(notificationId, builder.build())
                    NotificationAnalytics.logShown(context, NotificationAnalytics.TYPE_GOAL_MILESTONE, notificationId)
                    // Keep the group summary's goal list in sync with the newly
                    // posted/updated child.
                    refreshGoalMilestoneGroupSummary(context)
                } catch (e: SecurityException) { }
            }
        }
    }

    /**
     * Rebuilds the collapsible summary for pending goal-milestone alerts. The
     * summary lives at the fixed [NOTIFICATION_ID_GOAL_MILESTONE_SUMMARY] ID
     * while each child keeps its per-goal ID; the shade shows ONE entry per
     * group that expands to the per-goal lines. Cancels itself when the last
     * child is gone.
     */
    private fun refreshGoalMilestoneGroupSummary(context: Context) {
        val nm = NotificationManagerCompat.from(context)
        val children = runCatching {
            nm.activeNotifications.filter { child ->
                // Children carry the group key AND the goal-id marker; the
                // summary notification has neither.
                child.notification.group == GROUP_KEY_GOAL_MILESTONES &&
                    child.notification.extras?.containsKey(EXTRA_GOAL_MILESTONE_GOAL_ID) == true
            }
            // One alert per goal: if a stale child is still visible while its
            // replacement posts, keep only the newest (largest notification id).
            .groupBy { child -> child.notification.extras?.getString(EXTRA_GOAL_MILESTONE_GOAL_ID) ?: "" }
            .values
            .mapNotNull { group -> group.maxByOrNull { it.id } }
        }.getOrDefault(emptyList())

        if (children.isEmpty()) {
            nm.cancel(NOTIFICATION_ID_GOAL_MILESTONE_SUMMARY)
            return
        }

        val summaryText = context.resources.getQuantityString(
            R.plurals.notification_format_goal_milestone_summary,
            children.size,
            children.size
        )

        // Tapping the summary opens the Goals screen.
        val contentIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_GOAL_MILESTONE_SUMMARY,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_NAV_DESTINATION, DESTINATION_GOALS)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // The summary expands to a per-goal list (InboxStyle) mirroring the
        // content lines of each child notification.
        val inboxStyle = NotificationCompat.InboxStyle()
        for (child in children) {
            val line = child.notification.extras
                ?.getString(Notification.EXTRA_TEXT)
                ?.takeIf { it.isNotBlank() }
            if (line != null) inboxStyle.addLine(line)
        }

        val summary = NotificationCompat.Builder(context, CHANNEL_GOAL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(context.getString(R.string.notification_title_goal_milestone_summary))
            .setContentText(summaryText)
            .setStyle(inboxStyle)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setGroup(GROUP_KEY_GOAL_MILESTONES)
            .setGroupSummary(true)
            .setOnlyAlertOnce(true)
            .build()

        runCatching {
            nm.notify(NOTIFICATION_ID_GOAL_MILESTONE_SUMMARY, summary)
            NotificationAnalytics.logShown(
                context,
                NotificationAnalytics.TYPE_GOAL_MILESTONE_SUMMARY,
                NOTIFICATION_ID_GOAL_MILESTONE_SUMMARY
            )
        }
    }

    /**
     * Upcoming-bill advance alert (notification spec category 7). Each rule
     * posts to its own stable ID so different bills stack; the per-window
     * offset means the 7→3→1→due transitions each heads-up fresh, and posting a
     * closer window cancels the earlier one for that bill (one alert per bill
     * in the shade, mirroring the budget-tier pattern).
     */
    fun showUpcomingBillNotification(context: Context, message: String, ruleId: String, windowDays: Int) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        val windowOffset = when (windowDays) {
            7 -> 0
            3 -> 1
            1 -> 2
            else -> 3 // due date
        }
        val notificationId = recurringBillIdFor(ruleId, windowOffset)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, DESTINATION_HOME)
            putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, NotificationAnalytics.TYPE_RECURRING_BILL)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, notificationId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Marker extra distinguishing children from the group summary (which
        // carries neither the rule id nor a content line).
        val markerExtras = Bundle().apply {
            putString(EXTRA_RECURRING_BILL_RULE_ID, ruleId)
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_RECURRING)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(context.getString(R.string.notification_title_upcoming_bill))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .addExtras(markerExtras)
            // Grouping: all pending bill alerts collapse under one summary entry
            // (children alert normally so every new bill still heads-up).
            .setGroup(GROUP_KEY_RECURRING_BILLS)
            .setGroupSummary(false)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_ALL)
            .setDeleteIntent(dismissPendingIntent(context, notificationId, NotificationAnalytics.TYPE_RECURRING_BILL))

        NotificationHistoryRecorder.record(
            context = context,
            type = "recurring_bill",
            title = context.getString(R.string.notification_title_upcoming_bill),
            message = message
        )

        if (InAppNotificationBus.isAppInForeground()) {
            InAppNotificationBus.emit(
                InAppNotificationBus.Event(
                    title = context.getString(R.string.notification_title_upcoming_bill),
                    message = message,
                    type = NotificationAnalytics.TYPE_RECURRING_BILL
                )
            )
        } else {
            with(NotificationManagerCompat.from(context)) {
                try {
                    // A closer window replaces the earlier one for the same bill.
                    for (offset in 0 until windowOffset) {
                        cancel(recurringBillIdFor(ruleId, offset))
                    }
                    notify(notificationId, builder.build())
                    NotificationAnalytics.logShown(context, NotificationAnalytics.TYPE_RECURRING_BILL, notificationId)
                    // Keep the group summary's bill list in sync with the newly
                    // posted/updated child.
                    refreshRecurringBillGroupSummary(context)
                } catch (e: SecurityException) { }
            }
        }
    }

    /**
     * Rebuilds the collapsible summary for pending upcoming-bill alerts. The
     * summary lives at the fixed [NOTIFICATION_ID_RECURRING_BILL_SUMMARY] ID
     * while each child keeps its per-rule ID; the shade shows ONE entry per
     * group that expands to the per-bill lines. Cancels itself when the last
     * child is gone.
     */
    private fun refreshRecurringBillGroupSummary(context: Context) {
        val nm = NotificationManagerCompat.from(context)
        val children = runCatching {
            nm.activeNotifications.filter { child ->
                // Children carry the group key AND the rule-id marker; the
                // summary notification has neither.
                child.notification.group == GROUP_KEY_RECURRING_BILLS &&
                    child.notification.extras?.containsKey(EXTRA_RECURRING_BILL_RULE_ID) == true
            }
            // One alert per rule: if a stale child is still visible while its
            // replacement posts, keep only the newest (largest notification id).
            .groupBy { child -> child.notification.extras?.getString(EXTRA_RECURRING_BILL_RULE_ID) ?: "" }
            .values
            .mapNotNull { group -> group.maxByOrNull { it.id } }
        }.getOrDefault(emptyList())

        if (children.isEmpty()) {
            nm.cancel(NOTIFICATION_ID_RECURRING_BILL_SUMMARY)
            return
        }

        val summaryText = context.resources.getQuantityString(
            R.plurals.notification_format_upcoming_bill_summary,
            children.size,
            children.size
        )

        // Tapping the summary opens Home.
        val contentIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_RECURRING_BILL_SUMMARY,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_NAV_DESTINATION, DESTINATION_HOME)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // The summary expands to a per-bill list (InboxStyle) mirroring the
        // content lines of each child notification.
        val inboxStyle = NotificationCompat.InboxStyle()
        for (child in children) {
            val line = child.notification.extras
                ?.getString(Notification.EXTRA_TEXT)
                ?.takeIf { it.isNotBlank() }
            if (line != null) inboxStyle.addLine(line)
        }

        val summary = NotificationCompat.Builder(context, CHANNEL_RECURRING)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(context.getString(R.string.notification_title_upcoming_bill_summary))
            .setContentText(summaryText)
            .setStyle(inboxStyle)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setGroup(GROUP_KEY_RECURRING_BILLS)
            .setGroupSummary(true)
            .setOnlyAlertOnce(true)
            .build()

        runCatching {
            nm.notify(NOTIFICATION_ID_RECURRING_BILL_SUMMARY, summary)
            NotificationAnalytics.logShown(
                context,
                NotificationAnalytics.TYPE_RECURRING_BILL_SUMMARY,
                NOTIFICATION_ID_RECURRING_BILL_SUMMARY
            )
        }
    }

    private fun recurringBillIdFor(ruleId: String, windowOffset: Int): Int =
        RECURRING_BILL_NOTIFICATION_ID_BASE + (ruleId.hashCode() and 0x00FFFFFF) + windowOffset

    /**
     * Posts [builder] and logs an analytics "shown" event, keeping the
     * permission-safe pattern used by every show* method in one place.
     */
    private fun postNotification(
        context: Context,
        notificationId: Int,
        builder: NotificationCompat.Builder,
        analyticsType: String
    ) {
        with(NotificationManagerCompat.from(context)) {
            try {
                notify(notificationId, builder.build())
                NotificationAnalytics.logShown(context, analyticsType, notificationId)
            } catch (e: SecurityException) {
                // Handle missing permission
            }
        }
    }

    /**
     * Delete intent for the dismiss receiver — lets analytics know when the
     * user swiped the alert away. Only fires on genuine user dismissal.
     */
    private fun dismissPendingIntent(context: Context, notificationId: Int, analyticsType: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            notificationId,
            Intent(context, NotificationDismissReceiver::class.java).apply {
                action = NotificationDismissReceiver.ACTION_NOTIFICATION_DISMISSED
                putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, analyticsType)
                putExtra(NotificationAnalytics.PARAM_ID, notificationId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun showAutoBackupFailedNotification(context: Context) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, DESTINATION_HOME)
            putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, NotificationAnalytics.TYPE_CLOUD_SECURITY)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, NOTIFICATION_ID_AUTO_BACKUP_FAILED, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_CLOUD_SECURITY)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(context.getString(R.string.notification_title_auto_backup_failed))
            .setContentText(context.getString(R.string.notification_desc_auto_backup_failed))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.notification_desc_auto_backup_failed)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDeleteIntent(dismissPendingIntent(context, NOTIFICATION_ID_AUTO_BACKUP_FAILED, NotificationAnalytics.TYPE_CLOUD_SECURITY))

        NotificationHistoryRecorder.record(
            context = context,
            type = "auto_backup_failed",
            title = context.getString(R.string.notification_title_auto_backup_failed),
            message = context.getString(R.string.notification_desc_auto_backup_failed)
        )

        if (InAppNotificationBus.isAppInForeground()) {
            InAppNotificationBus.emit(
                InAppNotificationBus.Event(
                    title = context.getString(R.string.notification_title_auto_backup_failed),
                    message = context.getString(R.string.notification_desc_auto_backup_failed),
                    type = NotificationAnalytics.TYPE_CLOUD_SECURITY
                )
            )
        } else {
            postNotification(context, NOTIFICATION_ID_AUTO_BACKUP_FAILED, builder, NotificationAnalytics.TYPE_CLOUD_SECURITY)
        }
    }

    fun showSyncInProgressNotification(context: Context) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, DESTINATION_HOME)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, NOTIFICATION_ID_SYNC_IN_PROGRESS, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_SYNC_STATUS)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(context.getString(R.string.notification_title_syncing_in_progress))
            .setContentText(context.getString(R.string.notification_desc_syncing_in_progress))
            .setProgress(0, 0, true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            // Auto-cancel after 2 minutes as a safety net — if the sync
            // worker fails to clean up the notification (crash, timeout,
            // etc.), it disappears automatically instead of lingering.
            .setTimeoutAfter(120_000L)

        with(NotificationManagerCompat.from(context)) {
            try {
                notify(NOTIFICATION_ID_SYNC_IN_PROGRESS, builder.build())
            } catch (e: SecurityException) { }
        }
    }

    fun cancelSyncInProgressNotification(context: Context) {
        with(NotificationManagerCompat.from(context)) {
            try {
                cancel(NOTIFICATION_ID_SYNC_IN_PROGRESS)
            } catch (e: SecurityException) { }
        }
    }

    fun showSyncFailedNotification(context: Context) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        cancelSyncInProgressNotification(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, DESTINATION_HOME)
            putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, NotificationAnalytics.TYPE_CLOUD_SECURITY)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, NOTIFICATION_ID_SYNC_FAILED, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_SYNC_STATUS)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(context.getString(R.string.notification_title_sync_failed))
            .setContentText(context.getString(R.string.notification_desc_sync_failed))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.notification_desc_sync_failed)))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDeleteIntent(dismissPendingIntent(context, NOTIFICATION_ID_SYNC_FAILED, NotificationAnalytics.TYPE_CLOUD_SECURITY))

        NotificationHistoryRecorder.record(
            context = context,
            type = "sync_failed",
            title = context.getString(R.string.notification_title_sync_failed),
            message = context.getString(R.string.notification_desc_sync_failed)
        )

        if (InAppNotificationBus.isAppInForeground()) {
            InAppNotificationBus.emit(
                InAppNotificationBus.Event(
                    title = context.getString(R.string.notification_title_sync_failed),
                    message = context.getString(R.string.notification_desc_sync_failed),
                    type = NotificationAnalytics.TYPE_CLOUD_SECURITY
                )
            )
        } else {
            postNotification(context, NOTIFICATION_ID_SYNC_FAILED, builder, NotificationAnalytics.TYPE_CLOUD_SECURITY)
        }
    }

    fun showSyncPendingNotification(context: Context) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        cancelSyncInProgressNotification(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, DESTINATION_HOME)
            putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, NotificationAnalytics.TYPE_CLOUD_SECURITY)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, NOTIFICATION_ID_SYNC_PENDING, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_SYNC_STATUS)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(context.getString(R.string.notification_title_sync_pending))
            .setContentText(context.getString(R.string.notification_desc_sync_pending))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.notification_desc_sync_pending)))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDeleteIntent(dismissPendingIntent(context, NOTIFICATION_ID_SYNC_PENDING, NotificationAnalytics.TYPE_CLOUD_SECURITY))

        postNotification(context, NOTIFICATION_ID_SYNC_PENDING, builder, NotificationAnalytics.TYPE_CLOUD_SECURITY)
    }

    /**
     * FCM push handler (Phase A, notification plan §5.4). Server payloads are
     * data-only; `type` selects the channel/importance, title+body are
     * pre-formatted by the Cloud Function (local formatting stays in the
     * Worker-driven show* methods). Unknown types fall back to the generic
     * FCM channel so a misconfigured payload still surfaces.
     */
    fun showFcmNotification(context: Context, type: String?, title: String?, body: String?) {
        val context = AppLocaleHelper.wrapForAppLanguage(context)
        if (title.isNullOrBlank() && body.isNullOrBlank()) return

        val fcmType = when (type) {
            "cloud_security" -> FcmType.CloudSecurity
            "financial_insight" -> FcmType.FinancialInsight
            else -> FcmType.Generic
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_DESTINATION, fcmType.destination)
            putExtra(NotificationAnalytics.EXTRA_NOTIFICATION_TYPE, fcmType.analyticsType)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, fcmType.notificationId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, fcmType.channelId)
            .setSmallIcon(R.drawable.ic_notification_wallet)
            .setContentTitle(title ?: context.getString(R.string.app_name))
            .setContentText(body ?: "")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body ?: ""))
            .setPriority(fcmType.priority)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDeleteIntent(dismissPendingIntent(context, fcmType.notificationId, fcmType.analyticsType))

        val historyTitle = title ?: context.getString(R.string.app_name)
        val historyBody = body ?: ""
        NotificationHistoryRecorder.record(
            context = context,
            type = fcmType.analyticsType,
            title = historyTitle,
            message = historyBody
        )

        if (fcmType == FcmType.FinancialInsight && InAppNotificationBus.isAppInForeground()) {
            InAppNotificationBus.emit(
                InAppNotificationBus.Event(
                    title = title ?: context.getString(R.string.app_name),
                    message = body ?: "",
                    type = NotificationAnalytics.TYPE_FINANCIAL_INSIGHT
                )
            )
        } else {
            postNotification(context, fcmType.notificationId, builder, fcmType.analyticsType)
        }
    }

    /** Per-type routing for FCM pushes (channel, fixed ID, deep-link, analytics label, priority). */
    private enum class FcmType(
        val channelId: String,
        val notificationId: Int,
        val destination: String,
        val analyticsType: String,
        val priority: Int
    ) {
        CloudSecurity(
            CHANNEL_CLOUD_SECURITY,
            NOTIFICATION_ID_CLOUD_SECURITY,
            DESTINATION_HOME,
            NotificationAnalytics.TYPE_CLOUD_SECURITY,
            NotificationCompat.PRIORITY_HIGH
        ),
        FinancialInsight(
            CHANNEL_FINANCIAL_INSIGHTS,
            NOTIFICATION_ID_FINANCIAL_INSIGHT,
            DESTINATION_ANALYTICS,
            NotificationAnalytics.TYPE_FINANCIAL_INSIGHT,
            NotificationCompat.PRIORITY_LOW
        ),
        Generic(
            CHANNEL_DAILY_REMINDERS,
            NOTIFICATION_ID_FCM_GENERIC,
            DESTINATION_HOME,
            NotificationAnalytics.TYPE_GENERIC,
            NotificationCompat.PRIORITY_DEFAULT
        )
    }

    private const val DESTINATION_HOME = "home"

    private const val CHANNEL_PREFS_NAME = "notification_channel_settings"
    private const val KEY_LAST_CHANNEL_RESET_VERSION = "last_channel_reset_version_code"
}
