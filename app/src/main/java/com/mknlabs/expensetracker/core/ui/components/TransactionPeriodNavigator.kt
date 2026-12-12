package com.mknlabs.expensetracker.core.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mknlabs.expensetracker.R
import com.mknlabs.expensetracker.core.ui.adaptive.FontScaleTier
import com.mknlabs.expensetracker.core.ui.adaptive.LocalFontScaleInfo
import com.mknlabs.expensetracker.core.ui.theme.accentInk
import com.mknlabs.expensetracker.core.ui.theme.chipSelected
import com.mknlabs.expensetracker.core.ui.theme.chipSelectedInk
import com.mknlabs.expensetracker.core.ui.theme.isDark

enum class TransactionPeriodFilter(
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int
) {
    ALL(R.string.label_all, R.string.desc_view_by_all),
    DAILY(R.string.label_daily, R.string.desc_view_by_daily),
    MONTHLY(R.string.label_monthly, R.string.desc_view_by_monthly),
    YEARLY(R.string.label_yearly, R.string.desc_view_by_yearly)
}

fun transactionPeriodFilterOrDefault(name: String?): TransactionPeriodFilter {
    return TransactionPeriodFilter.entries.firstOrNull { it.name == name }
        ?: TransactionPeriodFilter.MONTHLY
}

@Composable
fun TransactionPeriodNavigator(
    modifier: Modifier = Modifier,
    selectedFilter: TransactionPeriodFilter,
    periodLabel: String,
    canNavigateBackward: Boolean,
    canNavigateForward: Boolean,
    onFilterSelected: (TransactionPeriodFilter) -> Unit,
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit,
    onLabelClick: (() -> Unit)? = null  // null = not clickable (e.g. ALL mode)
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark
    val isHugeFont = LocalFontScaleInfo.current.tier == FontScaleTier.Huge

    val capsuleFill = if (isDark) {
        colorScheme.surfaceVariant.copy(alpha = 0.75f)
    } else {
        colorScheme.surface
    }
    val capsuleBorder = if (isDark) {
        colorScheme.outlineVariant.copy(alpha = 0.6f)
    } else {
        colorScheme.outline
    }
    val periodPillBorder = colorScheme.accentInk.copy(alpha = if (isDark) 0.25f else 0.16f)

    val stepperCapsule: @Composable (Modifier) -> Unit = { capsuleModifier ->
        Row(
            modifier = capsuleModifier
                .defaultMinSize(minHeight = 44.dp)
                .clip(CircleShape)
                .background(capsuleFill)
                .border(width = 1.dp, color = capsuleBorder, shape = CircleShape)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (selectedFilter == TransactionPeriodFilter.ALL) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.DateRange,
                        contentDescription = null,
                        tint = colorScheme.accentInk,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = periodLabel,
                        color = colorScheme.onSurface,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                PeriodArrow(
                    enabled = true,
                    onClick = onPreviousClick,
                    icon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.desc_previous_period),
                            tint = colorScheme.accentInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )

                val isClickable = onLabelClick != null
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .then(
                            if (isClickable) {
                                Modifier.clickable { onLabelClick?.invoke() }
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DateRange,
                        contentDescription = stringResource(R.string.desc_select_period),
                        tint = colorScheme.accentInk,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = periodLabel,
                        color = colorScheme.onSurface,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                PeriodArrow(
                    enabled = true,
                    onClick = onNextClick,
                    icon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.desc_next_period),
                            tint = colorScheme.accentInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )
            }
        }
    }

    val periodTrigger: @Composable (Modifier) -> Unit = { triggerModifier ->
        DialogModeSelector(
            options = TransactionPeriodFilter.entries.map { filter ->
                DialogModeOption(
                    id = filter,
                    label = stringResource(filter.labelRes),
                    description = stringResource(filter.descriptionRes),
                    icon = when (filter) {
                        TransactionPeriodFilter.ALL -> Icons.AutoMirrored.Filled.List
                        TransactionPeriodFilter.DAILY -> Icons.Filled.Today
                        TransactionPeriodFilter.MONTHLY -> Icons.Filled.DateRange
                        TransactionPeriodFilter.YEARLY -> Icons.Filled.CalendarMonth
                    },
                    iconTint = colorScheme.accentInk
                )
            },
            selectedId = selectedFilter,
            onOptionSelected = onFilterSelected,
            subtitle = stringResource(R.string.subtitle_view_by_period),
            modifier = triggerModifier,
            triggerContent = { selectedOption, onClick ->
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .then(if (!isHugeFont) Modifier.fillMaxHeight() else Modifier.fillMaxWidth())
                        .clip(CircleShape)
                        .background(colorScheme.chipSelected)
                        .border(width = 1.dp, color = periodPillBorder, shape = CircleShape)
                        .clickable(onClick = onClick)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = selectedOption?.label.orEmpty(),
                        color = colorScheme.chipSelectedInk,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.title_view_by),
                        tint = colorScheme.chipSelectedInk,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        )
    }

    if (isHugeFont) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            stepperCapsule(Modifier.fillMaxWidth())
            periodTrigger(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            stepperCapsule(Modifier.weight(1f).fillMaxHeight())
            periodTrigger(Modifier.fillMaxHeight())
        }
    }
}

@Composable
private fun PeriodArrow(
    enabled: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        icon()
    }
}
