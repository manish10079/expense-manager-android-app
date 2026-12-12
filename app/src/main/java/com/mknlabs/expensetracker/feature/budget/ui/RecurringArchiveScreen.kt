package com.mknlabs.expensetracker.feature.budget.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mknlabs.expensetracker.R
import com.mknlabs.expensetracker.core.ui.components.AppHeader
import com.mknlabs.expensetracker.core.ui.components.AppIconBox
import com.mknlabs.expensetracker.core.ui.theme.Dimens
import com.mknlabs.expensetracker.core.ui.theme.accentInk
import com.mknlabs.expensetracker.core.ui.theme.appScreenBackground
import com.mknlabs.expensetracker.core.ui.theme.categoryTint
import com.mknlabs.expensetracker.core.ui.theme.isDark
import kotlinx.coroutines.delay

/**
 * Archived-recurring dedicated screen Route: owns the ViewModel and state
 * collection, and hands plain data plus callbacks to [RecurringArchiveContent],
 * which stays pure. Live data arrives through the shared
 * [BudgetAndRecurringViewModel] inputs, so the Archive list always matches the
 * active Recurring tab.
 */
@Composable
fun RecurringArchiveScreen(
    onBackClick: () -> Unit,
    onUnarchive: (String) -> Unit,
    currencyId: Int,
    transactions: List<com.mknlabs.expensetracker.models.Transaction>,
    categories: List<com.mknlabs.expensetracker.models.CategoryType>,
    amountFormatPreferences: com.mknlabs.expensetracker.models.AmountFormatPreferences,
    recurringRules: List<com.mknlabs.expensetracker.models.RecurringTransactionRule>,
    monthStartDay: Int
) {
    val viewModel: BudgetAndRecurringViewModel = hiltViewModel()

    LaunchedEffect(transactions, categories, currencyId, amountFormatPreferences, recurringRules, monthStartDay) {
        viewModel.updateInputs(
            transactions = transactions,
            categories = categories,
            currencyId = currencyId,
            amountFormatPreferences = amountFormatPreferences,
            recurringRules = recurringRules,
            monthStartDay = monthStartDay
        )
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showCompletedDialog by rememberSaveable { mutableStateOf(false) }

    RecurringArchiveContent(
        archivedExpenses = uiState.archivedRecurringExpenses,
        onBackClick = onBackClick,
        onUnarchiveClick = { expense ->
            if (expense.isCompleted) {
                showCompletedDialog = true
            } else {
                onUnarchive(expense.id)
            }
        }
    )

    if (showCompletedDialog) {
        CompletedRecurringUnarchiveDialog(onDismiss = { showCompletedDialog = false })
    }
}

@Composable
internal fun RecurringArchiveContent(
    archivedExpenses: List<BudgetRecurringExpenseUi>,
    onBackClick: () -> Unit,
    onUnarchiveClick: (BudgetRecurringExpenseUi) -> Unit
) {
    // IDs currently playing their exit animation before the real unarchive fires.
    // Mirrors the Recurring tab delete staging in BudgetAndRecurringContent.
    val unarchivingIds = remember { mutableStateSetOf<String>() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .appScreenBackground()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Dimens.ScreenPadding, top = Dimens.HeaderSpacing, end = Dimens.ScreenPadding)
            ) {
                AppHeader(
                    title = stringResource(id = R.string.title_recurring_archive),
                    onBackClick = onBackClick
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(
                    start = Dimens.ScreenPadding,
                    top = 10.dp,
                    end = Dimens.ScreenPadding,
                    bottom = 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                if (archivedExpenses.isEmpty()) {
                    item {
                        EmptySectionCard(message = stringResource(id = R.string.msg_no_archived_recurring))
                    }
                } else {
                    // forEach + item(key) instead of items() so each card can stage
                    // its exit animation exactly like the Recurring tab does.
                    archivedExpenses.forEach { expense ->
                        item(key = expense.id) {
                            val isBeingUnarchived = expense.id in unarchivingIds
                            AnimatedVisibility(
                                visible = !isBeingUnarchived,
                                modifier = Modifier.animateItem(
                                    fadeInSpec = null,
                                    fadeOutSpec = tween(durationMillis = 300),
                                    placementSpec = spring(
                                        dampingRatio = Spring.DampingRatioLowBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ),
                                enter = expandVertically(
                                    animationSpec = tween(durationMillis = 260)
                                ) + fadeIn(animationSpec = tween(durationMillis = 260)),
                                exit = shrinkVertically(
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    )
                                ) + fadeOut(animationSpec = tween(durationMillis = 220))
                            ) {
                                ArchivedRecurringCard(
                                    expense = expense,
                                    onUnarchiveClick = {
                                        // Completed rules show the popup in the Route and
                                        // must never start the exit animation. For others,
                                        // only stage the exit here; the real unarchive fires
                                        // in the LaunchedEffect below once the card has
                                        // collapsed, exactly like the Recurring tab delete.
                                        if (expense.isCompleted) {
                                            onUnarchiveClick(expense)
                                        } else if (expense.id !in unarchivingIds) {
                                            unarchivingIds.add(expense.id)
                                        }
                                    }
                                )
                            }
                            // Fire the real unarchive once the card has finished its
                            // exit animation and collapsed to nothing. Completed rules
                            // never enter this state, so they are unaffected.
                            LaunchedEffect(isBeingUnarchived) {
                                if (isBeingUnarchived) {
                                    delay(350)
                                    onUnarchiveClick(expense)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * One archived rule on the Archive screen. Uses the same chrome as
 * [RecurringExpenseCard] so the two lists read as one family, but the actions are
 * archive-only: unarchive (or the completed popup). There is no switch here —
 * turning a rule back on is exactly what Unarchive means, and a completed
 * rule must never look like it can simply be switched back to life.
 */
@Composable
internal fun ArchivedRecurringCard(
    expense: BudgetRecurringExpenseUi,
    onUnarchiveClick: () -> Unit
) {
    val chipFillAlpha = 0.14f
    val categoryInk = MaterialTheme.colorScheme.onSurfaceVariant
    val categoryColor = categoryTint(categoryId = expense.categoryId, colorHex = expense.colorHex)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(if (MaterialTheme.colorScheme.isDark) BudgetCardFillDark else BudgetCardFillLight)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.accentInk.copy(alpha = 0.18f),
                shape = RoundedCornerShape(15.dp)
            )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val iconTint = categoryColor.copy(alpha = 0.45f)
                AppIconBox(
                    icon = expense.icon,
                    contentDescription = expense.categoryLabel,
                    size = 44.dp,
                    iconSize = 20.dp,
                    tint = iconTint,
                    backgroundColor = iconTint.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, iconTint.copy(alpha = 0.20f)),
                    shape = RoundedCornerShape(16.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = expense.title,
                        color = categoryInk,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = expense.amountLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RecurringMetaChip(label = expense.categoryLabel, accent = categoryInk)
                RecurringMetaChip(
                    label = expense.frequencyLabel,
                    accent = categoryInk,
                    fillAlpha = chipFillAlpha
                )
                Spacer(modifier = Modifier.weight(1f))
                RecurringMetaChip(
                    label = stringResource(
                        id = if (expense.isCompleted) R.string.label_recurring_archive_completed
                        else R.string.label_recurring_archive_turned_off
                    ),
                    accent = categoryInk,
                    fillAlpha = chipFillAlpha
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = expense.sourceDateLabel.asString(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )

                BudgetCardAction(
                    icon = Icons.Filled.Unarchive,
                    contentDescription = stringResource(id = R.string.label_recurring_unarchive),
                    label = stringResource(id = R.string.label_recurring_unarchive),
                    accent = MaterialTheme.colorScheme.onSurfaceVariant,
                    filled = false,
                    onClick = onUnarchiveClick
                )
            }
        }
    }
}

/**
 * The sleek entry card at the top of the active recurring list, just below
 * the animated tab switcher. It is the only door into Archive: while the archive
 * is empty it is still shown, muted, so the affordance stays discoverable; the
 * count badge appears once anything is in.
 */
@Composable
internal fun RecurringArchiveEntryCard(
    archivedCount: Int,
    onClick: () -> Unit
) {
    val muted = archivedCount == 0
    val ink = if (muted) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    } else {
        MaterialTheme.colorScheme.accentInk
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(if (MaterialTheme.colorScheme.isDark) BudgetCardFillDark else BudgetCardFillLight)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.accentInk.copy(alpha = 0.18f),
                shape = RoundedCornerShape(15.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIconBox(
            icon = Icons.Filled.Archive,
            contentDescription = stringResource(id = R.string.title_recurring_archive),
            size = 40.dp,
            iconSize = 19.dp,
            tint = ink,
            backgroundColor = ink.copy(alpha = 0.10f),
            border = BorderStroke(1.dp, ink.copy(alpha = 0.22f)),
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(id = R.string.title_recurring_archive),
                color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(id = R.string.format_recurring_archive_count, archivedCount),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodySmall
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = stringResource(id = R.string.title_recurring_archive),
            tint = ink,
            modifier = Modifier.size(20.dp)
        )
    }
}
