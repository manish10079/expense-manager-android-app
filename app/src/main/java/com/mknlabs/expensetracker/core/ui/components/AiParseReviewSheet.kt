package com.mknlabs.expensetracker.core.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.composables.icons.lucide.Calendar
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Tags
import com.composables.icons.lucide.Wallet
import com.composables.icons.lucide.FileText
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.RotateCw
import com.composables.icons.lucide.ArrowDown
import com.composables.icons.lucide.ArrowUp
import com.mknlabs.expensetracker.R
import com.mknlabs.expensetracker.ai.cloud.AiParseContract
import com.mknlabs.expensetracker.ai.cloud.AiParsedReviewItem
import com.mknlabs.expensetracker.core.ui.theme.ExpenseTrackerTheme
import com.mknlabs.expensetracker.core.ui.theme.accentInk
import com.mknlabs.expensetracker.core.ui.theme.categoryColor
import com.mknlabs.expensetracker.core.ui.theme.categorySoft
import com.mknlabs.expensetracker.core.ui.theme.cta
import com.mknlabs.expensetracker.core.ui.theme.paymentColor
import com.mknlabs.expensetracker.core.ui.theme.profileSheet
import com.mknlabs.expensetracker.core.ui.theme.sheet
import com.mknlabs.expensetracker.core.ui.theme.expense
import com.mknlabs.expensetracker.core.ui.theme.income
import com.mknlabs.expensetracker.core.ui.theme.isDark
import com.mknlabs.expensetracker.core.ui.theme.onCta
import com.mknlabs.expensetracker.data.constants.DEFAULT_CURRENCY_ID
import com.mknlabs.expensetracker.data.constants.categoryMap
import com.mknlabs.expensetracker.data.constants.paymentTypeMap
import com.mknlabs.expensetracker.models.CurrencyPosition
import com.mknlabs.expensetracker.models.Fund
import com.mknlabs.expensetracker.models.Tag
import com.mknlabs.expensetracker.utils.formatCurrencyValue
import com.mknlabs.expensetracker.utils.formatNumberValue
import com.mknlabs.expensetracker.utils.getCategoryIcon
import com.mknlabs.expensetracker.utils.getCurrency
import com.mknlabs.expensetracker.utils.toMinorUnits
import java.math.BigDecimal
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AiParseReviewSheet(
    items: List<AiParsedReviewItem>,
    onDismissRequest: () -> Unit,
    onAdd: (AiParsedReviewItem) -> Unit,
    onAddAll: ((List<AiParsedReviewItem>) -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    sourceLabel: String? = null,
    currencyId: Int = DEFAULT_CURRENCY_ID,
    funds: List<Fund> = emptyList(),
    tags: List<Tag> = emptyList(),
    isPro: Boolean = false,
    extraDetectedCount: Int = 0,
    onUpgradePro: (() -> Unit)? = null,
) {
    if (items.isEmpty()) return
    val dark = MaterialTheme.colorScheme.isDark
    var selectedId by remember(items.map { it.id }) {
        mutableStateOf(if (items.size == 1) items.first().id else null)
    }
    var pendingSave by remember { mutableStateOf<List<AiParsedReviewItem>?>(null) }
    var drafts by remember(items.map { it.id }) { mutableStateOf(items) }
    val selected = drafts.firstOrNull { it.id == selectedId }
    fun updateDraft(updated: AiParsedReviewItem) {
        drafts = drafts.map { if (it.id == updated.id) updated else it }
    }

    if (pendingSave == null) Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val configuration = LocalConfiguration.current
        val maxSheetHeight = (configuration.screenHeightDp * 0.88f).dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .widthIn(max = 440.dp)
                .heightIn(max = maxSheetHeight),
            shape = RoundedCornerShape(16.dp),
            color = if (dark) ReviewDarkCanvas else ReviewLightCanvas,
            border = BorderStroke(1.dp, if (dark) ReviewDarkBorder else ReviewLightBorder),
            shadowElevation = 20.dp,
        ) {
            when {
                items.size > 1 -> BatchTransactionList(
                    items = drafts,
                    dark = dark,
                    currencyId = currencyId,
                    onRetry = onRetry,
                    onItemChange = { updateDraft(it) },
                    onDismiss = onDismissRequest,
                    isPro = isPro,
                    onUpgradePro = onUpgradePro,
                    onAddAll = {
                        if (!isPro) {
                            onUpgradePro?.invoke()
                        } else {
                            pendingSave = drafts
                        }
                    },
                    onAddItem = { pendingSave = listOf(it) },
                    funds = funds,
                    tags = tags,
                    showBatchActions = true,
                )
                selected == null -> BatchTransactionList(
                    items = drafts,
                    dark = dark,
                    currencyId = currencyId,
                    onSelect = { selectedId = it.id },
                    onRetry = onRetry,
                    onDismiss = onDismissRequest,
                )
                else -> IosNotificationEnter {
                val selectedIndex = drafts.indexOfFirst { it.id == selected.id }.coerceAtLeast(0)
                val isSelectedLocked = !isPro && selectedIndex > 0
                ParsedDetailCard(
                    item = selected,
                    dark = dark,
                    currencyId = currencyId,
                    showBackToList = items.size > 1,
                    onBackToList = { selectedId = null },
                    onRetry = onRetry,
                    onItemChange = { updateDraft(it) },
                    funds = funds,
                    tags = tags,
                    isLocked = isSelectedLocked,
                    extraDetectedCount = if (!isSelectedLocked) extraDetectedCount else 0,
                    onUpgradePro = onUpgradePro,
                    onAdd = {
                        if (isSelectedLocked) {
                            onUpgradePro?.invoke()
                        } else {
                            pendingSave = listOf(selected)
                        }
                    },
                )
                }
            }
        }
        }
    }

    val confirmation = pendingSave
    if (confirmation != null) {
        TransactionSavedDialog(
            item = confirmation.first(),
            currencyId = currencyId,
            onFinished = {
                pendingSave = null
                if (confirmation.size == 1) {
                    onAdd(confirmation.first())
                } else if (onAddAll != null) {
                    onAddAll(confirmation)
                } else {
                    confirmation.forEach { onAdd(it) }
                }
            },
        )
    }
}

