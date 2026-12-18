package com.mknlabs.expensetracker.core.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mknlabs.expensetracker.domain.repository.AuthRepository
import com.mknlabs.expensetracker.domain.repository.CategoryRepository
import com.mknlabs.expensetracker.domain.repository.DataManagementRepository
import com.mknlabs.expensetracker.domain.repository.JsonExportResult
import com.mknlabs.expensetracker.domain.repository.JsonImportResult
import com.mknlabs.expensetracker.domain.repository.LegacyImportRepository
import com.mknlabs.expensetracker.domain.repository.LegacyImportResult
import com.mknlabs.expensetracker.domain.repository.PaymentMethodRepository
import com.mknlabs.expensetracker.domain.repository.RecurringRuleRepository
import com.mknlabs.expensetracker.domain.repository.SecurityRepository
import com.mknlabs.expensetracker.domain.repository.TransactionRepository
import com.mknlabs.expensetracker.domain.repository.FavoriteTransactionRepository
import com.mknlabs.expensetracker.domain.repository.MonetizationRepository
import com.mknlabs.expensetracker.models.CategoryType
import com.mknlabs.expensetracker.models.FavoriteTransaction
import com.mknlabs.expensetracker.models.InstallmentOccurrence
import com.mknlabs.expensetracker.models.PaymentType
import com.mknlabs.expensetracker.models.RecurringFrequency
import com.mknlabs.expensetracker.models.RecurringPlanEdit
import com.mknlabs.expensetracker.models.RecurringTransactionDraft
import com.mknlabs.expensetracker.models.RecurringTransactionRule
import com.mknlabs.expensetracker.models.Transaction
import com.mknlabs.expensetracker.utils.RecurringScheduleCalculator
import com.mknlabs.expensetracker.monetization.ProExpiryAction
import com.mknlabs.expensetracker.monetization.ProExpiryResolver
import com.mknlabs.expensetracker.data.local.AppSettingsDataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import android.util.Log
import java.util.Calendar
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.math.min

sealed class MainUiEvent {
    object TransactionOperationCompleted : MainUiEvent()

    /** Installments genuinely settled by the ledger sheet, for the confirmation toast. */
    data class InstallmentsPaid(val count: Int) : MainUiEvent()
    data class ShowAdExpiryWarning(val minutesRemaining: Int) : MainUiEvent()
}

data class MainDataUiState(
    val transactions: List<Transaction> = emptyList(),
    val transactionCount: Int = 0,
    val recurringRules: List<RecurringTransactionRule> = emptyList(),
    val categories: List<CategoryType> = emptyList(),
    val paymentMethods: List<PaymentType> = emptyList(),
    val customCategories: List<CategoryType> = emptyList(),
    val customPaymentMethods: List<PaymentType> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val paymentMethodRepository: PaymentMethodRepository,
    private val recurringRuleRepository: RecurringRuleRepository,
    private val dataManagementRepository: DataManagementRepository,
    private val legacyImportRepository: LegacyImportRepository,
    private val securityRepository: SecurityRepository,
    private val authRepository: AuthRepository,
    private val monetizationRepository: MonetizationRepository,
    private val configurationRepository: com.mknlabs.expensetracker.domain.repository.ConfigurationRepository,
    private val checkBudgetUseCase: com.mknlabs.expensetracker.domain.usecase.CheckBudgetUseCase,
    private val favoriteTransactionRepository: FavoriteTransactionRepository,
    private val tagRepository: com.mknlabs.expensetracker.domain.repository.TagRepository,
    private val attachSmsDetectionToTransaction: com.mknlabs.expensetracker.feature.smsinbox.domain.usecase.AttachSmsDetectionToTransactionUseCase,
    private val syncRepository: com.mknlabs.expensetracker.domain.repository.SyncRepository,
    private val database: com.mknlabs.expensetracker.data.local.room.ExpenseTrackerDatabase
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainDataUiState())
    val uiState: StateFlow<MainDataUiState> = _uiState.asStateFlow()
    
    val favorites: StateFlow<List<FavoriteTransaction>> = favoriteTransactionRepository.getAllFavorites()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _uiEvent = MutableSharedFlow<MainUiEvent>()
    val uiEvent: SharedFlow<MainUiEvent> = _uiEvent.asSharedFlow()
    private val transactionSaveInFlight = AtomicBoolean(false)

    val currentUser = authRepository.currentUser
    
    private val observeTransactions = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            combine(
                observeTransactions.flatMapLatest { shouldObserve ->
                    if (shouldObserve) {
                        transactionRepository.observeActiveTransactions()
                    } else {
                        flowOf(_uiState.value.transactions)
                    }
                },
                transactionRepository.observeActiveTransactionCount(),
                recurringRuleRepository.observeActiveRecurringRules(),
                categoryRepository.observeAllCategories(),
                paymentMethodRepository.observeAllPaymentMethods()
            ) { transactions, transactionCount, recurringRules, categories, paymentMethods ->
                MainDataUiState(
                    transactions = transactions,
                    transactionCount = transactionCount,
                    recurringRules = recurringRules,
                    categories = categories,
                    paymentMethods = paymentMethods,
                    customCategories = categories.filter { !it.isSystem },
                    customPaymentMethods = paymentMethods.filter { !it.isSystem }
                )
            }.collect { state ->
                _uiState.value = state
            }
        }

        // Monitor Ad Expiry for 15-minute warning and Snap-Back
        viewModelScope.launch {
            monetizationRepository.globalAdAccessExpiry.collectLatest { expiry ->
                android.util.Log.d("MainVM", "Monitoring new Expiry: $expiry")
                if (expiry <= System.currentTimeMillis()) {
                    return@collectLatest
                }

                var hasShownWarning = false
                // Scale the warning to the pass length (Remote Config). A flat 15 minutes
                // would fire the moment a pass shorter than that is granted, and
                // `hasShownWarning` would then suppress any later reminder.
                val warningAtMinutes =
                    (configurationRepository.adPassDurationMinutes.value / 2).coerceIn(1, 15)

                while (true) {
                    val remainingMillis = expiry - System.currentTimeMillis()
                    val minutes = (remainingMillis / 1000) / 60
                    
                    // 1. Snap-Back Logic (Timer hit 0)
                    if (remainingMillis <= 0) {
                        android.util.Log.d("MainVM", "Timer Expired. Triggering Snap-Back.")
                        val settings = AppSettingsDataStore.getAppSettingsFlow(appContext).first()
                        val currentTimeout = settings.appLockTimeoutMinutes
                        if (currentTimeout in listOf(5, 10, 15)) {
                            AppSettingsDataStore.updateAppSettings(appContext) { it.copy(appLockTimeoutMinutes = 1) }
                            com.mknlabs.expensetracker.data.local.AppLockPreferences.setAutoLockDurationMinutes(appContext, 1)
                        }
                        break
                    }
                    
                    // 2. Expiry Warning Logic
                    if (minutes <= warningAtMinutes && !hasShownWarning) {
                        android.util.Log.d("MainVM", "Emitting ShowAdExpiryWarning event.")
                        _uiEvent.emit(MainUiEvent.ShowAdExpiryWarning(minutes.toInt().coerceAtLeast(1)))
                        hasShownWarning = true
                    }

                    delay(1000)
                }
            }
        }

        // Monitor Premium/Pro Expiry to perform automatic local downgrade.
        //
        // The third input is the *resolved* tier rather than another raw field, because the
        // resolved tier already accounts for a live store entitlement. Deciding from the raw
        // fields alone downgraded a paying subscriber to FREE the moment an old ProPass
        // expiry passed: the subscription was still live, yet both local mirrors were
        // rewritten to FREE and pushed to Firestore. A subscription always outranks a ProPass.
        viewModelScope.launch {
            combine(
                com.mknlabs.expensetracker.data.local.UserProfileDataStore.getUserProfileFlow(appContext),
                AppSettingsDataStore.getAppSettingsFlow(appContext),
                monetizationRepository.userTier
            ) { profile, settings, resolvedTier ->
                Triple(profile, settings, resolvedTier)
            }.collectLatest { (profile, settings, resolvedTier) ->
                val now = System.currentTimeMillis()
                // What to do is decided by a pure function, so every branch — a grant still
                // running, a lapsed grant with nothing else granting Pro, a permanent grant,
                // and a subscriber whose old pass has lapsed — is unit-tested rather than
                // inferred from the shape of this collector.
                when (
                    val action = ProExpiryResolver.action(
                        accountTier = profile.accountTier,
                        proExpiryTimestamp = profile.proExpiryTimestamp,
                        resolvedTier = resolvedTier,
                        now = now
                    )
                ) {
                    ProExpiryAction.None -> Unit

                    ProExpiryAction.Downgrade -> downgradeToFree(now)

                    is ProExpiryAction.Hold -> {
                        if (settings.userTier != com.mknlabs.expensetracker.models.UserTier.PREMIUM) {
                            AppSettingsDataStore.updateUserTier(appContext, com.mknlabs.expensetracker.models.UserTier.PREMIUM)
                        }
                        // Wake up when the grant ends rather than trusting this snapshot, so
                        // a session left open across the expiry still lands on downgrade.
                        val delayMillis = action.expiryMillis - now
                        if (delayMillis > 0) {
                            android.util.Log.d("MainVM", "Scheduling expiry recheck in ${delayMillis / 1000} seconds")
                            delay(delayMillis + 1000) // add 1 second padding

                            val currentProfile = com.mknlabs.expensetracker.data.local.UserProfileDataStore.getUserProfileFlow(appContext).first()
                            val currentNow = System.currentTimeMillis()
                            // Re-decided by the same rule, with the tier re-read rather than
                            // reused: this branch can be asleep for the length of the grant,
                            // and a subscription bought in the meantime must win.
                            val recheck = ProExpiryResolver.action(
                                accountTier = currentProfile.accountTier,
                                proExpiryTimestamp = currentProfile.proExpiryTimestamp,
                                resolvedTier = monetizationRepository.userTier.first(),
                                now = currentNow
                            )
                            if (recheck == ProExpiryAction.Downgrade) {
                                downgradeToFree(currentNow)
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Clears every local Pro mirror and pushes the downgrade to Firestore.
     *
     * Every call site checks the *resolved* tier first, so this can only ever describe a user
     * with no store entitlement. What it writes is a mirror of the store's verdict, never a
     * replacement for it — the entitlement keeps winning even if this runs at a bad moment.
     */
    private suspend fun downgradeToFree(now: Long) {
        android.util.Log.d("MainVM", "Pro expired with no live store entitlement. Downgrading user locally.")
        // 1. Downgrade locally in AppSettings
        AppSettingsDataStore.updateAppSettings(appContext) { current ->
            current.copy(
                userTier = com.mknlabs.expensetracker.models.UserTier.FREE,
                transactionCardShowPaymentMethod = false
            )
        }
        // 2. Downgrade locally in UserProfile
        com.mknlabs.expensetracker.data.local.UserProfileDataStore.updateUserProfile(appContext) { currentProfile ->
            currentProfile.copy(
                accountTier = "FREE",
                updatedAtMillis = now
            )
        }
        // 3. Trigger a sync worker to push this downgraded status to Firestore
        com.mknlabs.expensetracker.workers.SyncWorker.startImmediate(appContext)
    }

    fun setTransactionObservationEnabled(enabled: Boolean) {
        observeTransactions.value = enabled
    }

    /**
     * Maps a transaction to its favorite template. The display title prefers the
     * note (merchant/description) and falls back to the category name, then the
     * category id — so a blank-note favorite is still recognizable in the
     * carousel.
     *
     * [FavoriteTransaction.transactionId] links the favorite to the source
     * transaction — the unique index on it dedupes re-favoriting. A blank id is
     * stored as null so unsaved/legacy favorites never collide with real ones
     * (SQLite unique indexes treat NULLs as distinct).
     */
    private fun toFavorite(transaction: Transaction): FavoriteTransaction {
        val categoryName = _uiState.value.categories
            .firstOrNull { it.id == transaction.categoryId }
            ?.name.orEmpty()
        val title = transaction.note.trim()
            .ifBlank { categoryName.ifBlank { transaction.categoryId.toString() } }
        return FavoriteTransaction(
            title = title,
            amountMinor = transaction.amountMinor,
            transactionTypeId = transaction.transactionTypeId,
            categoryId = transaction.categoryId,
            paymentTypeId = transaction.paymentTypeId,
            note = transaction.note,
            transactionId = transaction.id.takeIf { it.isNotBlank() },
            isPinned = true,
            createdAt = System.currentTimeMillis()
        )
    }

    fun removeFavorite(id: String) {
        viewModelScope.launch {
            favoriteTransactionRepository.removeFavoriteById(id)
        }
    }

    /**
     * Saves a transaction and, when it came from the SMS inbox, files the detection
     * against it.
     *
     * [smsDetectionId] is stamped inside this same coroutine, after the insert, because
     * `detected_sms_notifications.linked_transaction_id` is a foreign key: stamping
     * before the parent row exists is a constraint violation, and stamping from a
     * separate coroutine is a race with this one.
     *
     * Returns `false` when a save was already running and this one was dropped, so the
     * caller cannot report a write that never happened.
     */
    fun saveTransaction(
        transaction: Transaction,
        recurringDraft: RecurringTransactionDraft?,
        existingRule: RecurringTransactionRule?,
        isFavorite: Boolean,
        tagIds: List<String> = emptyList(),
        smsDetectionId: String? = null
    ): Boolean {
        if (!transactionSaveInFlight.compareAndSet(false, true)) return false
        viewModelScope.launch {
            try {
            val toPersist = if (transaction.id.isBlank()) {
                transaction.copy(id = UUID.randomUUID().toString())
            } else {
                transaction
            }
            val savedTransaction = transactionRepository.upsertTransaction(toPersist)
            // Stamped here, not by the screen: the row it points at only exists once the
            // insert above returned, and the stamp must not be a separate coroutine racing
            // this one. A stamp that still fails is logged and dropped — the transaction
            // the user saved is the real intent and must never be rolled back for it.
            if (smsDetectionId != null) {
                runCatching {
                    attachSmsDetectionToTransaction(smsDetectionId, savedTransaction.id)
                }.onFailure { error ->
                    Log.w("MainViewModel", "SMS detection $smsDetectionId not stamped", error)
                }
            }
            // Tags are written after the transaction exists, because the link table keys
            // on the transaction's id — which the repository may have just minted. The
            // repository reconciles the whole set in one database transaction, so an
            // edit that removes a tag and adds another cannot leave a half-applied set.
            tagRepository.setTransactionTags(savedTransaction.id, tagIds)
            // The Add Transaction star is applied only here, once Add/Update was
            // pressed, so backing out of that screen leaves the favorites alone.
            // This coroutine runs to the end before the screen is told the save
            // finished, which keeps the write clear of that screen being cleared.
            if (isFavorite) {
                favoriteTransactionRepository.saveFavorite(toFavorite(savedTransaction))
            } else {
                favoriteTransactionRepository.removeFavoriteByTransactionId(savedTransaction.id)
            }
            when {
                recurringDraft != null -> {
                    val initialNextRun = calculateInitialNextRun(
                        savedTransaction.createdAt,
                        recurringDraft.frequency
                    )
                    val rule = if (existingRule == null) {
                        recurringRuleRepository.upsertRule(
                            RecurringTransactionRule(
                                id = "",
                                transactionId = savedTransaction.id,
                                frequency = recurringDraft.frequency,
                                repeatCount = recurringDraft.repeatCount,
                                isEnabled = true,
                                remainingCount = recurringDraft.repeatCount - 1, // First one is already saved
                                anchorAt = savedTransaction.createdAt,
                                nextRunAt = initialNextRun,
                                lastRunAt = savedTransaction.createdAt,
                                createdAt = System.currentTimeMillis(),
                                updatedAt = System.currentTimeMillis(),
                                syncState = savedTransaction.syncState,
                                isDeleted = false
                            )
                        )
                    } else {
                        // copy() rather than a fresh rule: everything this screen
                        // does not edit has to survive the save — the EMI plan
                        // terms, the per-rule notification mute, the fired-alert
                        // marker. Re-saving the template must never downgrade a
                        // loan to REGULAR.
                        recurringRuleRepository.upsertRule(
                            existingRule.copy(
                                transactionId = savedTransaction.id,
                                frequency = recurringDraft.frequency,
                                repeatCount = recurringDraft.repeatCount,
                                // An EMI rule's remaining count and next run come
                                // from its slot ledger, re-derived below — never
                                // from the repeat count.
                                remainingCount = if (existingRule.isInstallment) {
                                    existingRule.remainingCount
                                } else {
                                    // Keep the occurrences that already ran: an edit
                                    // only changes the total, never resets progress.
                                    val done = existingRule.repeatCount -
                                        RecurringScheduleCalculator.remainingOccurrences(
                                            repeatCount = existingRule.repeatCount,
                                            anchorAt = existingRule.anchorAt,
                                            nextRunAt = existingRule.nextRunAt,
                                            frequency = existingRule.frequency
                                        )
                                    (recurringDraft.repeatCount - done).coerceAtLeast(0)
                                },
                                lastRunAt = existingRule.lastRunAt ?: savedTransaction.createdAt,
                                updatedAt = System.currentTimeMillis(),
                                isDeleted = false
                            )
                        )
                    }

                    when {
                        // An EMI draft (Add Transaction) materializes the plan on
                        // the rule just created (deterministic slots, idempotent),
                        // then adopts the transaction the user just saved as
                        // installment #1: the plan's first due date defaults to that
                        // transaction's date, so without this the worker's due
                        // reconciliation would immediately pay the same installment a
                        // second time with a transaction of its own.
                        recurringDraft.plan != null -> recurringDraft.plan.let { plan ->
                            val converted = recurringRuleRepository.convertToInstallment(
                                ruleId = rule.id,
                                totalAmountMinor = plan.totalAmountMinor,
                                installmentAmountMinor = plan.installmentAmountMinor,
                                totalInstallments = plan.totalInstallments,
                                firstDueAt = plan.firstDueAt
                            )
                            if (converted != null) {
                                recurringRuleRepository.settleOccurrenceWithTransaction(
                                    occurrenceId = InstallmentOccurrence.idFor(converted.id, 1),
                                    transactionId = savedTransaction.id,
                                    paidAt = savedTransaction.createdAt
                                )
                            }
                        }

                        // Re-timing an existing loan: rebuild the slots from the
                        // retained terms so the ledger matches the new frequency
                        // instead of silently disagreeing with the rule. Paid and
                        // skipped slots are revived by their deterministic ids,
                        // so only the pending dates move.
                        rule.isInstallment && existingRule != null &&
                            (rule.frequency != existingRule.frequency ||
                                rule.repeatCount != existingRule.repeatCount) -> {
                            val perInstallment = rule.installmentAmountMinor
                            // First due date lives on the slots, not the rule: the
                            // earliest one keeps the plan's start where it was.
                            val firstDueAt = recurringRuleRepository.getOccurrences(rule.id)
                                .minOfOrNull { it.dueAt }
                            if (perInstallment != null && firstDueAt != null && rule.repeatCount > 0) {
                                recurringRuleRepository.convertToInstallment(
                                    ruleId = rule.id,
                                    // The editor's invariant is total = per × count,
                                    // so a changed count re-derives the total rather
                                    // than keeping a now-inconsistent one.
                                    totalAmountMinor = perInstallment * rule.repeatCount,
                                    installmentAmountMinor = perInstallment,
                                    totalInstallments = rule.repeatCount,
                                    firstDueAt = firstDueAt
                                )
                            }
                        }
                    }
                }

                existingRule != null -> recurringRuleRepository.deleteRule(existingRule.id)
            }
            // Everything the user is about to see is now committed: the transaction,
            // its tags and its star. Tell the screen the save landed here, so Add/Update
            // returns immediately instead of waiting on the notification and scheduling
            // work below -- the budget alert and the recurring run are background
            // concerns that no part of this screen renders.
            _uiEvent.emit(MainUiEvent.TransactionOperationCompleted)

            // Check budget and notify if needed
            checkBudgetUseCase(savedTransaction)
            // Large-expense heads-up (spec category 3, Free tier) now fires inside
            // TransactionRepository.upsertTransaction so SMS imports and recurring
            // auto-adds get it too — no double-fire here.

            // If a recurring rule was added/updated, trigger immediate processing
            if (recurringDraft != null) {
                com.mknlabs.expensetracker.workers.RecurringTransactionWorker.enqueueImmediate(appContext)
            }
            } catch (t: Throwable) {
                Log.e("MainViewModel", "saveTransaction failed", t)
            } finally {
                transactionSaveInFlight.set(false)
            }
        }
        return true
    }

    fun saveTransactions(items: List<Pair<Transaction, List<String>>>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            try {
                items.forEach { (transaction, tagIds) ->
                    val toPersist = if (transaction.id.isBlank()) {
                        transaction.copy(id = UUID.randomUUID().toString())
                    } else {
                        transaction
                    }
                    val savedTransaction = transactionRepository.upsertTransaction(toPersist)
                    if (tagIds.isNotEmpty()) {
                        tagRepository.setTransactionTags(savedTransaction.id, tagIds)
                    }
                    checkBudgetUseCase(savedTransaction)
                }
                _uiEvent.emit(MainUiEvent.TransactionOperationCompleted)
            } catch (t: Throwable) {
                Log.e("MainViewModel", "saveTransactions failed", t)
            }
        }
    }

    fun deleteTransaction(transactionId: String) {
        viewModelScope.launch {
            transactionRepository.softDeleteTransaction(transactionId)
            recurringRuleRepository.getActiveByTransactionId(transactionId)?.let { rule ->
                recurringRuleRepository.deleteRule(rule.id)
            }
            _uiEvent.emit(MainUiEvent.TransactionOperationCompleted)
        }
    }

    /**
     * Replicates [source] as a brand-new transaction: every field is copied
     * except the identity/timestamp ones — the repository assigns a fresh id,
     * the date/time becomes "now", and the recurring link is dropped so the
     * copy is a standalone one-time transaction. Callers must gate this on the
     * source not being part of a recurring series.
     *
     * @param onDuplicated Invoked once the copy has been persisted, with the
     *   created transaction (carrying its fresh id) — lets the UI offer an
     *   Undo action that can soft-delete exactly that copy.
     */
    fun duplicateTransaction(
        source: Transaction,
        onDuplicated: (Transaction) -> Unit = {}
    ) {
        viewModelScope.launch {
            // Recurring transactions (the main one or auto-created instances) are
            // never duplicated. The UI gates this, but guard here as a backstop.
            if (source.sourceRecurringRuleId != null) return@launch
            val now = System.currentTimeMillis()
            val created = transactionRepository.upsertTransaction(
                source.copy(
                    id = "",
                    createdAt = now,
                    updatedAt = now,
                    isDeleted = false,
                    sourceRecurringRuleId = null
                )
            )
            _uiEvent.emit(MainUiEvent.TransactionOperationCompleted)
            onDuplicated(created)
        }
    }

    /**
     * Brings a soft-deleted transaction back (Undo for swipe-to-delete): the
     * transaction is re-upserted with [Transaction.isDeleted] = false, and if it
     * was a recurring template ([rule] captured before the delete), the rule is
     * restored as well. The repository re-assigns a pending-upload sync state.
     */
    fun restoreTransaction(
        transaction: Transaction,
        rule: RecurringTransactionRule?
    ) {
        viewModelScope.launch {
            transactionRepository.upsertTransaction(
                transaction.copy(
                    isDeleted = false,
                    updatedAt = System.currentTimeMillis()
                )
            )
            rule?.let {
                recurringRuleRepository.upsertRule(
                    it.copy(
                        isDeleted = false,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun deleteAllTransactions(
        onComplete: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val user = authRepository.currentUser.value
                val isSignedInAccount = user != null && !user.isAnonymous
                if (isSignedInAccount) {
                    syncRepository.deleteAllCloudDataForCurrentUser().getOrThrow()
                    authRepository.deleteAccount().getOrThrow()
                }

                withContext(Dispatchers.IO) {
                    database.clearAllTables()
                    com.mknlabs.expensetracker.data.local.room.ExpenseTrackerDatabaseInitializer.initialize(database)
                }

                com.mknlabs.expensetracker.data.local.AppSettingsDataStore.clearAll(appContext)
                com.mknlabs.expensetracker.data.local.UserProfileDataStore.clearAll(appContext)
                com.mknlabs.expensetracker.data.local.AppLockPreferences.clearAll(appContext)

                _uiState.update {
                    it.copy(
                        transactions = emptyList(),
                        transactionCount = 0,
                        recurringRules = emptyList()
                    )
                }
                onComplete()
            } catch (throwable: Throwable) {
                onError(throwable)
            }
        }
    }

    fun deleteRecurring(ruleId: String) {
        viewModelScope.launch {
            recurringRuleRepository.deleteRule(ruleId)
        }
    }

    fun setRecurringEnabled(ruleId: String, enabled: Boolean) {
        viewModelScope.launch {
            recurringRuleRepository.setEnabled(ruleId, enabled)
        }
    }

    fun setRecurringNotificationsEnabled(ruleId: String, enabled: Boolean) {
        viewModelScope.launch {
            recurringRuleRepository.setNotificationsEnabled(ruleId, enabled)
        }
    }

    fun updateRecurringRule(
        ruleId: String,
        frequency: RecurringFrequency,
        totalInstallments: Int
    ) {
        viewModelScope.launch {
            val existingRule = _uiState.value.recurringRules.find { it.id == ruleId } ?: return@launch
            recurringRuleRepository.upsertRule(
                existingRule.copy(
                    frequency = frequency,
                    repeatCount = totalInstallments,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    /**
     * Save (or re-save) an EMI plan on an existing rule. The rule's schedule is
     * updated first because slot materialization reads the rule's frequency —
     * convertToInstallment then (re)builds the occurrence list from the plan
     * terms, reviving slots of a previously converted plan with paid state intact.
     */
    fun saveRecurringPlan(
        ruleId: String,
        frequency: RecurringFrequency,
        plan: RecurringPlanEdit
    ) {
        viewModelScope.launch {
            val existingRule = _uiState.value.recurringRules.find { it.id == ruleId } ?: return@launch
            recurringRuleRepository.upsertRule(
                existingRule.copy(
                    frequency = frequency,
                    repeatCount = plan.totalInstallments
                )
            )
            recurringRuleRepository.convertToInstallment(
                ruleId = ruleId,
                totalAmountMinor = plan.totalAmountMinor,
                installmentAmountMinor = plan.installmentAmountMinor,
                totalInstallments = plan.totalInstallments,
                firstDueAt = plan.firstDueAt
            )
            // Reconcile immediately so an already-due first installment does not
            // wait for the next heartbeat.
            com.mknlabs.expensetracker.workers.RecurringTransactionWorker.enqueueImmediate(appContext)
        }
    }

    /** Hide an EMI plan (soft-delete the schedule, keep terms — fully reversible). */
    fun convertRecurringToRegular(ruleId: String) {
        viewModelScope.launch {
            recurringRuleRepository.convertToRegular(ruleId)
        }
    }

    // ── Installment (EMI) ledger actions ────────────────────────────────────

    /**
     * Settle the installments selected in the ledger sheet. Every slot goes
     * through the repository, which is idempotent per slot — one already settled
     * by the worker (or by a second tap) is skipped rather than double-paid, and
     * only genuinely new payments are reported for the toast.
     */
    fun payInstallments(occurrenceIds: List<String>) {
        if (occurrenceIds.isEmpty()) return
        viewModelScope.launch {
            val paid = recurringRuleRepository.payInstallments(
                occurrenceIds = occurrenceIds,
                paidAt = System.currentTimeMillis()
            )
            if (paid > 0) {
                _uiEvent.emit(MainUiEvent.InstallmentsPaid(paid))
            }
        }
    }

    /** Waive a pending installment for this cycle: no transaction, amount stays owed. */
    fun skipInstallment(occurrenceId: String) {
        viewModelScope.launch {
            recurringRuleRepository.skipInstallment(occurrenceId)
        }
    }

    /** Return a settled installment to pending — undoing a payment withdraws its transaction. */
    fun undoInstallment(occurrenceId: String) {
        viewModelScope.launch {
            recurringRuleRepository.undoInstallment(occurrenceId)
        }
    }

    fun createCustomCategory(
        name: String,
        iconKey: String,
        transactionTypeId: Int,
        colorHex: String? = null
    ) {
        viewModelScope.launch {
            categoryRepository.createCustomCategory(
                name = name,
                iconKey = iconKey,
                transactionTypeId = transactionTypeId,
                colorHex = colorHex
            )
        }
    }

    fun createCustomPaymentMethod(
        name: String,
        iconKey: String,
        colorHex: String? = null
    ) {
        viewModelScope.launch {
            paymentMethodRepository.createCustomPaymentMethod(
                name = name,
                iconKey = iconKey,
                colorHex = colorHex
            )
        }
    }

    fun deleteCustomCategory(categoryId: Int) {
        viewModelScope.launch {
            categoryRepository.deleteCustomCategory(categoryId)
        }
    }

    fun deleteCustomPaymentMethod(paymentMethodId: Int) {
        viewModelScope.launch {
            paymentMethodRepository.deleteCustomPaymentMethod(paymentMethodId)
        }
    }

    fun disableAppLock() {
        viewModelScope.launch {
            securityRepository.disableLock()
        }
    }

    fun importLegacyBackup(
        uri: Uri,
        onComplete: (LegacyImportResult) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    legacyImportRepository.importBackup(uri)
                }
                onComplete(result)
            } catch (throwable: Throwable) {
                onError(throwable)
            }
        }
    }

    fun backupDatabase(
        uri: Uri,
        onComplete: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    dataManagementRepository.backupDatabase(uri)
                }
                onComplete()
            } catch (throwable: Throwable) {
                onError(throwable)
            }
        }
    }

    fun restoreDatabase(
        uri: Uri,
        onComplete: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    dataManagementRepository.restoreDatabase(uri)
                }
                onComplete()
            } catch (throwable: Throwable) {
                onError(throwable)
            }
        }
    }

    fun exportJson(
        uri: Uri,
        onComplete: (JsonExportResult) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    dataManagementRepository.exportJson(uri)
                }
                onComplete(result)
            } catch (throwable: Throwable) {
                onError(throwable)
            }
        }
    }

    fun importJson(
        uri: Uri,
        onComplete: (JsonImportResult) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    dataManagementRepository.importJson(uri)
                }
                onComplete(result)
            } catch (throwable: Throwable) {
                onError(throwable)
            }
        }
    }

    private fun calculateInitialNextRun(
        baseAnchor: Long,
        frequency: RecurringFrequency
    ): Long {
        val baseCalendar = Calendar.getInstance().apply { timeInMillis = baseAnchor }
        val nextCalendar = Calendar.getInstance().apply { timeInMillis = baseAnchor }

        when (frequency) {
            RecurringFrequency.Daily -> nextCalendar.add(Calendar.DAY_OF_YEAR, 1)
            RecurringFrequency.Weekly -> nextCalendar.add(Calendar.WEEK_OF_YEAR, 1)
            RecurringFrequency.Monthly -> {
                val preferredDay = baseCalendar.get(Calendar.DAY_OF_MONTH).coerceIn(1, 28)
                nextCalendar.add(Calendar.MONTH, 1)
                val maxDay = nextCalendar.getActualMaximum(Calendar.DAY_OF_MONTH)
                nextCalendar.set(Calendar.DAY_OF_MONTH, min(preferredDay, maxDay))
            }
            RecurringFrequency.Yearly -> {
                nextCalendar.add(Calendar.YEAR, 1)
                val preferredDay = baseCalendar.get(Calendar.DAY_OF_MONTH).coerceIn(1, 28)
                val maxDay = nextCalendar.getActualMaximum(Calendar.DAY_OF_MONTH)
                nextCalendar.set(Calendar.DAY_OF_MONTH, min(preferredDay, maxDay))
            }
        }
        return nextCalendar.timeInMillis
    }
}
