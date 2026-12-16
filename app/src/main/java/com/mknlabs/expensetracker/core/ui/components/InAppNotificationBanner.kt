package com.mknlabs.expensetracker.core.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mknlabs.expensetracker.core.ui.theme.accentInk
import com.mknlabs.expensetracker.core.ui.theme.accentSoft
import com.mknlabs.expensetracker.core.ui.theme.sheet
import com.mknlabs.expensetracker.notifications.InAppNotificationBus
import com.mknlabs.expensetracker.notifications.NotificationAnalytics

/**
 * The in-app alert card shown while the app is in the foreground.
 *
 * It drops in from the top edge, holds while [event] is set, then slides back up when
 * the caller clears the event. The card reads the theme's sheet surface and outline,
 * so it blends with both the light and the dark palette.
 */
@Composable
fun InAppNotificationBanner(
    event: InAppNotificationBus.Event?,
    modifier: Modifier = Modifier,
) {
    // Keep the last event painted while the exit animation runs, so the card slides
    // away with its own text instead of collapsing to an empty surface.
    var shownEvent by remember { mutableStateOf<InAppNotificationBus.Event?>(null) }
    LaunchedEffect(event) {
        if (event != null) shownEvent = event
    }

    AnimatedVisibility(
        visible = event != null,
        modifier = modifier,
        enter = slideInVertically(
            initialOffsetY = { -it },
            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 200)),
        exit = slideOutVertically(
            targetOffsetY = { -it },
            animationSpec = tween(durationMillis = 260, easing = FastOutLinearInEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 200)),
    ) {
        shownEvent?.let { InAppNotificationCard(it) }
    }
}

@Composable
private fun InAppNotificationCard(event: InAppNotificationBus.Event) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(22.dp),
        color = scheme.sheet,
        contentColor = scheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(scheme.accentSoft, RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = event.icon(),
                    contentDescription = null,
                    tint = scheme.accentInk,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = event.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The glyph that names the alert kind at a glance. */
private fun InAppNotificationBus.Event.icon(): ImageVector = when (type) {
    NotificationAnalytics.TYPE_BUDGET_ALERT -> Icons.Rounded.AccountBalanceWallet
    NotificationAnalytics.TYPE_GOAL_MILESTONE -> Icons.Rounded.EmojiEvents
    NotificationAnalytics.TYPE_LARGE_TRANSACTION -> Icons.Rounded.Payments
    NotificationAnalytics.TYPE_WEEKLY_SUMMARY -> Icons.Rounded.CalendarMonth
    NotificationAnalytics.TYPE_FINANCIAL_INSIGHT -> Icons.Rounded.Insights
    "sync_failed" -> Icons.Rounded.SyncProblem
    "auto_backup_failed" -> Icons.Rounded.Backup
    else -> Icons.Rounded.Notifications
}
