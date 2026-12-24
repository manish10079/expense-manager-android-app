package com.mknlabs.expensetracker.core.ui.components

import android.net.Uri
import java.io.File
import androidx.core.content.FileProvider
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import com.mknlabs.expensetracker.R
import com.mknlabs.expensetracker.ai.DocumentParseOutcome
import com.mknlabs.expensetracker.ai.messageRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.mknlabs.expensetracker.feature.smsinbox.ui.SmsInboxItemUi
import com.mknlabs.expensetracker.models.CategoryType
import com.mknlabs.expensetracker.models.AmountFormatPreferences
import com.mknlabs.expensetracker.core.ui.adaptive.LocalAppWindowInfo
import com.mknlabs.expensetracker.models.PaymentType
import com.mknlabs.expensetracker.models.RecurringPlanEdit
import com.mknlabs.expensetracker.models.RecurringTransactionDraft
import com.mknlabs.expensetracker.models.RecurringFrequency
import com.mknlabs.expensetracker.models.RecurringTransactionRule
import com.mknlabs.expensetracker.models.Transaction
import com.mknlabs.expensetracker.models.TransactionCardCustomizationSettings
import com.mknlabs.expensetracker.models.UserProfile
import com.mknlabs.expensetracker.core.ui.components.AddQuickFloatingArc
import com.mknlabs.expensetracker.core.ui.components.AddUnifiedSmartSheet
import com.mknlabs.expensetracker.core.ui.components.ReceiptAttachmentSheet
import com.mknlabs.expensetracker.core.ui.components.AiParseReviewSheet
import com.mknlabs.expensetracker.core.ui.components.TransactionSavedDialog
import com.mknlabs.expensetracker.core.ui.components.ModernConfirmationDialog
import com.mknlabs.expensetracker.models.AddTransactionUiPattern
import com.mknlabs.expensetracker.core.ui.components.AiTextExtractBottomSheet
import com.mknlabs.expensetracker.ai.cloud.AiParsedReviewItem
import com.mknlabs.expensetracker.models.SyncState
import com.mknlabs.expensetracker.data.constants.DEFAULT_PAYMENT_TYPE_ID
import com.mknlabs.expensetracker.utils.toMinorUnits
import com.mknlabs.expensetracker.core.ui.navigation.AppNavigationHost
import com.mknlabs.expensetracker.core.ui.navigation.AppRoute
import com.mknlabs.expensetracker.core.ui.navigation.LocalUpgradeToPro
import com.mknlabs.expensetracker.core.ui.navigation.resolveBackNavigationRoute
import com.mknlabs.expensetracker.feature.analytics.ui.AnalyticsViewModel
import com.mknlabs.expensetracker.feature.budget.ui.BudgetAndRecurringViewModel
import com.mknlabs.expensetracker.feature.calendar.ui.CalendarViewModel
import com.mknlabs.expensetracker.feature.home.ui.HomeViewModel
import com.mknlabs.expensetracker.feature.settings.ui.SettingsViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.mknlabs.expensetracker.feature.transactions.ui.AddTransactionFundsViewModel
import com.mknlabs.expensetracker.feature.transactions.ui.TransactionTagsViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mknlabs.expensetracker.feature.transactions.ui.TransactionsViewModel
import androidx.compose.ui.unit.dp

@Composable
fun MainScaffold(
    currentRoute: AppRoute,
    previousRoute: AppRoute,
    addTransactionOriginRoute: AppRoute = previousRoute,
    profileOriginRoute: AppRoute,
    paywallOriginRoute: AppRoute,
    isBottomBarVisible: Boolean,
    transactions: List<Transaction>,
    transactionCount: Int,
    recurringRules: List<RecurringTransactionRule>,
    selectedTransaction: Transaction?,
    addTransactionDraftAmount: String?,
    addTransactionDraftNote: String?,
    addTransactionDraftCategoryId: Int? = null,
    addTransactionDraftTypeId: Int? = null,
    addTransactionDraftPaymentTypeId: Int? = null,
    addTransactionDraftCreatedAt: Long? = null,
    addTransactionDraftAutoStartVoice: Boolean = false,
    onVoiceAutoStarted: () -> Unit = {},
    addTransactionDraftStartAsRecurring: Boolean = false,
    onAddTransactionDraftStartAsRecurringChange: (Boolean) -> Unit = {},
    /** Detected-SMS notification focus: inbox row to open, and whether Edit was used. */
    smsInboxFocusId: String? = null,
    smsInboxOpenEditor: Boolean = false,
    onSmsInboxFocusConsumed: () -> Unit = {},
    /** The detection the Add Transaction draft was built from, when the inbox opened it. */
    smsInboxDraftDetectionId: String? = null,
    /** A live card was tapped: review that detection in the Add Transaction screen. */
    onSmsInboxReview: (SmsInboxItemUi) -> Unit = {},
    /** A filed card was tapped: open the transaction it created. */
    onSmsInboxOpenTransaction: (String) -> Unit = {},
    /**
     * The detection draft was saved. Carries the row id and the transaction that was
     * written, so the inbox can record the filing the user actually performed.
     */
    /** The Add Transaction screen was left without saving: drop the detection link. */
    onSmsInboxDraftConsumed: () -> Unit = {},
    categories: List<CategoryType>,
    paymentMethods: List<PaymentType>,
    transactionCardCustomizationSettings: TransactionCardCustomizationSettings,
    userProfile: UserProfile,
    selectedCurrencyId: Int,
    amountFormatPreferences: AmountFormatPreferences,
    selectedDateFormatPattern: String,
    selectedTimeFormat: String,
    isAppLockEnabled: Boolean,
    isLockOverlayActive: Boolean = false,
    incomingShare: com.mknlabs.expensetracker.ai.IncomingShare? = null,
    onIncomingShareConsumed: () -> Unit = {},
    hasAppLockPin: Boolean,
    isBiometricEnabled: Boolean,
    isScrambledPinKeypadEnabled: Boolean,
    isBlurInRecentsEnabled: Boolean,
    isScreenshotProtectionEnabled: Boolean,
    isDailyReminderEnabled: Boolean,
    isBudgetLimitAlertsEnabled: Boolean,
    isMissedEntryReminderEnabled: Boolean,
    isGoalRemindersEnabled: Boolean,
    isLargeTransactionAlertsEnabled: Boolean,
    isWeeklySummaryEnabled: Boolean,
    isBillRemindersEnabled: Boolean,
    isFinancialInsightsEnabled: Boolean,
    isCloudSecurityEnabled: Boolean,
    largeTransactionThresholdMinor: Long,
    weeklySummaryTimeMillis: Long,
    reminderMorningStartHour: Int,
    reminderMorningEndHour: Int,
    reminderEveningStartHour: Int,
    reminderEveningEndHour: Int,
    isAdsEnabled: Boolean,
    autoLockDurationMinutes: Int,
    isAutoBackupEnabled: Boolean,
    autoBackupFrequencyDays: Int,
    userTier: com.mknlabs.expensetracker.models.UserTier,
    appSettings: com.mknlabs.expensetracker.models.AppSettings,
    onRouteChange: (AppRoute) -> Unit,
    onProfileOriginRouteChange: (AppRoute) -> Unit,
    onBottomBarVisibilityChange: (Boolean) -> Unit,
    onSelectedTransactionChange: (Transaction?) -> Unit,
    onAddTransactionDraftAmountChange: (String?) -> Unit,
    onAddTransactionDraftNoteChange: (String?) -> Unit,
    onAddTransactionDraftCategoryIdChange: (Int?) -> Unit = {},
    onAddTransactionDraftTypeIdChange: (Int?) -> Unit = {},
    onAddTransactionDraftPaymentTypeIdChange: (Int?) -> Unit = {},
    onAddTransactionDraftCreatedAtChange: (Long?) -> Unit = {},
    onSaveTransaction: (Transaction, RecurringTransactionDraft?, RecurringTransactionRule?, Boolean, List<String>, String?) -> Boolean,
    onSaveTransactions: ((List<Pair<Transaction, List<String>>>) -> Unit)? = null,
    onDeleteTransaction: (String) -> Unit,
    onSwipeDeleteTransaction: (Transaction) -> Unit = {},
    onRestoreTransaction: (Transaction, RecurringTransactionRule?) -> Unit = { _, _ -> },
    onDuplicateTransaction: (Transaction, (Transaction) -> Unit) -> Unit = { _, _ -> },
    onDeleteRecurring: (String) -> Unit,
    onRecurringEnabledChange: (String, Boolean) -> Unit,
    onRecurringNotificationsEnabledChange: (String, Boolean) -> Unit,
    onUpdateRecurringRule: (String, RecurringFrequency, Int) -> Unit,
    onSaveRecurringPlan: (String, RecurringFrequency, RecurringPlanEdit) -> Unit = { _, _, _ -> },
    onConvertRecurringToRegular: (String) -> Unit = {},
    onPayInstallments: (List<String>) -> Unit = {},
    onSkipInstallment: (String) -> Unit = {},
    onUndoInstallment: (String) -> Unit = {},
    onCreateCustomCategory: (String, String, Int) -> Unit,
    onCreateCustomPaymentType: (String, String) -> Unit,
    onDeleteCustomCategory: (Int) -> Unit,
    onDeleteCustomPaymentType: (Int) -> Unit,
    onGoalsClick: () -> Unit,
    onTransactionCardCustomizationSettingsChange: (TransactionCardCustomizationSettings) -> Unit,
    onUserProfileChange: (UserProfile) -> Unit,
    onDailyReminderChange: (Boolean) -> Unit,
    onBudgetLimitAlertsChange: (Boolean) -> Unit,
    onMissedEntryReminderChange: (Boolean) -> Unit,
    onGoalRemindersChange: (Boolean) -> Unit,
    onReminderWindowChange: (com.mknlabs.expensetracker.models.ReminderWindow, Int, Int) -> Unit,
    onExpenseRemindersChange: (Boolean) -> Unit,
    onLargeTransactionAlertsChange: (Boolean) -> Unit,
    onWeeklySummaryChange: (Boolean) -> Unit,
    onBillRemindersChange: (Boolean) -> Unit,
    onFinancialInsightsChange: (Boolean) -> Unit,
    onCloudSecurityChange: (Boolean) -> Unit,
    onLargeTransactionThresholdChange: (Long) -> Unit,
    onWeeklySummaryTimeChange: (Long) -> Unit,
    onPremiumCardClick: () -> Unit,
    onTestNotification: () -> Unit,
    onDatabaseBackupFileSelected: (Uri) -> Unit,
    onDatabaseRestoreFileSelected: (Uri) -> Unit,
    onJsonExportFileSelected: (Uri) -> Unit,
    onJsonImportFileSelected: (Uri) -> Unit,
    onLegacyImportFileSelected: (Uri) -> Unit,
    onDeleteAllTransactionsClick: () -> Unit,
    onBiometricLockChange: (Boolean) -> Unit,
    onScrambledPinKeypadChange: (Boolean) -> Unit,
    onBlurInRecentsChange: (Boolean) -> Unit,
    onScreenshotProtectionChange: (Boolean) -> Unit,
    onAutoLockDurationChange: (Int) -> Unit,
    onAppLockToggleChange: (Boolean) -> Unit,
    onAutoBackupEnabledChange: (Boolean) -> Unit,
    onAutoBackupFrequencyChange: (Int) -> Unit,
    onCloudSyncEnabledChange: (Boolean) -> Unit,
    onLinkAccountClick: () -> Unit,
    onLogoutClick: () -> Unit,
    onDirectSignOut: () -> Unit = {},
    onAdFreeAccessClick: () -> Unit = {},
    onShowUpgradeSheet: () -> Unit,
    onPrepareForExternalActivity: () -> Unit,
    onQuickVoiceClick: () -> Unit = {},
    /** Voice transcript to fill into the unified add input box (no auto-parse). */
    unifiedPrefillText: String? = null,
    onUnifiedPrefillConsumed: () -> Unit = {},
) {
    val transactionsViewModel: TransactionsViewModel = hiltViewModel()
    val transactionsUiState by transactionsViewModel.uiState.collectAsStateWithLifecycle()
    val isSelectionMode = currentRoute == AppRoute.Transactions && transactionsUiState.isSelectionMode
    val saveableStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    val showFixedBottomNavBar = currentRoute.showsFixedBottomBar && !isSelectionMode

    // Adaptive shell: the branded rail replaces the floating bottom bar everywhere
    // except the classic Compact portrait phone footprint (incl. phone landscape,
    // where width is sufficient for a rail).
    val useNavigationRail = showFixedBottomNavBar && !LocalAppWindowInfo.current.isCompactPortrait
    val backNavigationRoute = resolveBackNavigationRoute(
        currentRoute = currentRoute,
        profileOriginRoute = profileOriginRoute,
        previousRoute = previousRoute,
        paywallOriginRoute = paywallOriginRoute,
        addTransactionOriginRoute = addTransactionOriginRoute
    )
    val colorScheme = MaterialTheme.colorScheme

    // Shared visibility controller for the standalone BrandAddFab. Tab
    // screens flip this from their list's scroll direction; the slot composable
    // reads only this value so bar flips stay scoped.
    val addFabVisibility = remember { mutableStateOf(true) }
    var showAiExtractSheet by remember { mutableStateOf(false) }
    var showAiReviewSheet by remember { mutableStateOf(false) }
    var savedConfirmation by remember { mutableStateOf<AiParsedReviewItem?>(null) }
    val aiReviewItems = remember { mutableStateListOf<AiParsedReviewItem>() }
    var aiReviewTotalDetected by remember { mutableStateOf(0) }
    var aiReviewIsPro by remember { mutableStateOf(false) }
    // Hidden while the paywall is on top so the review card cannot float over it; cleared
    // as soon as the user leaves the paywall, which brings the same drafts back.
    var aiReviewHiddenForPaywall by remember { mutableStateOf(false) }
    var aiReviewSourceText by remember { mutableStateOf("") }
    var pendingOcrFingerprint by remember { mutableStateOf("") }
    var ocrPlayServicesError by remember { mutableStateOf(false) }
    var documentParseBusy by remember { mutableStateOf(false) }
    var documentParseUri by remember { mutableStateOf<Uri?>(null) }
    var documentParseText by remember { mutableStateOf<String?>(null) }
    var scanStatusRes by remember { mutableStateOf<Int?>(null) }
    var aiParseErrorRes by remember { mutableStateOf<Int?>(null) }
    var addFabMenuExpanded by remember { mutableStateOf(false) }
    var unifiedRetryText by remember { mutableStateOf<String?>(null) }
    var showReceiptAttachSheet by remember { mutableStateOf(false) }
    val aiExtractViewModel: com.mknlabs.expensetracker.ai.AiTextExtractViewModel = hiltViewModel()
    val reviewFundsViewModel: AddTransactionFundsViewModel = hiltViewModel()
    val reviewTagsViewModel: TransactionTagsViewModel = hiltViewModel()
    val reviewFunds by reviewFundsViewModel.funds.collectAsStateWithLifecycle()
    val reviewTags by reviewTagsViewModel.allTags.collectAsStateWithLifecycle()
    fun applyIncomingDocumentOutcome(outcome: DocumentParseOutcome) {
        when (outcome) {
            DocumentParseOutcome.PlayServicesUnavailable -> {
                documentParseBusy = false
                documentParseUri = null
                documentParseText = null
                scanStatusRes = null
                ocrPlayServicesError = true
            }
            DocumentParseOutcome.DailyLimit -> {
                documentParseBusy = false
                documentParseUri = null
                documentParseText = null
                scanStatusRes = null
                aiParseErrorRes = R.string.msg_ai_daily_limit
            }
            DocumentParseOutcome.Failed -> {
                documentParseBusy = false
                documentParseUri = null
                documentParseText = null
                scanStatusRes = null
                aiParseErrorRes = R.string.msg_ai_parse_failed
            }
            DocumentParseOutcome.Duplicate -> {
                documentParseBusy = false
                documentParseUri = null
                documentParseText = null
                scanStatusRes = null
                aiParseErrorRes = R.string.msg_ai_receipt_already_added
            }
            is DocumentParseOutcome.RawAdd -> {
                pendingOcrFingerprint = outcome.fingerprint
                aiReviewSourceText = outcome.sourceText
                scanStatusRes = outcome.reason.messageRes()
                documentParseBusy = true
            }
            is DocumentParseOutcome.Review -> {
                documentParseBusy = false
                scanStatusRes = null
                pendingOcrFingerprint = outcome.fingerprint
                aiReviewSourceText = outcome.sourceText
                aiReviewTotalDetected = outcome.totalDetected
                aiReviewIsPro = outcome.isPro
                aiReviewItems.clear()
                aiReviewItems.addAll(outcome.items)
                showAiReviewSheet = true
            }
        }
    }

    val context = LocalContext.current
    fun startDocumentParse(uri: Uri) {
        showReceiptAttachSheet = false
        addFabMenuExpanded = false
        documentParseBusy = true
        documentParseUri = uri
        documentParseText = null
        scanStatusRes = null
        aiExtractViewModel.parseFromDocument(uri) { applyIncomingDocumentOutcome(it) }
    }
    val addFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        startDocumentParse(uri)
    }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { saved ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (!saved || uri == null) return@rememberLauncherForActivityResult
        startDocumentParse(uri)
    }

    androidx.compose.runtime.LaunchedEffect(incomingShare, isLockOverlayActive) {
        val share = incomingShare ?: return@LaunchedEffect
        if (isLockOverlayActive) return@LaunchedEffect
        val uri = share.documentUri
        if (uri != null) {
            documentParseBusy = true
            documentParseUri = uri
            documentParseText = null
            scanStatusRes = null
            aiExtractViewModel.parseFromDocument(uri) { outcome ->
                applyIncomingDocumentOutcome(outcome)
                onIncomingShareConsumed()
            }
            return@LaunchedEffect
        }
        val text = share.text?.trim().orEmpty()
        if (text.isEmpty()) {
            onIncomingShareConsumed()
            return@LaunchedEffect
        }
        documentParseBusy = true
        documentParseUri = null
        documentParseText = text
        scanStatusRes = null
        aiExtractViewModel.parse(text) { outcome ->
            when (outcome) {
                is com.mknlabs.expensetracker.ai.TextParseOutcome.Review -> {
                    documentParseBusy = false
                    documentParseText = null
                    scanStatusRes = null
                    aiReviewSourceText = text
                    aiReviewTotalDetected = outcome.totalDetected
                    aiReviewIsPro = outcome.isPro
                    aiReviewItems.clear()
                    aiReviewItems.addAll(outcome.items)
                    showAiReviewSheet = true
                }
                is com.mknlabs.expensetracker.ai.TextParseOutcome.RawAdd -> {
                    aiReviewSourceText = text
                    scanStatusRes = com.mknlabs.expensetracker.ai.AiRawAddReason.SharedText.messageRes()
                    documentParseBusy = true
                }
                com.mknlabs.expensetracker.ai.TextParseOutcome.DailyLimit -> {
                    documentParseBusy = false
                    documentParseText = null
                    scanStatusRes = null
                    aiParseErrorRes = R.string.msg_ai_daily_limit
                }
                com.mknlabs.expensetracker.ai.TextParseOutcome.Failed -> {
                    documentParseBusy = false
                    documentParseText = null
                    scanStatusRes = null
                    aiParseErrorRes = R.string.msg_ai_parse_failed
                }
            }
            onIncomingShareConsumed()
        }
    }

    if (documentParseBusy) {
        ReceiptScanningDialog(
            uri = documentParseUri,
            statusMessageRes = scanStatusRes,
            onRetry = {
                scanStatusRes = null
                val uri = documentParseUri
                val text = documentParseText
                if (uri != null) {
                    aiExtractViewModel.parseFromDocument(uri) { applyIncomingDocumentOutcome(it) }
                } else if (!text.isNullOrBlank()) {
                    aiExtractViewModel.parse(text) { outcome ->
                        when (outcome) {
                            is com.mknlabs.expensetracker.ai.TextParseOutcome.Review -> {
                                documentParseBusy = false
                                documentParseText = null
                                scanStatusRes = null
                                aiReviewSourceText = text
                                aiReviewTotalDetected = outcome.totalDetected
                                aiReviewIsPro = outcome.isPro
                                aiReviewItems.clear()
                                aiReviewItems.addAll(outcome.items)
                                showAiReviewSheet = true
                            }
                            is com.mknlabs.expensetracker.ai.TextParseOutcome.RawAdd -> {
                                scanStatusRes = com.mknlabs.expensetracker.ai.AiRawAddReason.SharedText.messageRes()
                            }
                            com.mknlabs.expensetracker.ai.TextParseOutcome.DailyLimit -> {
                                documentParseBusy = false
                                documentParseText = null
                                scanStatusRes = null
                                aiParseErrorRes = R.string.msg_ai_daily_limit
                            }
                            com.mknlabs.expensetracker.ai.TextParseOutcome.Failed -> {
                                documentParseBusy = false
                                documentParseText = null
                                scanStatusRes = null
                                aiParseErrorRes = R.string.msg_ai_parse_failed
                            }
                        }
                    }
                }
            },
            onCancel = {
                documentParseBusy = false
                documentParseUri = null
                documentParseText = null
                scanStatusRes = null
            },
        )
    }
    if (ocrPlayServicesError) {
        AlertDialog(
            onDismissRequest = { ocrPlayServicesError = false },
            text = { Text(stringResource(R.string.msg_ocr_play_services_required)) },
            confirmButton = {
                TextButton(onClick = { ocrPlayServicesError = false }) {
                    Text(stringResource(R.string.label_ok))
                }
            },
        )
    }
    aiParseErrorRes?.let { resId ->
        val dismiss = { aiParseErrorRes = null }
        ModernConfirmationDialog(
            onDismissRequest = dismiss,
            title = stringResource(
                if (resId == R.string.msg_ai_daily_limit) {
                    R.string.title_ai_daily_limit
                } else {
                    resId
                },
            ),
            text = if (resId == R.string.msg_ai_daily_limit) {
                stringResource(resId)
            } else {
                "\u00A0"
            },
            confirmButtonText = stringResource(R.string.label_close),
            onConfirm = dismiss,
            headerIcon = PhosphorIcons.Regular.Info,
            showDismissButton = false,
        )
    }

    val addUiPattern = appSettings.addTransactionUiPattern
    LaunchedEffect(unifiedPrefillText) {
        if (!unifiedPrefillText.isNullOrBlank()) {
            addFabMenuExpanded = true
        }
    }
    LaunchedEffect(addFabMenuExpanded, addUiPattern) {
        if (!addFabMenuExpanded) return@LaunchedEffect
        if (addUiPattern != AddTransactionUiPattern.QUICK_FLOATING_ARC) return@LaunchedEffect
        delay(8_000)
        addFabMenuExpanded = false
    }

    LaunchedEffect(currentRoute) {
        if (aiReviewHiddenForPaywall && currentRoute != AppRoute.Paywall) {
            aiReviewHiddenForPaywall = false
        }
    }

    LaunchedEffect(currentRoute) {
        if (currentRoute != AppRoute.AddTransaction && currentRoute != AppRoute.ItemizedCalculator && currentRoute != AppRoute.Calculator) {
            saveableStateHolder.removeState(AppRoute.AddTransaction)
            onSelectedTransactionChange(null)
            onAddTransactionDraftAmountChange(null)
            onAddTransactionDraftNoteChange(null)
            onAddTransactionDraftCategoryIdChange(null)
            onAddTransactionDraftTypeIdChange(null)
            onAddTransactionDraftPaymentTypeIdChange(null)
            onAddTransactionDraftCreatedAtChange(null)
            onAddTransactionDraftStartAsRecurringChange(false)
            // The draft is gone, so no detection is being reviewed any more. Leaving that
            // link behind would attach it to whatever gets saved next.
            onSmsInboxDraftConsumed()
        }
        if (currentRoute != AppRoute.Transactions) {
            transactionsViewModel.clearSelection()
        }
    }

    BackHandler(enabled = backNavigationRoute != null) {
        when {
            currentRoute == AppRoute.AddTransaction -> {
                onBottomBarVisibilityChange(false)
                onRouteChange(backNavigationRoute ?: AppRoute.Home)
            }
            currentRoute == AppRoute.ItemizedCalculator || currentRoute == AppRoute.Calculator -> {
                onBottomBarVisibilityChange(false)
                onRouteChange(previousRoute)
            }
            backNavigationRoute != null -> {
                onBottomBarVisibilityChange(false)
                onRouteChange(backNavigationRoute)
            }
        }
    }

    CompositionLocalProvider(
        LocalLockOverlayActive provides isLockOverlayActive,
        LocalAddFabVisibility provides addFabVisibility,
        // Installed once here so every "Upgrade to Pro" affordance below — gated actions,
        // settings rows, the membership screen, the transaction editor — can open the
        // paywall without carrying a navigation dependency of its own.
        LocalUpgradeToPro provides {
            onBottomBarVisibilityChange(false)
            onRouteChange(AppRoute.Paywall)
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.background)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
        ) {
        PreloadSecondaryScreenData(
            transactions = transactions,
            categories = categories,
            recurringRules = recurringRules,
            selectedCurrencyId = selectedCurrencyId,
            amountFormatPreferences = amountFormatPreferences,
            selectedDateFormatPattern = selectedDateFormatPattern,
            selectedTimeFormat = selectedTimeFormat,
            transactionCount = transactionCount,
            isAdsEnabled = isAdsEnabled,
            autoLockDurationMinutes = autoLockDurationMinutes,
            userProfile = userProfile,
            transactionCardCustomizationSettings = transactionCardCustomizationSettings,
            paymentMethods = paymentMethods,
            isCloudSyncEnabled = appSettings.isCloudSyncEnabled,
            userTier = userTier
        )

        val hazeState = remember { HazeState() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = if (useNavigationRail) AppNavigationRailWidth + 12.dp else 0.dp)
                .hazeSource(state = hazeState)
        ) {
            AppNavigationHost(
            saveableStateHolder = saveableStateHolder,
            isAdsEnabled = isAdsEnabled,
            currentRoute = currentRoute,
            previousRoute = previousRoute,
            addTransactionOriginRoute = addTransactionOriginRoute,
            profileOriginRoute = profileOriginRoute,
            paywallOriginRoute = paywallOriginRoute,
            transactions = transactions,
            transactionCount = transactionCount,
            recurringRules = recurringRules,
            selectedTransaction = selectedTransaction,
            addTransactionDraftAmount = addTransactionDraftAmount,
            addTransactionDraftNote = addTransactionDraftNote,
            addTransactionDraftCategoryId = addTransactionDraftCategoryId,
            addTransactionDraftTypeId = addTransactionDraftTypeId,
            addTransactionDraftPaymentTypeId = addTransactionDraftPaymentTypeId,
            addTransactionDraftCreatedAt = addTransactionDraftCreatedAt,
            addTransactionDraftAutoStartVoice = addTransactionDraftAutoStartVoice,
            onVoiceAutoStarted = onVoiceAutoStarted,
            addTransactionDraftStartAsRecurring = addTransactionDraftStartAsRecurring,
            onAddTransactionDraftStartAsRecurringChange = onAddTransactionDraftStartAsRecurringChange,
            smsInboxFocusId = smsInboxFocusId,
            smsInboxOpenEditor = smsInboxOpenEditor,
            onSmsInboxFocusConsumed = onSmsInboxFocusConsumed,
            smsInboxDraftDetectionId = smsInboxDraftDetectionId,
            onSmsInboxReview = onSmsInboxReview,
            onSmsInboxOpenTransaction = onSmsInboxOpenTransaction,
            categories = categories,
            paymentMethods = paymentMethods,
            transactionCardCustomizationSettings = transactionCardCustomizationSettings,
            userProfile = userProfile,
            appSettings = appSettings,
            selectedCurrencyId = selectedCurrencyId,
            amountFormatPreferences = amountFormatPreferences,
            selectedDateFormatPattern = selectedDateFormatPattern,
            selectedTimeFormat = selectedTimeFormat,
            isAppLockEnabled = isAppLockEnabled,
            isLockOverlayActive = isLockOverlayActive,
            hasAppLockPin = hasAppLockPin,
            isBiometricEnabled = isBiometricEnabled,
            isScrambledPinKeypadEnabled = isScrambledPinKeypadEnabled,
            isBlurInRecentsEnabled = isBlurInRecentsEnabled,
            isScreenshotProtectionEnabled = isScreenshotProtectionEnabled,
            isDailyReminderEnabled = isDailyReminderEnabled,
            isBudgetLimitAlertsEnabled = isBudgetLimitAlertsEnabled,
            isMissedEntryReminderEnabled = isMissedEntryReminderEnabled,
            isGoalRemindersEnabled = isGoalRemindersEnabled,
            isLargeTransactionAlertsEnabled = isLargeTransactionAlertsEnabled,
            isWeeklySummaryEnabled = isWeeklySummaryEnabled,
            isBillRemindersEnabled = isBillRemindersEnabled,
            isFinancialInsightsEnabled = isFinancialInsightsEnabled,
            isCloudSecurityEnabled = isCloudSecurityEnabled,
            largeTransactionThresholdMinor = largeTransactionThresholdMinor,
            weeklySummaryTimeMillis = weeklySummaryTimeMillis,
            reminderMorningStartHour = reminderMorningStartHour,
            reminderMorningEndHour = reminderMorningEndHour,
            reminderEveningStartHour = reminderEveningStartHour,
            reminderEveningEndHour = reminderEveningEndHour,
            autoLockDurationMinutes = autoLockDurationMinutes,
            isAutoBackupEnabled = isAutoBackupEnabled,
            autoBackupFrequencyDays = autoBackupFrequencyDays,
            isCloudSyncEnabled = appSettings.isCloudSyncEnabled,
            userTier = userTier,
            onRouteChange = onRouteChange,
            onProfileOriginRouteChange = onProfileOriginRouteChange,
            onBottomBarVisibilityChange = onBottomBarVisibilityChange,
            onSelectedTransactionChange = onSelectedTransactionChange,
            onAddTransactionDraftAmountChange = onAddTransactionDraftAmountChange,
            onAddTransactionDraftNoteChange = onAddTransactionDraftNoteChange,
            onSaveTransaction = onSaveTransaction,
            onShowTransactionSaved = { savedConfirmation = it },
            onDeleteTransaction = onDeleteTransaction,
            onSwipeDeleteTransaction = onSwipeDeleteTransaction,
            onRestoreTransaction = onRestoreTransaction,
            onDuplicateTransaction = onDuplicateTransaction,
            onDeleteRecurring = onDeleteRecurring,
            onRecurringEnabledChange = onRecurringEnabledChange,
            onRecurringNotificationsEnabledChange = onRecurringNotificationsEnabledChange,
            onUpdateRecurringRule = onUpdateRecurringRule,
            onSaveRecurringPlan = onSaveRecurringPlan,
            onConvertRecurringToRegular = onConvertRecurringToRegular,
            onPayInstallments = onPayInstallments,
            onSkipInstallment = onSkipInstallment,
            onUndoInstallment = onUndoInstallment,
            onCreateCustomCategory = onCreateCustomCategory,
            onCreateCustomPaymentType = onCreateCustomPaymentType,
            onDeleteCustomCategory = onDeleteCustomCategory,
            onDeleteCustomPaymentType = onDeleteCustomPaymentType,
            onGoalsClick = onGoalsClick,
            onTransactionCardCustomizationSettingsChange = onTransactionCardCustomizationSettingsChange,
            onUserProfileChange = onUserProfileChange,
            onDailyReminderChange = onDailyReminderChange,
            onBudgetLimitAlertsChange = onBudgetLimitAlertsChange,
            onMissedEntryReminderChange = onMissedEntryReminderChange,
            onGoalRemindersChange = onGoalRemindersChange,
            onReminderWindowChange = onReminderWindowChange,
            onExpenseRemindersChange = onExpenseRemindersChange,
            onLargeTransactionAlertsChange = onLargeTransactionAlertsChange,
            onWeeklySummaryChange = onWeeklySummaryChange,
            onBillRemindersChange = onBillRemindersChange,
            onFinancialInsightsChange = onFinancialInsightsChange,
            onCloudSecurityChange = onCloudSecurityChange,
            onLargeTransactionThresholdChange = onLargeTransactionThresholdChange,
            onWeeklySummaryTimeChange = onWeeklySummaryTimeChange,
            onPremiumCardClick = onPremiumCardClick,
            onTestNotification = onTestNotification,
            onDatabaseBackupFileSelected = onDatabaseBackupFileSelected,
            onDatabaseRestoreFileSelected = onDatabaseRestoreFileSelected,
            onJsonExportFileSelected = onJsonExportFileSelected,
            onJsonImportFileSelected = onJsonImportFileSelected,
            onLegacyImportFileSelected = onLegacyImportFileSelected,
            onDeleteAllTransactionsClick = onDeleteAllTransactionsClick,
            onBiometricLockChange = onBiometricLockChange,
            onScrambledPinKeypadChange = onScrambledPinKeypadChange,
            onBlurInRecentsChange = onBlurInRecentsChange,
            onScreenshotProtectionChange = onScreenshotProtectionChange,
            onAutoLockDurationChange = onAutoLockDurationChange,
            onAppLockToggleChange = onAppLockToggleChange,
            onAutoBackupEnabledChange = onAutoBackupEnabledChange,
            onAutoBackupFrequencyChange = onAutoBackupFrequencyChange,
            onCloudSyncEnabledChange = onCloudSyncEnabledChange,
            onLinkAccountClick = onLinkAccountClick,
            onLogoutClick = onLogoutClick,
            onDirectSignOut = onDirectSignOut,
            onAdFreeAccessClick = onAdFreeAccessClick,
            onShowUpgradeSheet = onShowUpgradeSheet,
            onPrepareForExternalActivity = onPrepareForExternalActivity,
            onOpenUnifiedAdd = { addFabMenuExpanded = true },
            )
        }

        if (useNavigationRail) {
            AppNavigationRail(
                modifier = Modifier.align(Alignment.CenterStart),
                currentRoute = currentRoute,
                onItemClick = { route ->
                    onBottomBarVisibilityChange(false)
                    onRouteChange(route)
                },
                onAddClick = { addFabMenuExpanded = !addFabMenuExpanded },
                onAddLongClick = { addFabMenuExpanded = true },
                speedDialExpanded = false,
                onSpeedDialFile = { addFilePicker.launch(arrayOf("image/*", "application/pdf")) },
                onSpeedDialMic = {
                    addFabMenuExpanded = false
                    onQuickVoiceClick()
                },
                onSpeedDialWrite = {
                    addFabMenuExpanded = false
                    showAiExtractSheet = true
                },
                onSpeedDialManual = {
                    addFabMenuExpanded = false
                    onBottomBarVisibilityChange(false)
                    onRouteChange(AppRoute.AddTransaction)
                }
            )
        } else if (showFixedBottomNavBar) {
            // Floating capsule bottom bar with the Add FAB docked into its centre —
            // a single composable, so the destinations and the FAB can never drift
            // apart. Margins/insets are handled internally (12dp).
            // The FAB auto-hides while the visible tab's list scrolls and reappears
            // when the scroll settles (bound per screen via rememberBindAddFabToScroll).
            // Screens wider than Compact portrait use AppNavigationRail instead, which
            // carries the same centred Add action.
            AppBottomBar(
                modifier = Modifier.align(Alignment.BottomCenter),
                currentRoute = currentRoute,
                revealMotion = appSettings.bottomBarRevealMotion,
                hazeState = hazeState,
                onItemClick = { route ->
                    onBottomBarVisibilityChange(false)
                    onRouteChange(route)
                },
                onAddClick = { addFabMenuExpanded = !addFabMenuExpanded },
                onAddLongClick = { addFabMenuExpanded = true },
                speedDialExpanded = false,
                onSpeedDialFile = { addFilePicker.launch(arrayOf("image/*", "application/pdf")) },
                onSpeedDialMic = {
                    addFabMenuExpanded = false
                    onQuickVoiceClick()
                },
                onSpeedDialWrite = {
                    addFabMenuExpanded = false
                    showAiExtractSheet = true
                },
                onSpeedDialManual = {
                    addFabMenuExpanded = false
                    onBottomBarVisibilityChange(false)
                    onRouteChange(AppRoute.AddTransaction)
                }
            )
        }

        if (addUiPattern == AddTransactionUiPattern.UNIFIED_SMART_SHEET || unifiedRetryText != null || !unifiedPrefillText.isNullOrBlank()) {
            AddUnifiedSmartSheet(
                visible = addFabMenuExpanded,
                initialChat = unifiedRetryText ?: unifiedPrefillText.orEmpty(),
                autoParse = unifiedRetryText != null,
                onDismiss = {
                    addFabMenuExpanded = false
                    unifiedRetryText = null
                    onUnifiedPrefillConsumed()
                },
                onClassicForm = {
                    addFabMenuExpanded = false
                    onUnifiedPrefillConsumed()
                    onBottomBarVisibilityChange(false)
                    onRouteChange(AppRoute.AddTransaction)
                },
                onScan = {
                    addFabMenuExpanded = false
                    onUnifiedPrefillConsumed()
                    showReceiptAttachSheet = true
                },
                onChatParsed = { text, items, totalDetected, isPro ->
                    unifiedRetryText = null
                    onUnifiedPrefillConsumed()
                    aiReviewSourceText = text
                    aiReviewTotalDetected = totalDetected
                    aiReviewIsPro = isPro
                    if (items.isEmpty()) {
                        addFabMenuExpanded = false
                        onAddTransactionDraftNoteChange(text)
                        onBottomBarVisibilityChange(false)
                        onRouteChange(AppRoute.AddTransaction)
                    } else {
                        aiReviewItems.clear()
                        aiReviewItems.addAll(items)
                        showAiReviewSheet = true
                        addFabMenuExpanded = false
                    }
                },
                extractViewModel = aiExtractViewModel,
            )
        } else {
            AddQuickFloatingArc(
                visible = addFabMenuExpanded,
                onDismiss = { addFabMenuExpanded = false },
                onVoice = {
                    addFabMenuExpanded = false
                    onQuickVoiceClick()
                },
                onScan = {
                    addFabMenuExpanded = false
                    showReceiptAttachSheet = true
                },
                onChat = {
                    addFabMenuExpanded = false
                    showAiExtractSheet = true
                },
                onManual = {
                    addFabMenuExpanded = false
                    onBottomBarVisibilityChange(false)
                    onRouteChange(AppRoute.AddTransaction)
                },
            )
        }

        ReceiptAttachmentSheet(
            visible = showReceiptAttachSheet,
            onDismiss = { showReceiptAttachSheet = false },
            onPickFile = {
                addFilePicker.launch(
                    arrayOf(
                        "application/pdf",
                        "image/*",
                        "image/jpeg",
                        "image/png",
                        "image/webp",
                        "image/heic",
                        "image/heif",
                        "image/gif",
                    ),
                )
            },
            onCapturePhoto = {
                val photo = File(context.cacheDir, "receipt_capture_${System.currentTimeMillis()}.jpg")
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photo)
                pendingCameraUri = uri
                takePictureLauncher.launch(uri)
            },
            onSendUris = { uris ->
                val first = uris.firstOrNull() ?: return@ReceiptAttachmentSheet
                startDocumentParse(first)
            },
        )

        if (showAiExtractSheet) {
            AiTextExtractBottomSheet(
                onDismissRequest = { showAiExtractSheet = false },
                onExtract = { text, items ->
                    showAiExtractSheet = false
                    aiReviewSourceText = text
                    if (items.isEmpty()) {
                        onAddTransactionDraftNoteChange(text)
                        onBottomBarVisibilityChange(false)
                        onRouteChange(AppRoute.AddTransaction)
                    } else {
                        aiReviewItems.clear()
                        aiReviewItems.addAll(items)
                        showAiReviewSheet = true
                    }
                }
            )
        }
        savedConfirmation?.let { item ->
            TransactionSavedDialog(
                item = item,
                currencyId = selectedCurrencyId,
                onFinished = { savedConfirmation = null },
            )
        }
        if (showAiReviewSheet && aiReviewItems.isNotEmpty() && !aiReviewHiddenForPaywall) {
            val extraCount = (aiReviewTotalDetected - aiReviewItems.size).coerceAtLeast(0)
            AiParseReviewSheet(
                items = aiReviewItems.toList(),
                currencyId = selectedCurrencyId,
                funds = reviewFunds,
                tags = reviewTags,
                isPro = aiReviewIsPro || userTier == com.mknlabs.expensetracker.models.UserTier.PREMIUM,
                extraDetectedCount = extraCount,
                onUpgradePro = {
                    aiReviewHiddenForPaywall = true
                    onRouteChange(AppRoute.Paywall)
                },
                onDismissRequest = {
                    showAiReviewSheet = false
                    aiReviewItems.clear()
                },
                onAdd = { item ->
                    aiExtractViewModel.rememberOcrSaved(pendingOcrFingerprint)
                    val occurredAt = item.createdAt ?: System.currentTimeMillis()
                    val now = System.currentTimeMillis()
                    val catId = if (item.categoryId > 0) item.categoryId else reviewCategoryId(item).let { if (it > 0) it else 20 }
                    val paymentId = if (item.paymentTypeId > 0) item.paymentTypeId else reviewPaymentId(item).let { if (it > 0) it else DEFAULT_PAYMENT_TYPE_ID }
                    onSaveTransaction(
                        Transaction(
                            id = "",
                            note = item.note,
                            createdAt = occurredAt,
                            amountMinor = item.amountMinor,
                            transactionTypeId = item.typeId,
                            paymentTypeId = paymentId,
                            categoryId = catId,
                            contentHash = null,
                            syncState = SyncState.PENDING_UPLOAD,
                            isDeleted = false,
                            updatedAt = now,
                            sourceRecurringRuleId = null,
                            fundId = item.fundId,
                        ),
                        null,
                        null,
                        false,
                        item.tagIds,
                        null,
                    )
                    aiReviewItems.removeAll { it.id == item.id }
                    if (aiReviewItems.isEmpty()) {
                        showAiReviewSheet = false
                    }
                },
                onAddAll = { allDrafts ->
                    aiExtractViewModel.rememberOcrSaved(pendingOcrFingerprint)
                    val now = System.currentTimeMillis()
                    val toSave = allDrafts.map { item ->
                        val occurredAt = item.createdAt ?: now
                        val catId = if (item.categoryId > 0) item.categoryId else reviewCategoryId(item).let { if (it > 0) it else 20 }
                        val paymentId = if (item.paymentTypeId > 0) item.paymentTypeId else reviewPaymentId(item).let { if (it > 0) it else DEFAULT_PAYMENT_TYPE_ID }
                        Transaction(
                            id = "",
                            note = item.note,
                            createdAt = occurredAt,
                            amountMinor = item.amountMinor,
                            transactionTypeId = item.typeId,
                            paymentTypeId = paymentId,
                            categoryId = catId,
                            contentHash = null,
                            syncState = SyncState.PENDING_UPLOAD,
                            isDeleted = false,
                            updatedAt = now,
                            sourceRecurringRuleId = null,
                            fundId = item.fundId,
                        ) to item.tagIds
                    }
                    if (onSaveTransactions != null) {
                        onSaveTransactions(toSave)
                    } else {
                        toSave.forEach { (tx, tags) ->
                            onSaveTransaction(tx, null, null, false, tags, null)
                        }
                    }
                    aiReviewItems.clear()
                    showAiReviewSheet = false
                },
                onRetry = {
                    val uri = documentParseUri
                    val text = documentParseText?.takeIf { it.isNotBlank() } ?: aiReviewSourceText
                    if (uri != null) {
                        showAiReviewSheet = false
                        scanStatusRes = null
                        documentParseBusy = true
                        aiExtractViewModel.parseFromDocument(uri) { applyIncomingDocumentOutcome(it) }
                    } else if (text.isNotBlank()) {
                        showAiReviewSheet = false
                        unifiedRetryText = text
                        addFabMenuExpanded = true
                    }
                },
            )
        }
    }
    }
}

@Composable
private fun BoxScope.PreloadSecondaryScreenData(
    transactions: List<Transaction>,
    categories: List<CategoryType>,
    recurringRules: List<RecurringTransactionRule>,
    selectedCurrencyId: Int,
    amountFormatPreferences: AmountFormatPreferences,
    selectedDateFormatPattern: String,
    selectedTimeFormat: String,
    transactionCount: Int,
    isAdsEnabled: Boolean,
    autoLockDurationMinutes: Int,
    userProfile: UserProfile,
    transactionCardCustomizationSettings: TransactionCardCustomizationSettings,
    paymentMethods: List<PaymentType>,
    isCloudSyncEnabled: Boolean,
    userTier: com.mknlabs.expensetracker.models.UserTier
) {
    val homeViewModel: HomeViewModel = hiltViewModel()
    val transactionsViewModel: TransactionsViewModel = hiltViewModel()
    val analyticsViewModel: AnalyticsViewModel = hiltViewModel()
    val budgetViewModel: BudgetAndRecurringViewModel = hiltViewModel()
    val calendarViewModel: CalendarViewModel = hiltViewModel()
    val settingsViewModel: SettingsViewModel = hiltViewModel()

    LaunchedEffect(
        userProfile,
        transactions,
        categories,
        recurringRules,
        selectedCurrencyId,
        amountFormatPreferences,
        selectedDateFormatPattern,
        selectedTimeFormat,
        transactionCount,
        isAdsEnabled,
        autoLockDurationMinutes,
        transactionCardCustomizationSettings,
        paymentMethods,
        isCloudSyncEnabled,
        userTier
    ) {
        homeViewModel.updateInputs(
            userProfile = userProfile,
            userTier = userTier,
            currencyId = selectedCurrencyId,
            amountFormatPreferences = amountFormatPreferences,
            dateFormatPattern = selectedDateFormatPattern,
            timeFormat = selectedTimeFormat,
            categories = categories,
            customizationSettings = transactionCardCustomizationSettings
        )
        analyticsViewModel.updateInputs(
            transactions,
            categories,
            paymentMethods,
            selectedCurrencyId,
            amountFormatPreferences
        )
        budgetViewModel.updateInputs(
            transactions,
            categories,
            selectedCurrencyId,
            amountFormatPreferences,
            recurringRules
        )
        calendarViewModel.updateInputs(
            transactions,
            categories,
            selectedCurrencyId,
            amountFormatPreferences,
            selectedDateFormatPattern,
            selectedTimeFormat,
            transactionCardCustomizationSettings
        )
        transactionsViewModel.updateInputs(
            categories = categories,
            paymentMethods = paymentMethods,
            currencyId = selectedCurrencyId,
            amountFormatPreferences = amountFormatPreferences,
            dateFormatPattern = selectedDateFormatPattern,
            timeFormat = selectedTimeFormat,
            customizationSettings = transactionCardCustomizationSettings
        )
        settingsViewModel.updateInputs(transactionCount, isAdsEnabled, userTier, isCloudSyncEnabled)
    }
}
