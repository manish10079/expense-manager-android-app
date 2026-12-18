package com.mknlabs.expensetracker.feature.budget.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mknlabs.expensetracker.R
import com.mknlabs.expensetracker.data.constants.DEFAULT_CURRENCY_ID
import com.mknlabs.expensetracker.domain.repository.BudgetRepository
import com.mknlabs.expensetracker.domain.repository.RecurringRuleRepository
import com.mknlabs.expensetracker.models.AmountFormatPreferences
import com.mknlabs.expensetracker.models.Budget
import com.mknlabs.expensetracker.models.BudgetPeriod
import com.mknlabs.expensetracker.models.CategoryType
import com.mknlabs.expensetracker.models.InstallmentOccurrence
import com.mknlabs.expensetracker.models.InstallmentOccurrenceStatus
import com.mknlabs.expensetracker.models.InstallmentStatus
import com.mknlabs.expensetracker.models.RecurringFrequency
import com.mknlabs.expensetracker.models.RecurringTransactionRule
import com.mknlabs.expensetracker.models.RecurringType
import com.mknlabs.expensetracker.models.Transaction
import com.mknlabs.expensetracker.utils.RecurringScheduleCalculator
import com.mknlabs.expensetracker.utils.UiText
import com.mknlabs.expensetracker.utils.defaultAmountFormatPreferences
import com.mknlabs.expensetracker.utils.formatCurrencyValue
import com.mknlabs.expensetracker.utils.toMajorUnits
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.min

enum class BudgetPeriodFilter {
    ThisMonth,
    LastMonth,
    CustomMonth
}

enum class BudgetTab {
    Budgets,
    Recurring,
    /** Cash buckets, which live alongside budgets because they answer a nearby question. */
    Funds
}

enum class BudgetAccent {
    Primary,
    Warning,
    Overspent,
    Disabled,
    Daily,
    Yearly
}

@Immutable
data class BudgetSummaryUi(
    val monthLabel: String = monthFormatter.format(Date(System.currentTimeMillis())),
    val totalBudgetAmount: Double = 0.0,
    val spentAmount: Double = 0.0,
    val remainingAmount: Double = 0.0,
    val totalBudgetLabel: String = formatCurrencyValue(0.0, DEFAULT_CURRENCY_ID),
    val spentLabel: String = formatCurrencyValue(0.0, DEFAULT_CURRENCY_ID),
    val remainingLabel: UiText = UiText.dynamic(""),
    val dailyAllowanceLabel: UiText? = null,
    val usageFraction: Float = 0f,
    val usageLabel: UiText = UiText.dynamic(""),
    val limitLabel: UiText = UiText.dynamic("")
)

@Immutable
data class BudgetCategoryBudgetUi(
    val id: String,
    val categoryId: Int,
    val categoryIds: List<Int> = if (categoryId != 0) listOf(categoryId) else emptyList(),
    val name: String = "",
    val period: BudgetPeriod = BudgetPeriod.MONTHLY,
    val title: String,
    val summaryLabel: String,
    /** The amount still unspent, for the card's status footer; negative once past the limit. */
    val remainingLabel: String,
    /** The share of the limit still unspent, as a whole percent -- negative once past it. */
    val remainingPercent: Int,
    val statusCaption: UiText,
    val totalCaption: UiText,
    val progressFraction: Float,
    val spentAmount: Double,
    val limitAmount: Double,
    val icon: ImageVector,
    val colorHex: String? = null,
    val accent: BudgetAccent,
    val canEdit: Boolean = true,
    val remainingEdits: Int? = null,
    val editCount: Int = 0
)

@Immutable
data class InstallmentSlotUi(
    val id: String,
    val index: Int,
    val dueAt: Long,
    val amountLabel: String,
    /** Derived with [InstallmentOccurrence.statusAt] — OVERDUE is never stored. */
    val status: InstallmentOccurrenceStatus,
    val paidAt: Long?
)

@Immutable
data class BudgetRecurringExpenseUi(
    val id: String,
    val transactionId: String,
    val title: String,
    val amountLabel: String,
    val categoryLabel: String,
    val frequency: RecurringFrequency,
    val frequencyLabel: String,
    val repeatCount: Int,
    val currentInstallment: Int,
    val totalInstallments: Int,
    val sourceDateLabel: UiText,
    val dueLabel: UiText,
    /**
     * True when [dueLabel] is a relative countdown (today, tomorrow, within the week)
     * rather than a calendar date. The card inks such a due date like the
     * installment pill so an approaching date stands out from the rest.
     */
    val isDueSoon: Boolean = false,
    val dueAmountLabel: String,
    val icon: ImageVector,
    val categoryId: Int = 0,
    val colorHex: String? = null,
    val accent: BudgetAccent,
    val nextDueAt: Long,
    val isEnabled: Boolean,
    val notificationsEnabled: Boolean = true,
    // ── Installment (EMI) plan — defaults keep every REGULAR rule unchanged ──
    val isInstallment: Boolean = false,
    /**
     * Derived archive state, copied from the rule: a turned-off or completed rule
     * lives in Archive, not in the active list.
     */
    val isArchived: Boolean = false,
    /** True once nothing is left to run: a settled EMI plan or a regular rule with no repeats left. */
    val isCompleted: Boolean = false,
    val recurringType: RecurringType = RecurringType.REGULAR,
    /** Loan principal + interest in major units, for prefilling the editor. */
    val installmentTotalAmount: Double = 0.0,
    /** Per-installment amount in major units, for prefilling the editor. */
    val installmentPerAmount: Double = 0.0,
    val installmentPaidCount: Int = 0,
    val installmentRemainingLabel: String = "",
    val installmentProgressFraction: Float = 0f,
    val installmentPlanStatus: InstallmentStatus? = null,
    /** First scheduled slot's due date (0 when the plan has no slots yet). */
    val firstDueAt: Long = 0L,
    val slots: List<InstallmentSlotUi> = emptyList()
)

@Immutable
data class BudgetCopyCandidateUi(
    val id: String,
    val categoryIds: List<Int> = emptyList(),
    val name: String = "",
    val period: BudgetPeriod = BudgetPeriod.MONTHLY,
    val limitAmount: Double = 0.0
)

@Immutable
data class BudgetAndRecurringScreenUiState(
    val selectedTab: BudgetTab = BudgetTab.Budgets,
    val selectedPeriod: BudgetPeriodFilter = BudgetPeriodFilter.ThisMonth,
    val summary: BudgetSummaryUi = BudgetSummaryUi(),
    val categoryBudgets: List<BudgetCategoryBudgetUi> = emptyList(),
    val recurringExpenses: List<BudgetRecurringExpenseUi> = emptyList(),
    /** Turned-off and completed rules, shown only on the Archive screen. */
    val archivedRecurringExpenses: List<BudgetRecurringExpenseUi> = emptyList(),
    val categoryTrackedMap: Map<Int, List<String>> = emptyMap(),
    val emptyCategoryMessage: UiText? = null,
    val emptyRecurringMessage: UiText? = null,
    val customMonthStart: Long = startOfMonth(System.currentTimeMillis()),
    val isMonthLocked: Boolean = false,
    val canAddBudget: Boolean = true,
    // Copy-previous-month-budgets sheet data
    val previousMonthLabel: String = "",
    val thisMonthChipLabel: String = "",
    val lastMonthChipLabel: String = "",
    val previousMonthBudgets: List<BudgetCopyCandidateUi> = emptyList(),
    // Current period indicator
    val currentPeriodStartMillis: Long = 0L,
    val currentPeriodEndMillis: Long = 0L,
    val monthStartDay: Int = 1
)


private data class BudgetEntry(
    val id: String,
    val categoryId: Int,
    val categoryIds: List<Int> = if (categoryId != 0) listOf(categoryId) else emptyList(),
    val name: String = "",
    val period: BudgetPeriod = BudgetPeriod.MONTHLY,
    val monthStart: Long,
    val limitAmount: Double,
    val editCount: Int
)

private data class RecurringEntry(
    val id: String,
    val transactionId: String,
    val frequency: RecurringFrequency,
    val repeatCount: Int,
    val isEnabled: Boolean,
    val notificationsEnabled: Boolean = true,
    val nextRunAt: Long = 0L,
    /** The rule's own series anchor: the date it was created, never repointed by edits. */
    val anchorAt: Long = 0L,
    val remainingCount: Int? = null,
    val isArchived: Boolean = false,
    val recurringType: RecurringType = RecurringType.REGULAR,
    val installmentTotalMinor: Long? = null,
    val installmentAmountMinor: Long? = null,
    val installmentTotalCount: Int? = null,
    val installmentStatus: InstallmentStatus? = null
)

@HiltViewModel
class BudgetAndRecurringViewModel @Inject constructor(
    private val budgetRepository: BudgetRepository,
    recurringRuleRepository: RecurringRuleRepository
) : ViewModel() {

    private var currentTransactions: List<Transaction> = emptyList()
    private var currentCategories: Map<Int, CategoryType> = emptyMap()
    private var currentCurrencyId: Int = DEFAULT_CURRENCY_ID
    private var currentAmountFormatPreferences: AmountFormatPreferences = defaultAmountFormatPreferences
    private var currentRecurringEntries: List<RecurringEntry> = emptyList()
    /** Live occurrences of every installment rule, grouped by rule id. */
    private var currentOccurrencesByRule: Map<String, List<InstallmentOccurrence>> = emptyMap()
    private var anchorMonthStart: Long = startOfMonth(System.currentTimeMillis())
    private var selectedPeriod: BudgetPeriodFilter = BudgetPeriodFilter.ThisMonth
    private var customMonthStart: Long = anchorMonthStart
    private var budgetEntries: List<BudgetEntry> = emptyList()

    private val _uiState = MutableStateFlow(BudgetAndRecurringScreenUiState())
    val uiState: StateFlow<BudgetAndRecurringScreenUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            budgetRepository.observeActiveBudgets().collect { budgets ->
                budgetEntries = budgets.map(Budget::toBudgetEntry)
                rebuildUiState()
            }
        }
        viewModelScope.launch {
            recurringRuleRepository.observeAllOccurrences().collect { occurrences ->
                currentOccurrencesByRule = occurrences.groupBy { it.ruleId }
                rebuildUiState()
            }
        }
        rebuildUiState()
    }

    private var currentMonthStartDay: Int = 1

    fun updateInputs(
        transactions: List<Transaction>,
        categories: List<CategoryType>,
        currencyId: Int,
        amountFormatPreferences: AmountFormatPreferences,
        recurringRules: List<RecurringTransactionRule>,
        monthStartDay: Int = 1
    ) {
        currentTransactions = transactions
        currentCategories = categories.associateBy { it.id }
        currentCurrencyId = currencyId
        currentAmountFormatPreferences = amountFormatPreferences
        currentMonthStartDay = monthStartDay
        currentRecurringEntries = recurringRules.map { rule ->
            RecurringEntry(
                id = rule.id,
                transactionId = rule.transactionId,
                frequency = rule.frequency,
                repeatCount = rule.repeatCount,
                isEnabled = rule.isEnabled,
                notificationsEnabled = rule.notificationsEnabled,
                nextRunAt = rule.nextRunAt,
                anchorAt = rule.anchorAt,
                // An old or cloud-restored rule can carry no remaining count,
                // or a stale one (an edit used to reset it). Derive the count
                // from the schedule and take the lower value so a spent series
                // always reads ALL SETTLED and moves to Archive. An EMI rule's
                // count comes from its slot ledger, never from here.
                remainingCount = if (rule.isInstallment) {
                    null
                } else {
                    val derived = RecurringScheduleCalculator.remainingOccurrences(
                        repeatCount = rule.repeatCount,
                        anchorAt = rule.anchorAt,
                        nextRunAt = rule.nextRunAt,
                        frequency = rule.frequency
                    )
                    val stored = rule.remainingCount
                    if (stored == null) derived else minOf(stored.coerceAtLeast(0), derived)
                },
                isArchived = rule.isArchived,
                recurringType = rule.recurringType,
                installmentTotalMinor = rule.installmentTotalMinor,
                installmentAmountMinor = rule.installmentAmountMinor,
                installmentTotalCount = rule.installmentTotalCount,
                installmentStatus = rule.installmentStatus
            )
        }
        anchorMonthStart = resolveAnchorMonthStart(transactions, currentMonthStartDay)
        if (customMonthStart == 0L) {
            customMonthStart = anchorMonthStart
        }
        rebuildUiState()
    }

    fun selectPeriod(period: BudgetPeriodFilter) {
        selectedPeriod = period
        rebuildUiState()
    }

    /**
     * Re-anchors "this month" / "last month" from the system clock. Called when the
     * screen resumes so the chip labels follow a date change that happened while the
     * app was in the background, without requiring a process restart.
     */
    fun refreshCurrentPeriod() {
        val newAnchor = startOfMonth(System.currentTimeMillis(), currentMonthStartDay)
        if (newAnchor == anchorMonthStart) return
        anchorMonthStart = newAnchor
        rebuildUiState()
    }

    fun selectTab(tab: BudgetTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun selectCustomMonth(timestamp: Long) {
        customMonthStart = startOfMonth(timestamp, currentMonthStartDay)
        selectedPeriod = BudgetPeriodFilter.CustomMonth
        rebuildUiState()
    }

    fun saveBudget(
        budgetId: String?,
        categoryIds: List<Int>,
        limitAmount: Double,
        name: String = "",
        period: BudgetPeriod = BudgetPeriod.MONTHLY
    ) {
        upsertBudget(
            budgetId = budgetId,
            categoryIds = categoryIds,
            limitAmount = limitAmount,
            name = name,
            period = period
        )
    }

    fun addBudget(categoryId: Int, limitAmount: Double) {
        saveBudget(
            budgetId = null,
            categoryIds = listOf(categoryId),
            limitAmount = limitAmount
        )
    }

    fun updateBudget(
        budgetId: String,
        categoryId: Int,
        limitAmount: Double
    ) {
        saveBudget(
            budgetId = budgetId,
            categoryIds = listOf(categoryId),
            limitAmount = limitAmount
        )
    }

    fun deleteBudget(budgetId: String) {
        viewModelScope.launch {
            budgetRepository.deleteBudget(budgetId)
        }
    }

    /**
     * Copies every budget of the previous month into the current month as new
     * budget rows (existing current-month budgets are never deleted or edited).
     */
    fun copyAllPreviousMonthBudgets() {
        copyPreviousMonthBudgets(_uiState.value.previousMonthBudgets.map { it.id })
    }

    /**
     * Copies only the [budgetIds] selected by the user from the previous month
     * into the current month as new budget rows.
     */
    fun copySelectedPreviousMonthBudgets(budgetIds: List<String>) {
        copyPreviousMonthBudgets(budgetIds)
    }

    private fun copyPreviousMonthBudgets(budgetIds: List<String>) {
        if (budgetIds.isEmpty()) return
        val currentMonthStart = startOfMonth(System.currentTimeMillis(), currentMonthStartDay)
        val prevMonthStart = addMonths(currentMonthStart, -1, currentMonthStartDay)
        viewModelScope.launch {
            budgetEntries
                .filter { it.id in budgetIds && it.monthStart == prevMonthStart }
                .forEach { source ->
                    budgetRepository.upsertBudget(
                        Budget(
                            id = "",
                            categoryId = source.categoryIds.firstOrNull() ?: source.categoryId,
                            categoryIds = source.categoryIds,
                            name = source.name,
                            period = source.period,
                            monthStart = currentMonthStart,
                            limitAmount = source.limitAmount,
                            editCount = 0
                        )
                    )
                }
        }
    }

    private fun upsertBudget(
        budgetId: String?,
        categoryIds: List<Int>,
        limitAmount: Double,
        name: String = "",
        period: BudgetPeriod = BudgetPeriod.MONTHLY
    ) {
        if (limitAmount <= 0.0 || categoryIds.isEmpty()) return

        viewModelScope.launch {
            val monthStart = currentSelectedMonthStart()
            val currentMonthStart = startOfMonth(System.currentTimeMillis(), currentMonthStartDay)
            val prevMonthStart = addMonths(currentMonthStart, -1, currentMonthStartDay)

            val existingBudget = budgetEntries.firstOrNull { it.id == budgetId }

            if (monthStart < prevMonthStart) {
                return@launch
            }

            var newEditCount = existingBudget?.editCount ?: 0
            if (monthStart == prevMonthStart) {
                if (newEditCount >= 3) return@launch
                newEditCount++
            }

            budgetRepository.upsertBudget(
                Budget(
                    id = budgetId.orEmpty(),
                    categoryId = categoryIds.firstOrNull() ?: 0,
                    categoryIds = categoryIds,
                    name = name,
                    period = period,
                    monthStart = monthStart,
                    limitAmount = limitAmount,
                    editCount = if (monthStart >= currentMonthStart) 0 else newEditCount
                )
            )
        }
    }

    private fun currentSelectedMonthStart(): Long {
        return when (selectedPeriod) {
            BudgetPeriodFilter.ThisMonth -> anchorMonthStart
            BudgetPeriodFilter.LastMonth -> addMonths(anchorMonthStart, -1, currentMonthStartDay)
            BudgetPeriodFilter.CustomMonth -> customMonthStart
        }
    }

    private fun rebuildUiState() {
        val selectedMonthStart = currentSelectedMonthStart()
        val currentMonthStart = startOfMonth(System.currentTimeMillis(), currentMonthStartDay)
        val prevMonthStart = addMonths(currentMonthStart, -1, currentMonthStartDay)

        val isMonthLocked = selectedMonthStart < prevMonthStart
        val canAddBudget = when {
            selectedMonthStart >= currentMonthStart -> true
            selectedMonthStart == prevMonthStart -> {
                // If any budget in the previous month has already reached 3 edits, 
                // we might want to block adding NEW budgets too to keep it consistent.
                // Or we can say "adding a new budget" is itself an edit.
                // Let's check the existing budget with highest edit count for this month.
                val maxEdits = budgetEntries.filter { it.monthStart == selectedMonthStart }
                    .maxOfOrNull { it.editCount } ?: 0
                maxEdits < 3
            }
            else -> false
        }

        val selectedMonthEnd = endOfMonth(selectedMonthStart, currentMonthStartDay)
        val expenseTransactions = currentTransactions.filter {
            it.transactionTypeId != 1 && it.createdAt in selectedMonthStart..selectedMonthEnd
        }
        val monthlyBudgets = budgetEntries.filter { it.monthStart == selectedMonthStart }
        val categoryBudgets = buildCategoryBudgets(
            monthlyBudgets = monthlyBudgets,
            selectedMonthExpenses = expenseTransactions,
            categories = currentCategories,
            currencyId = currentCurrencyId,
            amountFormatPreferences = currentAmountFormatPreferences,
            monthStartDay = currentMonthStartDay
        )
        val allRecurring = buildRecurringExpenses(
            recurringEntries = currentRecurringEntries,
            occurrencesByRule = currentOccurrencesByRule,
            transactions = currentTransactions,
            categories = currentCategories,
            currencyId = currentCurrencyId,
            amountFormatPreferences = currentAmountFormatPreferences
        )
        // Archive is a derived view, never a stored flag: a rule is archived when
        // the user turned it off OR when it is completed (a settled EMI plan, or a
        // regular rule whose repeat count is spent). Active rules are the rest.
        // Every rule lands in exactly one list: the card builders mark a rule
        // archived when it is turned off OR finished, so a spent series can no
        // longer fall out of both lists (it used to be dropped from the active
        // list by a progress check that the archive never applied).
        val archivedRecurring = allRecurring.filter { it.isArchived }
        val activeRecurring = allRecurring.filterNot { it.isArchived }

        val categoryTrackedMap = mutableMapOf<Int, MutableList<String>>()
        monthlyBudgets.forEach { budgetEntry ->
            val bName = if (budgetEntry.name.isNotBlank()) budgetEntry.name
            else {
                val firstCat = budgetEntry.categoryIds.firstOrNull()?.let { currentCategories[it] }
                firstCat?.name ?: "Budget"
            }
            budgetEntry.categoryIds.forEach { catId ->
                categoryTrackedMap.getOrPut(catId) { mutableListOf() }.add(bName)
            }
        }

        val previousMonthBudgets = buildCopyCandidates(
            previousBudgets = budgetEntries.filter { it.monthStart == prevMonthStart }
        )

        val summary = buildSummary(
            monthStart = selectedMonthStart,
            expenseTransactions = expenseTransactions,
            categoryBudgets = categoryBudgets,
            currencyId = currentCurrencyId,
            amountFormatPreferences = currentAmountFormatPreferences,
            monthStartDay = currentMonthStartDay
        )
        _uiState.update {
            it.copy(
                selectedPeriod = selectedPeriod,
                summary = summary,
                categoryBudgets = categoryBudgets,
                recurringExpenses = activeRecurring,
                archivedRecurringExpenses = archivedRecurring,
                categoryTrackedMap = categoryTrackedMap,
                previousMonthLabel = monthFormatter.format(Date(prevMonthStart)),
                thisMonthChipLabel = shortMonthTitle(currentMonthStart),
                lastMonthChipLabel = shortMonthTitle(prevMonthStart),
                previousMonthBudgets = previousMonthBudgets,
                emptyCategoryMessage = if (monthlyBudgets.isEmpty()) {
                    val formattedMonth = monthFormatter.format(Date(selectedMonthStart))
                    when {
                        isMonthLocked -> UiText.res(R.string.msg_no_budgets_locked, formattedMonth)
                        !canAddBudget -> UiText.res(R.string.msg_no_budgets_limit_reached, formattedMonth)
                        else -> UiText.res(R.string.msg_no_budgets_start_tracking, formattedMonth)
                    }
                } else {
                    null
                },
                emptyRecurringMessage = if (activeRecurring.isEmpty()) {
                    UiText.res(R.string.msg_no_recurring_start_tracking)
                } else {
                    null
                },
                customMonthStart = customMonthStart,
                isMonthLocked = isMonthLocked,
                canAddBudget = canAddBudget,
                currentPeriodStartMillis = selectedMonthStart,
                currentPeriodEndMillis = endOfMonth(selectedMonthStart, currentMonthStartDay),
                monthStartDay = currentMonthStartDay
            )
        }
    }
}

private fun buildSummary(
    monthStart: Long,
    expenseTransactions: List<Transaction>,
    categoryBudgets: List<BudgetCategoryBudgetUi>,
    currencyId: Int,
    amountFormatPreferences: AmountFormatPreferences,
    monthStartDay: Int = 1
): BudgetSummaryUi {
    val spentAmount = expenseTransactions.sumOf { it.amount }
    val totalBudgetAmount = categoryBudgets.sumOf { it.limitAmount }
    val remainingAmount = totalBudgetAmount - spentAmount
    val usageFraction = if (totalBudgetAmount <= 0.0) {
        0f
    } else {
        (spentAmount / totalBudgetAmount).toFloat().coerceIn(0f, 1f)
    }
    val usagePercent = if (totalBudgetAmount <= 0.0) {
        0
    } else {
        ((spentAmount / totalBudgetAmount) * 100).toInt().coerceAtLeast(0)
    }
    // The bare amount, never the word "Over": the summary row is already titled Over Spent
    // when the month is over budget, so the value would only repeat it.
    val remainingLabel = when {
        totalBudgetAmount <= 0.0 -> UiText.dynamic(formatCurrencyValue(0.0, currencyId, amountFormatPreferences))
        else -> UiText.dynamic(formatCurrencyValue(abs(remainingAmount), currencyId, amountFormatPreferences))
    }

    // Daily Allowance Calculation
    val now = System.currentTimeMillis()
    val endOfMonth = endOfMonth(monthStart, monthStartDay)
    val dailyAllowanceLabel = if (remainingAmount > 0.0 && now < endOfMonth) {
        val daysInMonth = Calendar.getInstance().apply { timeInMillis = monthStart }.getActualMaximum(Calendar.DAY_OF_MONTH)
        val currentDay = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.DAY_OF_MONTH)
        val remainingDays = (daysInMonth - currentDay + 1).coerceAtLeast(1)
        val dailyAmount = remainingAmount / remainingDays
        UiText.res(R.string.format_daily_allowance, formatCurrencyValue(dailyAmount, currencyId, amountFormatPreferences))
    } else null

    return BudgetSummaryUi(
        monthLabel = monthFormatter.format(Date(monthStart)),
        totalBudgetAmount = totalBudgetAmount,
        spentAmount = spentAmount,
        remainingAmount = remainingAmount,
        totalBudgetLabel = formatCurrencyValue(totalBudgetAmount, currencyId, amountFormatPreferences),
        spentLabel = formatCurrencyValue(spentAmount, currencyId, amountFormatPreferences),
        remainingLabel = remainingLabel,
        dailyAllowanceLabel = dailyAllowanceLabel,
        usageFraction = usageFraction,
        usageLabel = if (totalBudgetAmount <= 0.0) UiText.res(R.string.label_no_budget) else UiText.res(R.string.format_percent_used, usagePercent),
        limitLabel = if (totalBudgetAmount <= 0.0) {
            UiText.res(R.string.label_add_a_budget)
        } else {
            UiText.res(R.string.format_limit_amount, formatCurrencyValue(totalBudgetAmount, currencyId, amountFormatPreferences))
        }
    )
}

private fun buildCopyCandidates(
    previousBudgets: List<BudgetEntry>
): List<BudgetCopyCandidateUi> {
    return previousBudgets
        .map { entry ->
            BudgetCopyCandidateUi(
                id = entry.id,
                categoryIds = entry.categoryIds.ifEmpty {
                    if (entry.categoryId != 0) listOf(entry.categoryId) else emptyList()
                },
                name = entry.name,
                period = entry.period,
                limitAmount = entry.limitAmount
            )
        }
        .sortedWith(
            compareBy<BudgetCopyCandidateUi> { it.name.lowercase(Locale.getDefault()) }
                .thenBy { it.categoryIds.firstOrNull() ?: 0 }
        )
}

private fun buildCategoryBudgets(
    monthlyBudgets: List<BudgetEntry>,
    selectedMonthExpenses: List<Transaction>,
    categories: Map<Int, CategoryType>,
    currencyId: Int,
    amountFormatPreferences: AmountFormatPreferences,
    monthStartDay: Int = 1
): List<BudgetCategoryBudgetUi> {
    val currentMonthStart = startOfMonth(System.currentTimeMillis(), monthStartDay)
    val prevMonthStart = addMonths(currentMonthStart, -1, monthStartDay)

    return monthlyBudgets
        .mapNotNull { budgetEntry ->
            val catIds = budgetEntry.categoryIds.ifEmpty {
                if (budgetEntry.categoryId != 0) listOf(budgetEntry.categoryId) else emptyList()
            }
            if (catIds.isEmpty() && budgetEntry.name.isBlank()) return@mapNotNull null

            val firstCategory = catIds.firstOrNull()?.let { categories[it] }
            val title = when {
                budgetEntry.name.isNotBlank() -> budgetEntry.name
                catIds.size == 1 -> firstCategory?.name ?: ""
                catIds.size > 1 && firstCategory != null -> "${firstCategory.name} (+${catIds.size - 1})"
                else -> "Budget Group"
            }

            val spentAmount = selectedMonthExpenses
                .filter { it.categoryId in catIds }
                .sumOf { it.amount }
            val progress = if (budgetEntry.limitAmount <= 0.0) {
                0f
            } else {
                (spentAmount / budgetEntry.limitAmount).toFloat()
            }
            // The amount left, and the share of the limit it is. Both go negative once the
            // limit is passed, so the footer reads the same way in all three states.
            val remainingAmount = budgetEntry.limitAmount - spentAmount
            val remainingPercent = 100 - (progress * 100).toInt()
            val accent = categoryAccent(progress)
            // The verdict word and the caption under it, in the same three states the rail tracks.
            val (statusCaption, totalCaption) = when {
                spentAmount > budgetEntry.limitAmount -> Pair(
                    UiText.res(R.string.label_budget_status_label),
                    UiText.res(R.string.label_exceeded)
                )

                progress >= 0.85f -> Pair(
                    UiText.res(R.string.label_near_limit),
                    UiText.res(R.string.label_spent_limit)
                )

                else -> Pair(
                    UiText.res(R.string.label_safe),
                    UiText.res(R.string.label_spent_limit)
                )
            }

            val canEdit = when {
                budgetEntry.monthStart >= currentMonthStart -> true
                budgetEntry.monthStart == prevMonthStart -> budgetEntry.editCount < 3
                else -> false
            }

            val remainingEdits = if (budgetEntry.monthStart == prevMonthStart) {
                (3 - budgetEntry.editCount).coerceAtLeast(0)
            } else {
                null
            }

            BudgetCategoryBudgetUi(
                id = budgetEntry.id,
                categoryId = budgetEntry.categoryId,
                categoryIds = catIds,
                name = budgetEntry.name,
                period = budgetEntry.period,
                title = title,
                summaryLabel = "${formatCurrencyValue(spentAmount, currencyId, amountFormatPreferences)} / ${formatCurrencyValue(budgetEntry.limitAmount, currencyId, amountFormatPreferences)}",
                remainingLabel = formatCurrencyValue(remainingAmount, currencyId, amountFormatPreferences),
                remainingPercent = remainingPercent,
                statusCaption = statusCaption,
                totalCaption = totalCaption,
                progressFraction = progress.coerceIn(0f, 1f),
                spentAmount = spentAmount,
                limitAmount = budgetEntry.limitAmount,
                icon = firstCategory?.icon ?: Icons.Filled.DateRange,
                colorHex = firstCategory?.colorHex,
                accent = accent,
                canEdit = canEdit,
                remainingEdits = remainingEdits,
                editCount = budgetEntry.editCount
            )
        }
        .sortedWith(
            compareByDescending<BudgetCategoryBudgetUi> { it.spentAmount }
                .thenBy { it.title }
        )
}

private fun buildRecurringExpenses(
    recurringEntries: List<RecurringEntry>,
    occurrencesByRule: Map<String, List<InstallmentOccurrence>>,
    transactions: List<Transaction>,
    categories: Map<Int, CategoryType>,
    currencyId: Int,
    amountFormatPreferences: AmountFormatPreferences
): List<BudgetRecurringExpenseUi> {
    val referenceTime = System.currentTimeMillis()
    return recurringEntries
        .mapNotNull { recurringEntry ->
            val transaction = transactions.firstOrNull {
                it.id == recurringEntry.transactionId && it.transactionTypeId != 1
            } ?: return@mapNotNull null
            val category = categories[transaction.categoryId] ?: return@mapNotNull null
            if (recurringEntry.recurringType == RecurringType.INSTALLMENT) {
                buildInstallmentExpense(
                    recurringEntry = recurringEntry,
                    occurrences = occurrencesByRule[recurringEntry.id].orEmpty(),
                    transaction = transaction,
                    category = category,
                    currencyId = currencyId,
                    amountFormatPreferences = amountFormatPreferences,
                    referenceTime = referenceTime
                )
            } else {
                buildRegularExpense(
                    recurringEntry = recurringEntry,
                    transaction = transaction,
                    category = category,
                    currencyId = currencyId,
                    amountFormatPreferences = amountFormatPreferences,
                    referenceTime = referenceTime
                )
            }
        }
        .sortedWith(
            compareBy<BudgetRecurringExpenseUi> { it.repeatCount <= 0 }
                .thenBy { it.nextDueAt }
                .thenBy { it.title.lowercase(Locale.getDefault()) }
        )
}

/** Plain repeating rule — the original, unchanged presentation path. */
private fun buildRegularExpense(
    recurringEntry: RecurringEntry,
    transaction: Transaction,
    category: CategoryType,
    currencyId: Int,
    amountFormatPreferences: AmountFormatPreferences,
    referenceTime: Long
): BudgetRecurringExpenseUi {
    // Prefer the rule's real schedule over re-deriving it from the anchor:
    // the tab then shows an occurrence as due until the worker has actually
    // added it, and only advances to the next date after the add. This keeps
    // the screen in sync with the background worker (and the backfill) so a
    // missed/overdue occurrence is visible instead of showing a future date.
    val anchorDerived = calculateNextInstallmentInfo(
        baseTimestamp = transaction.createdAt,
        frequency = recurringEntry.frequency,
        referenceTime = referenceTime
    )
    val nextDueAt = recurringEntry.nextRunAt.takeIf { it > 0L } ?: anchorDerived.first
    val nextIndex = anchorDerived.second
    // The same finish rule the archive and the list filter use: a regular series
    // is done once no repeat is left. Its card then reads ALL SETTLED, like a
    // settled EMI plan, instead of advertising the last (past) due date.
    val remaining = recurringEntry.remainingCount ?: (recurringEntry.repeatCount - nextIndex)
    val isDone = remaining <= 0
    val accent = when {
        !recurringEntry.isEnabled -> BudgetAccent.Disabled
        isDone -> BudgetAccent.Primary
        else -> recurringAccent(
            isEnabled = true,
            frequency = recurringEntry.frequency,
            nextDueAt = nextDueAt,
            referenceTime = referenceTime
        )
    }

    return BudgetRecurringExpenseUi(
        id = recurringEntry.id,
        transactionId = transaction.id,
        title = transaction.note.ifBlank { category.name },
        amountLabel = "${formatCurrencyValue(transaction.amount, currencyId, amountFormatPreferences)} / ${recurringEntry.frequency.periodUnit}",
        categoryLabel = category.name.uppercase(Locale.getDefault()),
        frequency = recurringEntry.frequency,
        frequencyLabel = recurringEntry.frequency.label.uppercase(Locale.getDefault()),
        repeatCount = recurringEntry.repeatCount,
        currentInstallment = if (recurringEntry.repeatCount > 0) {
            nextIndex.coerceIn(0, recurringEntry.repeatCount)
        } else {
            nextIndex
        },
        totalInstallments = recurringEntry.repeatCount,
        sourceDateLabel = UiText.res(R.string.format_started_date, recurringDateFormatter.format(Date(transaction.createdAt))),
        dueLabel = if (isDone) UiText.res(R.string.label_all_settled)
        else dueLabelFor(nextDueAt, referenceTime),
        isDueSoon = !isDone && isNearDue(nextDueAt, referenceTime),
        dueAmountLabel = formatCurrencyValue(transaction.amount, currencyId, amountFormatPreferences),
        icon = category.icon,
        colorHex = category.colorHex,
        categoryId = category.id,
        accent = accent,
        nextDueAt = nextDueAt,
        isEnabled = recurringEntry.isEnabled,
        notificationsEnabled = recurringEntry.notificationsEnabled,
        isArchived = recurringEntry.isArchived || isDone,
        isCompleted = isDone,
        installmentTotalAmount = transaction.amount * (if (recurringEntry.repeatCount > 0) recurringEntry.repeatCount else 1),
        installmentPerAmount = transaction.amount,
        // An EMI plan built from this rule starts where the SERIES started — the
        // rule's own anchor, i.e. the date the recurring rule was created. Not
        // nextRunAt (the next due date), and not the template transaction's date
        // either: an edit repoints the template at a newer transaction, which
        // would make the plan look like it starts today.
        firstDueAt = recurringEntry.anchorAt.takeIf { it > 0L } ?: transaction.createdAt
    )
}

/**
 * EMI rule — progress is counted from the live occurrence rows (paid count,
 * paid sum) rather than from any stored counter, and the next due date is the
 * earliest PENDING slot. When no PENDING slot is left the plan is finished, so
 * the card headlines ALL SETTLED rather than the schedule's parked past date.
 */
private fun buildInstallmentExpense(
    recurringEntry: RecurringEntry,
    occurrences: List<InstallmentOccurrence>,
    transaction: Transaction,
    category: CategoryType,
    currencyId: Int,
    amountFormatPreferences: AmountFormatPreferences,
    referenceTime: Long
): BudgetRecurringExpenseUi {
    val totalCount = recurringEntry.installmentTotalCount ?: occurrences.size
    val totalMinor = recurringEntry.installmentTotalMinor
    val perMinor = recurringEntry.installmentAmountMinor

    val paidSlots = occurrences.filter { it.status == InstallmentOccurrenceStatus.PAID }
    val paidCount = paidSlots.size
    val paidMinor = paidSlots.sumOf { it.amountMinor }
    val remainingMinor = ((totalMinor ?: 0L) - paidMinor).coerceAtLeast(0L)

    val nextPendingDueAt = occurrences
        .filter { it.status == InstallmentOccurrenceStatus.PENDING }
        .minOfOrNull { it.dueAt }
    val nextDueAt = nextPendingDueAt ?: recurringEntry.nextRunAt

    // A plan is finished once there is nothing left to act on — every slot PAID
    // or SKIPPED — AND the ledger covers the whole plan. That is the same
    // definition the schedule uses to disable a settled rule, so the two can
    // never disagree about whether a plan is over.
    // plan. A partial ledger (a restored or half-synced plan) must never read ALL
    // SETTLED while money is still owed, and a stored status must not either: it
    // is only trusted when no ledger exists to check it against.
    val ledgerComplete = occurrences.isNotEmpty() &&
        nextPendingDueAt == null &&
        (totalCount <= 0 || occurrences.size >= totalCount)

    val planStatus = recurringEntry.installmentStatus
    val isDone = planStatus == InstallmentStatus.CANCELLED ||
        ledgerComplete ||
        (occurrences.isEmpty() && planStatus == InstallmentStatus.COMPLETED)
    val accent = when {
        !recurringEntry.isEnabled -> BudgetAccent.Disabled
        isDone -> BudgetAccent.Primary
        else -> recurringAccent(
            isEnabled = true,
            frequency = recurringEntry.frequency,
            nextDueAt = nextDueAt,
            referenceTime = referenceTime
        )
    }

    // An unsettled slot past its due date reads OVERDUE for the badge — the
    // same derivation the ledger uses; it is never persisted.
    val hasOverdueSlot = occurrences.any {
        it.status == InstallmentOccurrenceStatus.PENDING && it.dueAt < referenceTime
    }

    val perAmount = perMinor?.toMajorUnits() ?: transaction.amount
    val remainingLabel = formatCurrencyValue(remainingMinor.toMajorUnits(), currencyId, amountFormatPreferences)
    val dueLabel = when {
        isDone -> UiText.res(R.string.label_all_settled)
        hasOverdueSlot -> UiText.res(R.string.label_emis_overdue)
        else -> dueLabelFor(nextDueAt, referenceTime)
    }
    // "All settled" and "overdue" are not countdowns, so only the relative
    // labels (today / tomorrow / in N days) get the due-soon ink.
    val isDueSoon = !isDone && !hasOverdueSlot && isNearDue(nextDueAt, referenceTime)

    return BudgetRecurringExpenseUi(
        id = recurringEntry.id,
        transactionId = transaction.id,
        title = transaction.note.ifBlank { category.name },
        amountLabel = "${formatCurrencyValue(perAmount, currencyId, amountFormatPreferences)} / ${recurringEntry.frequency.periodUnit}",
        categoryLabel = category.name.uppercase(Locale.getDefault()),
        frequency = recurringEntry.frequency,
        frequencyLabel = recurringEntry.frequency.label.uppercase(Locale.getDefault()),
        repeatCount = totalCount,
        currentInstallment = paidCount,
        totalInstallments = totalCount,
        sourceDateLabel = UiText.res(R.string.format_started_date, recurringDateFormatter.format(Date(transaction.createdAt))),
        dueLabel = dueLabel,
        isDueSoon = isDueSoon,
        dueAmountLabel = formatCurrencyValue(perAmount, currencyId, amountFormatPreferences),
        icon = category.icon,
        colorHex = category.colorHex,
        categoryId = category.id,
        accent = accent,
        nextDueAt = nextDueAt,
        isEnabled = recurringEntry.isEnabled,
        notificationsEnabled = recurringEntry.notificationsEnabled,
        isInstallment = true,
        recurringType = RecurringType.INSTALLMENT,
        installmentTotalAmount = totalMinor?.toMajorUnits() ?: (perAmount * totalCount),
        installmentPerAmount = perAmount,
        installmentPaidCount = paidCount,
        installmentRemainingLabel = remainingLabel,
        installmentProgressFraction = if (totalCount <= 0) 0f
        else (paidCount.toFloat() / totalCount).coerceIn(0f, 1f),
        isArchived = recurringEntry.isArchived || isDone,
        isCompleted = isDone,
        installmentPlanStatus = if (isDone) InstallmentStatus.COMPLETED else planStatus,
        firstDueAt = occurrences.minOfOrNull { it.dueAt } ?: recurringEntry.nextRunAt,
        slots = occurrences.sortedBy { it.installmentIndex }.map { occurrence ->
            InstallmentSlotUi(
                id = occurrence.id,
                index = occurrence.installmentIndex,
                dueAt = occurrence.dueAt,
                amountLabel = formatCurrencyValue(
                    occurrence.amountMinor.toMajorUnits(), currencyId, amountFormatPreferences
                ),
                status = occurrence.statusAt(referenceTime),
                paidAt = occurrence.paidAt
            )
        }
    )
}private fun recurringAccent(
    isEnabled: Boolean,
    frequency: RecurringFrequency,
    nextDueAt: Long,
    referenceTime: Long
): BudgetAccent {
    if (!isEnabled) return BudgetAccent.Disabled
    
    val diffDays = ((startOfDay(nextDueAt) - startOfDay(referenceTime)) / DAY_IN_MILLIS).toInt()
    if (diffDays <= 0) return BudgetAccent.Overspent // Urgent/Today
    if (diffDays <= 3) return BudgetAccent.Warning  // Soon
    
    return when (frequency) {
        RecurringFrequency.Daily -> BudgetAccent.Daily
        RecurringFrequency.Weekly -> BudgetAccent.Warning
        RecurringFrequency.Monthly -> BudgetAccent.Primary
        RecurringFrequency.Yearly -> BudgetAccent.Yearly
    }
}

private fun categoryAccent(progress: Float): BudgetAccent {
    return when {
        progress > 1f -> BudgetAccent.Overspent
        progress >= 0.85f -> BudgetAccent.Warning
        else -> BudgetAccent.Primary
    }
}

private fun resolveAnchorMonthStart(transactions: List<Transaction>, monthStartDay: Int = 1): Long {
    return startOfMonth(System.currentTimeMillis(), monthStartDay)
}

private fun calculateNextInstallmentInfo(
    baseTimestamp: Long,
    frequency: RecurringFrequency,
    referenceTime: Long
): Pair<Long, Int> {
    val baseCalendar = Calendar.getInstance().apply {
        timeInMillis = baseTimestamp
    }

    val nextCalendar = Calendar.getInstance().apply {
        timeInMillis = baseTimestamp
    }

    var index = 1

    // If the base transaction itself is in the future or exactly now, its index is 1
    // and the next due date is the base date.
    // However, usually baseTimestamp is the "first" occurrence that already happened.
    // The user wants to see "1 out of 6" when the first one is added.
    // In our UI, "currentInstallment" seems to represent the NEXT one to be paid,
    // or the one currently being tracked.

    // If we want "1 out of 6" immediately after adding, and it represents the *next* due:
    // Then if nextCalendar (base) <= referenceTime, it means the base one is 'processed' (or is the current one).

    // Let's adjust the logic:
    // Installment 1 is at baseTimestamp.
    // If baseTimestamp > referenceTime, then next is installment 1 at baseTimestamp.
    // If baseTimestamp <= referenceTime, then installment 1 is "done", and we look for installment 2.

    while (nextCalendar.timeInMillis <= referenceTime) {
        when (frequency) {
            RecurringFrequency.Daily -> {
                nextCalendar.add(Calendar.DAY_OF_YEAR, 1)
            }
            RecurringFrequency.Weekly -> {
                nextCalendar.add(Calendar.WEEK_OF_YEAR, 1)
            }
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
        index++
    }

    // If the user says "it shows 2 out of 6 but i only added the first main transaction",
    // and our logic currently results in index=2 because baseTimestamp <= referenceTime (which is true for a newly added transaction),
    // then 'index' represents the next upcoming installment.
    // To show "1 out of 6", we should probably subtract 1 if we consider the 'currently active' installment
    // or the one that was just created.

    // However, if the UI says "1/6", it usually means "we are on the 1st installment".
    // If the loop ran once, index became 2.
    // If the user expects 1, then we should return index - 1.

    return nextCalendar.timeInMillis to (index - 1).coerceAtLeast(1)
}
/** Past a week the card shows a calendar date instead of a countdown. */
private const val NEAR_DUE_DAYS = 6

private fun daysUntil(nextDueAt: Long, referenceTime: Long): Int =
    ((startOfDay(nextDueAt) - startOfDay(referenceTime)) / DAY_IN_MILLIS).toInt()

/** True while [dueLabelFor] would render a relative countdown (today through in 6 days). */
private fun isNearDue(nextDueAt: Long, referenceTime: Long): Boolean =
    daysUntil(nextDueAt, referenceTime) <= NEAR_DUE_DAYS

private fun dueLabelFor(
    nextDueAt: Long,
    referenceTime: Long
): UiText {
    val diffDays = daysUntil(nextDueAt, referenceTime)
    return when {
        diffDays <= 0 -> UiText.res(R.string.label_due_today)
        diffDays == 1 -> UiText.res(R.string.label_due_tomorrow)
        diffDays in 2..6 -> UiText.res(R.string.format_due_in_days, diffDays)
        else -> UiText.res(R.string.format_next_due, dueFormatter.format(Date(nextDueAt)).uppercase(Locale.getDefault()))
    }
}

private fun startOfMonth(timestamp: Long, monthStartDay: Int = 1): Long =
    com.mknlabs.expensetracker.utils.CustomMonthUtils.getStartOfCustomMonth(timestamp, monthStartDay)

private fun endOfMonth(timestamp: Long, monthStartDay: Int = 1): Long =
    com.mknlabs.expensetracker.utils.CustomMonthUtils.getEndOfCustomMonth(timestamp, monthStartDay)

private fun addMonths(timestamp: Long, months: Int, monthStartDay: Int = 1): Long {
    return Calendar.getInstance().apply {
        timeInMillis = timestamp
        add(Calendar.MONTH, months)
    }.let { startOfMonth(it.timeInMillis, monthStartDay) }
}

private fun startOfDay(timestamp: Long): Long {
    return Calendar.getInstance().apply {
        timeInMillis = timestamp
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

private fun Budget.toBudgetEntry(): BudgetEntry {
    return BudgetEntry(
        id = id,
        categoryId = categoryId,
        categoryIds = effectiveCategoryIds,
        name = name,
        period = period,
        monthStart = monthStart,
        limitAmount = limitAmount,
        editCount = editCount
    )
}

private const val DAY_IN_MILLIS = 24L * 60L * 60L * 1000L
private val monthFormatter = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
private val shortMonthFormatter = SimpleDateFormat("MMM", Locale.getDefault())
private val recurringDateFormatter = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
private val dueFormatter = SimpleDateFormat("dd MMM", Locale.getDefault())

private fun shortMonthTitle(timestamp: Long): String {
    val raw = shortMonthFormatter.format(Date(timestamp))
    return raw.replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
    }
}
