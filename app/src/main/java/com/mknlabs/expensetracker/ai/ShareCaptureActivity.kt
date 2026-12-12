package com.mknlabs.expensetracker.ai

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mknlabs.expensetracker.R
import com.mknlabs.expensetracker.ai.cloud.AiParsedReviewItem
import com.mknlabs.expensetracker.core.ui.components.AiParseReviewSheet
import com.mknlabs.expensetracker.core.ui.theme.ExpenseTrackerTheme
import com.mknlabs.expensetracker.utils.toMinorUnits
import dagger.hilt.android.AndroidEntryPoint
import java.math.BigDecimal

@AndroidEntryPoint
class ShareCaptureActivity : AppCompatActivity() {

    private val extractViewModel: AiTextExtractViewModel by viewModels()
    private val saveViewModel: ShareCaptureViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android 15+ draws every target-35+ window edge-to-edge by default; calling this
        // keeps the same look on older versions and keeps the transparent bars in step.
        enableEdgeToEdge()
        intent?.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val share = intent.toIncomingShare()
        val uri = share?.documentUri
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        setContent {
            ExpenseTrackerTheme {
                ShareCaptureDialog(
                    share = share,
                    extractViewModel = extractViewModel,
                    onSave = { item, fingerprint, done ->
                        saveViewModel.save(item, fingerprint, done)
                    },
                    onSaveAll = { allItems, fingerprint, done ->
                        saveViewModel.saveAll(allItems, fingerprint, done)
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }
}

@Composable
private fun ShareCaptureDialog(
    share: IncomingShare?,
    extractViewModel: AiTextExtractViewModel,
    onSave: (AiParsedReviewItem, String, () -> Unit) -> Unit,
    onSaveAll: (List<AiParsedReviewItem>, String, () -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    var loading by remember { mutableStateOf(true) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    var scanStatusRes by remember { mutableStateOf<Int?>(null) }
    var retryTick by remember { mutableStateOf(0) }
    val items = remember { mutableStateListOf<AiParsedReviewItem>() }
    var totalDetected by remember { mutableStateOf(0) }
    var isPro by remember { mutableStateOf(false) }
    var fingerprint by remember { mutableStateOf("") }

    LaunchedEffect(share, retryTick) {
        if (share == null) {
            errorRes = R.string.msg_ai_parse_failed
            loading = false
            return@LaunchedEffect
        }
        val uri = share.documentUri
        if (uri != null) {
            extractViewModel.parseFromDocument(uri) { outcome ->
                loading = false
                when (outcome) {
                    DocumentParseOutcome.PlayServicesUnavailable,
                    DocumentParseOutcome.Failed,
                    -> errorRes = R.string.msg_ai_parse_failed
                    DocumentParseOutcome.DailyLimit -> errorRes = R.string.msg_ai_daily_limit
                    DocumentParseOutcome.Duplicate -> errorRes = R.string.msg_ai_receipt_already_added
                    is DocumentParseOutcome.RawAdd -> {
                        scanStatusRes = outcome.reason.messageRes()
                    }
                    is DocumentParseOutcome.Review -> {
                        fingerprint = outcome.fingerprint
                        totalDetected = outcome.totalDetected
                        isPro = outcome.isPro
                        items.clear()
                        items.addAll(outcome.items)
                    }
                }
            }
        } else {
            val text = share.text.orEmpty()
            extractViewModel.parse(text) { outcome ->
                loading = false
                when (outcome) {
                    TextParseOutcome.Failed -> errorRes = R.string.msg_ai_parse_failed
                    TextParseOutcome.DailyLimit -> errorRes = R.string.msg_ai_daily_limit
                    is TextParseOutcome.RawAdd -> {
                        scanStatusRes = outcome.reason.messageRes()
                    }
                    is TextParseOutcome.Review -> {
                        totalDetected = outcome.totalDetected
                        isPro = outcome.isPro
                        items.clear()
                        items.addAll(outcome.items)
                    }
                }
            }
        }
    }

    if (loading || scanStatusRes != null) {
        com.mknlabs.expensetracker.core.ui.components.ReceiptScanningDialog(
            uri = share?.documentUri,
            statusMessageRes = scanStatusRes,
            onRetry = {
                scanStatusRes = null
                loading = true
                retryTick++
            },
            onCancel = onDismiss,
        )
        return@ShareCaptureDialog
    }

    if (errorRes == null && items.isNotEmpty()) {
        val extraCount = (totalDetected - items.size).coerceAtLeast(0)
        AiParseReviewSheet(
            items = items.toList(),
            isPro = isPro,
            extraDetectedCount = extraCount,
            onDismissRequest = onDismiss,
            onAdd = { item ->
                onSave(item, fingerprint) {
                    items.removeAll { it.id == item.id }
                    if (items.isEmpty()) onDismiss()
                }
            },
            onAddAll = { allItems ->
                onSaveAll(allItems, fingerprint) {
                    items.clear()
                    onDismiss()
                }
            },
            onRetry = {
                scanStatusRes = null
                loading = true
                retryTick++
            },
        )
        return@ShareCaptureDialog
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.label_sms_inbox_edit_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                )
                if (errorRes != null) {
                    Text(text = stringResource(errorRes!!))
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.label_cancel))
                    }
                }
            }
        }
    }
}
