package com.mknlabs.expensetracker.core.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.mknlabs.expensetracker.models.SyncState
import com.mknlabs.expensetracker.models.Transaction

@Stable
class MainNavigationState(
    initialRoute: AppRoute = AppRoute.Home
) {
    var currentRoute by mutableStateOf(initialRoute)
        private set

    var previousRoute by mutableStateOf(AppRoute.Home)
        private set

    var profileOriginRoute by mutableStateOf(AppRoute.Home)
        private set

    /**
     * The screen the paywall was opened from.
     *
     * Deliberately kept apart from [previousRoute]: that one-deep stack is written only
     * when the destination is Add Transaction, and it exists for that screen's own exit
     * path. Reading it for the paywall meant Back from an upsell saw a stale route and
     * dropped the user on Home instead of the screen they came from. This value is written
     * only when the paywall is *entered*, so Back always has the real origin and the
     * return trip never overwrites it.
     */
    var paywallOriginRoute by mutableStateOf(AppRoute.Home)
        private set

    /**
     * Screen that opened Add Transaction (Home, list, SMS, …).
     * Calculator must not overwrite this or Back/save would loop on Add Transaction.
     */
    var addTransactionOriginRoute by mutableStateOf(AppRoute.Home)
        private set

    var isBottomBarVisible by mutableStateOf(false)
        private set

    var selectedTransaction by mutableStateOf<Transaction?>(null)
        private set

    var addTransactionDraftAmount by mutableStateOf<String?>(null)
        private set

    var addTransactionDraftNote by mutableStateOf<String?>(null)
        private set

    var addTransactionDraftCategoryId by mutableStateOf<Int?>(null)
        private set

    var addTransactionDraftTypeId by mutableStateOf<Int?>(null)
        private set

    var addTransactionDraftPaymentTypeId by mutableStateOf<Int?>(null)
        private set

    var addTransactionDraftCreatedAt by mutableStateOf<Long?>(null)
        private set

    var addTransactionDraftAutoStartVoice by mutableStateOf(false)
        private set

    var addTransactionDraftStartAsRecurring by mutableStateOf(false)
        private set

    /**
     * The detected SMS the Add Transaction screen was opened from, if any.
     *
     * Held next to the draft deliberately: the draft is what that screen shows, and this is
     * what it is *for*. It survives a rotation like the draft does, so a detection being
     * reviewed is still linked to the row the user saves after the screen is recreated.
     */
    var addTransactionSourceDetectionId by mutableStateOf<String?>(null)
        private set

    var showVoiceInputSheet by mutableStateOf(false)
        private set

    fun navigateTo(route: AppRoute) {
        if (route == AppRoute.AddTransaction) {
            if (currentRoute != AppRoute.AddTransaction &&
                currentRoute != AppRoute.ItemizedCalculator &&
                currentRoute != AppRoute.Calculator
            ) {
                addTransactionOriginRoute = currentRoute
                previousRoute = currentRoute
            }
        }
        if (
            (route == AppRoute.ItemizedCalculator && currentRoute != AppRoute.ItemizedCalculator) ||
            (route == AppRoute.Calculator && currentRoute != AppRoute.Calculator)
        ) {
            previousRoute = currentRoute
        }
        // Guarded on the destination not already being the paywall, so a re-entry cannot
        // record the paywall as its own origin and trap Back there.
        if (route == AppRoute.Paywall && currentRoute != AppRoute.Paywall) {
            paywallOriginRoute = currentRoute
        }
        currentRoute = route
    }

    fun updateProfileOriginRoute(route: AppRoute) {
        profileOriginRoute = route
    }

    fun updateBottomBarVisibility(visible: Boolean) {
        isBottomBarVisible = visible
    }

    fun updateSelectedTransaction(transaction: Transaction?) {
        selectedTransaction = transaction
    }

    fun updateAddTransactionDraftAmount(amount: String?) {
        addTransactionDraftAmount = amount
    }

    fun updateAddTransactionDraftNote(note: String?) {
        addTransactionDraftNote = note
    }

    fun updateAddTransactionDraftCategoryId(categoryId: Int?) {
        addTransactionDraftCategoryId = categoryId
    }

    fun updateAddTransactionDraftTypeId(typeId: Int?) {
        addTransactionDraftTypeId = typeId
    }

    fun updateAddTransactionDraftPaymentTypeId(paymentTypeId: Int?) {
        addTransactionDraftPaymentTypeId = paymentTypeId
    }

    fun updateAddTransactionDraftCreatedAt(createdAt: Long?) {
        addTransactionDraftCreatedAt = createdAt
    }

    fun updateAddTransactionDraftAutoStartVoice(autoStart: Boolean) {
        addTransactionDraftAutoStartVoice = autoStart
    }

    fun updateAddTransactionDraftStartAsRecurring(startAsRecurring: Boolean) {
        addTransactionDraftStartAsRecurring = startAsRecurring
    }

    fun updateAddTransactionSourceDetectionId(detectionId: String?) {
        addTransactionSourceDetectionId = detectionId
    }

    fun updateShowVoiceInputSheet(show: Boolean) {
        showVoiceInputSheet = show
    }

    fun clearTransactionDraftContext() {
        selectedTransaction = null
        addTransactionDraftAmount = null
        addTransactionDraftNote = null
        addTransactionDraftCategoryId = null
        addTransactionDraftTypeId = null
        addTransactionDraftPaymentTypeId = null
        addTransactionDraftCreatedAt = null
        addTransactionDraftAutoStartVoice = false
        addTransactionDraftStartAsRecurring = false
        addTransactionSourceDetectionId = null
        showVoiceInputSheet = false
    }

    /**
     * Drops only the detection a draft came from, keeping the draft itself.
     *
     * Called when the Add Transaction screen is left: a draft the user never saved must
     * not attach itself to some later, unrelated save.
     */
    fun clearAddTransactionSourceDetectionId() {
        addTransactionSourceDetectionId = null
    }

    /**
     * Restores the full navigation state after a configuration change (rotation,
     * resize, fold posture, font-size change). Called by [MainNavigationStateSaver].
     */
    internal fun restoreNavigationState(
        previous: AppRoute,
        profileOrigin: AppRoute,
        paywallOrigin: AppRoute,
        addTransactionOrigin: AppRoute,
        bottomBarVisible: Boolean,
        selected: Transaction?,
        draftAmount: String?,
        draftNote: String?,
        sourceDetectionId: String?,
        draftCreatedAt: Long? = null
    ) {
        previousRoute = previous
        profileOriginRoute = profileOrigin
        paywallOriginRoute = paywallOrigin
        addTransactionOriginRoute = addTransactionOrigin
        isBottomBarVisible = bottomBarVisible
        selectedTransaction = selected
        addTransactionDraftAmount = draftAmount
        addTransactionDraftNote = draftNote
        addTransactionDraftCreatedAt = draftCreatedAt
        addTransactionSourceDetectionId = sourceDetectionId
    }
}

/**
 * Round-trips the navigation state through a [Bundle]-compatible map so the user
 * is not reset to Home on rotation/resize/font-size change. [Transaction] is a
 * primitive-only data class, so it saves directly.
 */
private object MainNavigationStateSaver : Saver<MainNavigationState, Map<String, Any?>> {

    override fun SaverScope.save(value: MainNavigationState): Map<String, Any?>? {
        return mapOf(
            "currentRoute" to value.currentRoute.route,
            "previousRoute" to value.previousRoute.route,
            "profileOriginRoute" to value.profileOriginRoute.route,
            "paywallOriginRoute" to value.paywallOriginRoute.route,
            "addTransactionOriginRoute" to value.addTransactionOriginRoute.route,
            "isBottomBarVisible" to value.isBottomBarVisible,
            "selectedTransaction" to value.selectedTransaction?.let { tx ->
                mapOf(
                    "id" to tx.id,
                    "note" to tx.note,
                    "createdAt" to tx.createdAt,
                    "amountMinor" to tx.amountMinor,
                    "transactionTypeId" to tx.transactionTypeId,
                    "paymentTypeId" to tx.paymentTypeId,
                    "categoryId" to tx.categoryId,
                    "contentHash" to tx.contentHash,
                    "syncState" to tx.syncState.name,
                    "isDeleted" to tx.isDeleted,
                    "updatedAt" to tx.updatedAt,
                    "sourceRecurringRuleId" to tx.sourceRecurringRuleId,
                    "fundId" to tx.fundId
                )
            },
            "addTransactionDraftAmount" to value.addTransactionDraftAmount,
            "addTransactionDraftNote" to value.addTransactionDraftNote,
            "addTransactionDraftCreatedAt" to value.addTransactionDraftCreatedAt,
            "addTransactionSourceDetectionId" to value.addTransactionSourceDetectionId
        )
    }

    override fun restore(value: Map<String, Any?>): MainNavigationState? {
        val state = MainNavigationState(
            initialRoute = AppRoute.fromRoute(value["currentRoute"] as? String) ?: AppRoute.Home
        )
        val selected = (value["selectedTransaction"] as? Map<*, *>)?.let { m ->
            Transaction(
                id = m["id"] as? String ?: return@let null,
                note = m["note"] as? String ?: "",
                createdAt = m["createdAt"] as? Long ?: 0L,
                amountMinor = m["amountMinor"] as? Long ?: 0L,
                transactionTypeId = m["transactionTypeId"] as? Int ?: 0,
                paymentTypeId = m["paymentTypeId"] as? Int ?: 0,
                categoryId = m["categoryId"] as? Int ?: 0,
                contentHash = m["contentHash"] as? String,
                syncState = runCatching {
                    SyncState.valueOf(m["syncState"] as? String ?: SyncState.PENDING_UPLOAD.name)
                }.getOrDefault(SyncState.PENDING_UPLOAD),
                isDeleted = m["isDeleted"] as? Boolean ?: false,
                updatedAt = m["updatedAt"] as? Long ?: (m["createdAt"] as? Long ?: 0L),
                sourceRecurringRuleId = m["sourceRecurringRuleId"] as? String,
                fundId = m["fundId"] as? String
            )
        }
        state.restoreNavigationState(
            previous = AppRoute.fromRoute(value["previousRoute"] as? String) ?: AppRoute.Home,
            profileOrigin = AppRoute.fromRoute(value["profileOriginRoute"] as? String) ?: AppRoute.Home,
            paywallOrigin = AppRoute.fromRoute(value["paywallOriginRoute"] as? String) ?: AppRoute.Home,
            addTransactionOrigin = AppRoute.fromRoute(value["addTransactionOriginRoute"] as? String)
                ?: AppRoute.Home,
            bottomBarVisible = value["isBottomBarVisible"] as? Boolean ?: false,
            selected = selected,
            draftAmount = value["addTransactionDraftAmount"] as? String,
            draftNote = value["addTransactionDraftNote"] as? String,
            sourceDetectionId = value["addTransactionSourceDetectionId"] as? String,
            draftCreatedAt = value["addTransactionDraftCreatedAt"] as? Long
        )
        return state
    }
}

@Composable
fun rememberMainNavigationState(
    initialRoute: AppRoute = AppRoute.Home
): MainNavigationState {
    return rememberSaveable(saver = MainNavigationStateSaver) {
        MainNavigationState(initialRoute = initialRoute)
    }
}
