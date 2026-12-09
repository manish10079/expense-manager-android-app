package com.mknlabs.expensetracker.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mknlabs.expensetracker.R
import com.mknlabs.expensetracker.core.ui.adaptive.FontScaleTier
import com.mknlabs.expensetracker.core.ui.adaptive.LocalFontScaleInfo
import com.mknlabs.expensetracker.core.ui.theme.accentInk
import com.mknlabs.expensetracker.core.ui.theme.chipSelected
import com.mknlabs.expensetracker.core.ui.theme.chipSelectedInk
import com.mknlabs.expensetracker.core.ui.theme.isDark
import com.mknlabs.expensetracker.core.ui.theme.sheet
import kotlinx.coroutines.launch

/**
 * A single selectable option for [DialogModeSelector].
 *
 * @param id          Unique identifier used to track the selected option.
 * @param label       Display text shown in the pill and the bottom sheet card.
 * @param description Optional secondary copy shown below [label] in the sheet card.
 * @param icon        Optional icon shown both in the pill and the sheet card tile.
 * @param iconTint    Optional tint for [icon].
 */
data class DialogModeOption<T>(
    val id: T,
    val label: String,
    val description: String? = null,
    val icon: ImageVector? = null,
    val iconTint: Color? = null
)

/**
 * A selector trigger that opens [ViewByBottomSheet] — a Material 3 modal bottom
 * sheet with a 2-column grid of option cards. Callers can supply [triggerContent]
 * to customize the pill (e.g. Split Tonal Bar in Transactions) or use the
 * default compact pill chip (e.g. AnalyticsHero).
 *
 * @param initialExpanded Whether to start with the sheet open (used by previews).
 */
@Composable
fun <T> DialogModeSelector(
    options: List<DialogModeOption<T>>,
    selectedId: T,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    menuMaxWidth: Dp = 120.dp,
    initialExpanded: Boolean = false,
    subtitle: String? = null,
    triggerContent: (@Composable (selectedOption: DialogModeOption<T>?, onClick: () -> Unit) -> Unit)? = null
) {
    var isSheetVisible by rememberSaveable { mutableStateOf(initialExpanded) }
    val selectedOption = options.firstOrNull { it.id == selectedId }

    Box(modifier = modifier) {
        if (triggerContent != null) {
            triggerContent(selectedOption) { isSheetVisible = true }
        } else {
            DefaultModePill(
                selectedOption = selectedOption,
                onClick = { isSheetVisible = true }
            )
        }

        if (isSheetVisible) {
            ViewByBottomSheet(
                options = options,
                selectedId = selectedId,
                subtitle = subtitle,
                onOptionSelected = { id ->
                    isSheetVisible = false
                    onOptionSelected(id)
                },
                onDismiss = { isSheetVisible = false }
            )
        }
    }
}

@Composable
private fun <T> DefaultModePill(
    selectedOption: DialogModeOption<T>?,
    onClick: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.isDark
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (isDark) {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            )
            .border(
                width = 1.dp,
                color = if (isDark) {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.outline
                },
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        selectedOption?.icon?.let { icon ->
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = selectedOption.iconTint ?: MaterialTheme.colorScheme.accentInk,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = selectedOption?.label ?: "",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Material 3 modal bottom sheet for choosing a view mode. Displays a header with
 * an optional [subtitle] and close button over a 2-column grid of option cards
 * (or a single column at [FontScaleTier.Huge]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ViewByBottomSheet(
    options: List<DialogModeOption<T>>,
    selectedId: T,
    subtitle: String?,
    onOptionSelected: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val isDark = MaterialTheme.colorScheme.isDark
    val isHugeFont = LocalFontScaleInfo.current.tier == FontScaleTier.Huge

    val dismissWithAnimation: () -> Unit = {
        scope.launch {
            sheetState.hide()
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.sheet,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
        ) {
            // Header row: title + optional subtitle on the left, circular Close on the right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.title_view_by),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = maxLinesForTier(compact = 1, large = 2, huge = 2),
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = maxLinesForTier(compact = 2, large = 3, huge = 3),
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (isDark) {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            )
                            .clickable(onClick = dismissWithAnimation),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.desc_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (isHugeFont) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    options.forEach { option ->
                        ViewByOptionCard(
                            option = option,
                            isSelected = option.id == selectedId,
                            onClick = {
                                scope.launch {
                                    sheetState.hide()
                                    onOptionSelected(option.id)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    options.chunked(2).forEach { rowOptions ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowOptions.forEach { option ->
                                ViewByOptionCard(
                                    option = option,
                                    isSelected = option.id == selectedId,
                                    onClick = {
                                        scope.launch {
                                            sheetState.hide()
                                            onOptionSelected(option.id)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                            if (rowOptions.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> ViewByOptionCard(
    option: DialogModeOption<T>,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark
    val cardShape = RoundedCornerShape(22.dp)

    val containerColor by animateColorAsState(
        targetValue = when {
            isSelected -> colorScheme.chipSelected
            isDark -> colorScheme.surfaceVariant.copy(alpha = 0.55f)
            else -> colorScheme.surface
        },
        animationSpec = tween(180),
        label = "viewByCardBg_${option.label}"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isSelected -> colorScheme.accentInk
            isDark -> colorScheme.outlineVariant.copy(alpha = 0.55f)
            else -> colorScheme.outline
        },
        animationSpec = tween(180),
        label = "viewByCardBorder_${option.label}"
    )
    val selectedGlyphTint = if (isDark) colorScheme.surface else colorScheme.onPrimary
    val iconTileColor = if (isSelected) {
        colorScheme.accentInk
    } else {
        colorScheme.surfaceVariant
    }
    val iconGlyphTint = if (isSelected) {
        selectedGlyphTint
    } else {
        option.iconTint ?: colorScheme.accentInk
    }

    Column(
        modifier = modifier
            .heightIn(min = 104.dp)
            .clip(cardShape)
            .background(containerColor)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = borderColor,
                shape = cardShape
            )
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            option.icon?.let { icon ->
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(iconTileColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconGlyphTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } ?: Spacer(modifier = Modifier.size(40.dp))

            if (isSelected) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(colorScheme.accentInk),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = selectedGlyphTint,
                        modifier = Modifier.size(13.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .border(
                            width = 1.5.dp,
                            color = colorScheme.outline,
                            shape = CircleShape
                        )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column {
            Text(
                text = option.label,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold
                ),
                color = if (isSelected) colorScheme.chipSelectedInk else colorScheme.onSurface,
                maxLines = maxLinesForTier(compact = 1, large = 2, huge = 2),
                overflow = TextOverflow.Ellipsis
            )
            if (!option.description.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = option.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) {
                        colorScheme.chipSelectedInk.copy(alpha = 0.85f)
                    } else {
                        colorScheme.onSurfaceVariant
                    },
                    maxLines = maxLinesForTier(compact = 2, large = 3, huge = 3),
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
