package com.mknlabs.expensetracker.data.local.room.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import com.mknlabs.expensetracker.data.local.room.entities.TransactionEntity
import com.mknlabs.expensetracker.data.local.room.query.HomeRecentTransactionRow
import com.mknlabs.expensetracker.data.local.room.query.HomeSummaryRow
import com.mknlabs.expensetracker.data.local.room.query.RangeSummaryRow
import com.mknlabs.expensetracker.data.local.room.query.TransactionTotalsRow
import com.mknlabs.expensetracker.data.local.room.query.TopCategoryRow
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {

    @Query("SELECT * FROM transactions WHERE is_deleted = 0 ORDER BY occurred_at DESC")
    fun observeActiveTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE is_deleted = 0 ORDER BY occurred_at DESC")
    suspend fun getActiveTransactions(): List<TransactionEntity>

    @Query(
        """
        SELECT * FROM transactions
        WHERE is_deleted = 0
          AND occurred_at >= :startMillis
          AND occurred_at < :endMillis
        """
    )
    suspend fun getInRange(startMillis: Long, endMillis: Long): List<TransactionEntity>

    /** Live transactions drawn from one fund, newest first (fund detail screen). */
    @Query("SELECT * FROM transactions WHERE fund_id = :fundId AND is_deleted = 0 ORDER BY occurred_at DESC")
    fun observeTransactionsByFund(fundId: String): Flow<List<TransactionEntity>>

    /**
     * The income row a fund was created with (the money arriving), which is what has to be
     * restated when the fund's amount changes. Income type only, so it can never pick up a
     * spending row that happens to share the fund.
     */
    @Query("SELECT * FROM transactions WHERE fund_id = :fundId AND transaction_type_id = 1 AND is_deleted = 0")
    suspend fun getLinkedIncomeByFund(fundId: String): List<TransactionEntity>

    // ============================================================================
    // Paging 3
    //
    // One dynamic query drives the Transactions screen. The repository builds the
    // WHERE clause (period, search, type/category/payment/amount filters) and the
    // ORDER BY, so filtering, sorting and counting all happen in SQLite and stay
    // consistent across pages.
    // ============================================================================

    /**
     * Paging 3: active transactions matching the repository-built query.
     * `observedEntities` lets Room invalidate the paging stream automatically
     * whenever the transactions table changes.
     */
    @RawQuery(observedEntities = [TransactionEntity::class])
    fun getTransactionsPagingSource(query: SupportSQLiteQuery): PagingSource<Int, TransactionEntity>

    /** Ids of every active transaction matching the query (for "select all in view"). */
    @RawQuery(observedEntities = [TransactionEntity::class])
    suspend fun getTransactionIds(query: SupportSQLiteQuery): List<String>

    /**
     * Income, expense and row count for every active transaction matching the
     * query — not just the pages Paging has loaded.
     *
     * Observed, so the summary card and "select all N in this view" are re-derived
     * whenever the transactions table changes (add / edit / delete / sync).
     */
    @RawQuery(observedEntities = [TransactionEntity::class])
    fun observeTransactionTotals(query: SupportSQLiteQuery): Flow<TransactionTotalsRow>

    /** Check whether any active transaction exists in a time range. */
    @Query("""
        SELECT EXISTS(
            SELECT 1 FROM transactions
            WHERE is_deleted = 0
              AND occurred_at >= :startMillis
              AND occurred_at < :endMillis
            LIMIT 1
        )
    """)
    suspend fun hasTransactionsInRange(startMillis: Long, endMillis: Long): Boolean

    @Query("SELECT * FROM transactions")
    suspend fun getAllTransactions(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TransactionEntity?

    /** Income sum for an explicit id set (multi-select summary). */
    @Query("""
        SELECT COALESCE(SUM(CASE WHEN transaction_type_id = 1 THEN amount_minor ELSE 0 END), 0)
        FROM transactions
        WHERE is_deleted = 0 AND id IN (:ids)
    """)
    suspend fun sumIncomeMinorByIds(ids: List<String>): Long

    /** Expense sum for an explicit id set (multi-select summary). */
    @Query("""
        SELECT COALESCE(SUM(CASE WHEN transaction_type_id = 2 THEN amount_minor ELSE 0 END), 0)
        FROM transactions
        WHERE is_deleted = 0 AND id IN (:ids)
    """)
    suspend fun sumExpenseMinorByIds(ids: List<String>): Long

    /**
     * Every live transaction a recurring rule's schedule generated, oldest
     * occurrence first. Ordered by `created_at`, which is the schedule date the
     * worker stamped on each occurrence; its deterministic id
     * (`"{ruleId}_{createdAt}"`) is the same date.
     *
     * Used to resume a plan over payments that already exist: a plain recurring
     * rule converted to installments adopts these as its first settled slots.
     */
    @Query(
        """
        SELECT * FROM transactions
        WHERE source_recurring_rule_id = :ruleId AND is_deleted = 0
        ORDER BY created_at ASC
        """
    )
    suspend fun getLiveByRecurringRule(ruleId: String): List<TransactionEntity>

    /**
     * Duplicate check for Smart SMS imports (plan D7): true when a transaction
     * with the same amount and SMS timestamp is already imported.
     *
     * Only active rows count — a soft-deleted transaction does NOT block
     * re-import (the user removed it deliberately, so a re-delivered SMS
     * re-imports; plan §9 accepted trade-off).
     */
    @Query(
        """
        SELECT EXISTS(
            SELECT 1
            FROM transactions
            WHERE amount_minor = :amountMinor
              AND created_at = :createdAt
              AND is_deleted = 0
            LIMIT 1
        )
        """
    )
    suspend fun existsByAmountAndTimestamp(amountMinor: Long, createdAt: Long): Boolean

    @Query(
        """
        SELECT
            COALESCE(
                SUM(
                    CASE
                        WHEN transaction_type_id = 1
                         AND occurred_at >= :currentMonthStartMillis
                         AND occurred_at <= :currentMonthEndMillis
                        THEN amount_minor
                        ELSE 0
                    END
                ),
                0
            ) AS income_minor,
            COALESCE(
                SUM(
                    CASE
                        WHEN transaction_type_id != 1
                         AND occurred_at >= :currentMonthStartMillis
                         AND occurred_at <= :currentMonthEndMillis
                        THEN amount_minor
                        ELSE 0
                    END
                ),
                0
            ) AS expense_minor,
            COALESCE(
                SUM(
                    CASE
                        WHEN transaction_type_id = 2
                         AND occurred_at >= :todayStartMillis
                         AND occurred_at <= :todayEndMillis
                        THEN amount_minor
                        ELSE 0
                    END
                ),
                0
            ) AS highlighted_expense_minor,
            COALESCE(
                SUM(
                    CASE
                        WHEN transaction_type_id = 1
                         AND occurred_at >= :previousMonthStartMillis
                         AND occurred_at <= :previousMonthEndMillis
                        THEN amount_minor
                        ELSE 0
                    END
                ),
                0
            ) AS previous_month_income_minor,
            COALESCE(
                SUM(
                    CASE
                        WHEN transaction_type_id != 1
                         AND occurred_at >= :previousMonthStartMillis
                         AND occurred_at <= :previousMonthEndMillis
                        THEN amount_minor
                        ELSE 0
                    END
                ),
                0
            ) AS previous_month_expense_minor
        FROM transactions
        WHERE is_deleted = 0
        """
    )
    fun observeHomeSummary(
        currentMonthStartMillis: Long,
        currentMonthEndMillis: Long,
        previousMonthStartMillis: Long,
        previousMonthEndMillis: Long,
        todayStartMillis: Long,
        todayEndMillis: Long
    ): Flow<HomeSummaryRow>

    @Query(
        """
        SELECT
            t.id,
            t.note,
            t.amount_minor,
            t.occurred_at,
            t.created_at,
            t.updated_at,
            t.transaction_type_id,
            t.category_id,
            t.payment_method_id,
            t.is_deleted,
            t.sync_state,
            t.content_hash,
            t.source_recurring_rule_id,
            t.fund_id,
            COALESCE(pm.name, '') AS payment_method_name
        FROM transactions t
        LEFT JOIN payment_methods pm
            ON pm.id = t.payment_method_id
        WHERE t.is_deleted = 0
        ORDER BY t.occurred_at DESC
        LIMIT :limit
        """
    )
    fun observeRecentTransactions(limit: Int): Flow<List<HomeRecentTransactionRow>>

    @Query("SELECT COUNT(*) FROM transactions WHERE is_deleted = 0")
    fun observeActiveTransactionCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM transactions WHERE is_deleted = 0")
    suspend fun countActive(): Int

    /** Today's total expense in minor units, for the widget. */
    @Query("""
        SELECT COALESCE(SUM(amount_minor), 0)
        FROM transactions
        WHERE is_deleted = 0
          AND transaction_type_id != 1
          AND strftime('%Y-%m-%d', occurred_at / 1000, 'unixepoch', 'localtime') = :dayStr
    """)
    suspend fun getTodayExpenseMinor(dayStr: String): Long

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun countAll(): Int

    @Query(
        """
        SELECT COALESCE(SUM(amount_minor), 0)
        FROM transactions
        WHERE category_id = :categoryId
          AND is_deleted = 0
          AND transaction_type_id = 2
          AND strftime('%Y-%m', occurred_at / 1000, 'unixepoch', 'localtime') = :monthStr
        """
    )
    suspend fun getMonthlyCategorySpending(categoryId: Int, monthStr: String): Long

    @Query(
        """
        SELECT COUNT(*)
        FROM transactions
        WHERE is_deleted = 0
          AND strftime('%Y-%m-%d', occurred_at / 1000, 'unixepoch', 'localtime') = :dayStr
        """
    )
    suspend fun getTodayTransactionCount(dayStr: String): Int

    /** Income + expense totals for a timestamp range (weekly summary). */
    @Query(
        """
        SELECT
            COALESCE(SUM(CASE WHEN transaction_type_id = 1 THEN amount_minor ELSE 0 END), 0) AS income_minor,
            COALESCE(SUM(CASE WHEN transaction_type_id != 1 THEN amount_minor ELSE 0 END), 0) AS expense_minor
        FROM transactions
        WHERE is_deleted = 0
          AND occurred_at >= :startMillis
          AND occurred_at < :endMillis
        """
    )
    suspend fun getRangeSummary(startMillis: Long, endMillis: Long): RangeSummaryRow

    /** Highest-spending expense category in a timestamp range (weekly summary). */
    @Query(
        """
        SELECT category_id, SUM(amount_minor) AS total_minor
        FROM transactions
        WHERE is_deleted = 0
          AND transaction_type_id != 1
          AND occurred_at >= :startMillis
          AND occurred_at < :endMillis
        GROUP BY category_id
        ORDER BY total_minor DESC
        LIMIT 1
        """
    )
    suspend fun getTopExpenseCategory(startMillis: Long, endMillis: Long): TopCategoryRow?

    @Upsert
    suspend fun upsert(transaction: TransactionEntity)

    @Upsert
    suspend fun upsertAll(transactions: List<TransactionEntity>)

    @Query("UPDATE transactions SET is_deleted = 1, sync_state = :syncState, updated_at = :updatedAt WHERE id = :id")
    suspend fun softDelete(id: String, syncState: String, updatedAt: Long)

    @Query("UPDATE transactions SET is_deleted = 0, sync_state = :syncState, updated_at = :updatedAt WHERE id = :id")
    suspend fun restore(id: String, syncState: String, updatedAt: Long)

    @Query(
        """
        UPDATE transactions
        SET source_recurring_rule_id = :sourceRecurringRuleId,
            content_hash = :contentHash,
            sync_state = :syncState,
            updated_at = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateRecurringSourceReference(
        id: String,
        sourceRecurringRuleId: String?,
        contentHash: String?,
        syncState: String,
        updatedAt: Long
    )

    @Query("SELECT * FROM transactions WHERE sync_state != 'SYNCED'")
    suspend fun getUnsynced(): List<TransactionEntity>

    @Query("UPDATE transactions SET sync_state = :syncState WHERE id IN (:ids)")
    suspend fun updateSyncStates(ids: List<String>, syncState: String)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()

    @Query("DELETE FROM transactions WHERE is_deleted = 1 AND sync_state = 'SYNCED' AND updated_at < :threshold")
    suspend fun purgeOldDeleted(threshold: Long)
}
