package com.mknlabs.expensetracker.data.repository

import com.mknlabs.expensetracker.data.local.room.toDomain
import com.mknlabs.expensetracker.data.local.room.toEntity
import com.mknlabs.expensetracker.data.local.room.dao.InstallmentOccurrenceDao
import com.mknlabs.expensetracker.data.local.room.dao.RecurringRuleDao
import com.mknlabs.expensetracker.data.local.room.dao.TransactionDao
import com.mknlabs.expensetracker.data.local.room.entities.InstallmentOccurrenceEntity
import com.mknlabs.expensetracker.domain.repository.RecurringRuleRepository as DomainRecurringRuleRepository
import com.mknlabs.expensetracker.models.InstallmentOccurrence
import com.mknlabs.expensetracker.models.InstallmentOccurrenceStatus
import com.mknlabs.expensetracker.models.InstallmentPlan
import com.mknlabs.expensetracker.models.InstallmentStatus
import com.mknlabs.expensetracker.models.RecurringTransactionRule
import com.mknlabs.expensetracker.models.RecurringType
import com.mknlabs.expensetracker.models.SyncState
import com.mknlabs.expensetracker.utils.RecurringScheduleCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.util.UUID
import javax.inject.Inject

class RecurringRuleRepository @Inject constructor(
    private val dao: RecurringRuleDao,
    private val occurrenceDao: InstallmentOccurrenceDao,
    private val transactionDao: TransactionDao
) : DomainRecurringRuleRepository {

    override fun observeActiveRecurringRules(): Flow<List<RecurringTransactionRule>> {
        return dao.observeActiveRecurringRules().map { entities ->
            entities.map { it.toDomain() }
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun getActiveRules(): List<RecurringTransactionRule> = withContext(Dispatchers.IO) {
        dao.getActiveRules().map { it.toDomain() }
    }

    override suspend fun getActiveByTransactionId(transactionId: String): RecurringTransactionRule? = withContext(Dispatchers.IO) {
        dao.getActiveByTransactionId(transactionId)?.toDomain()
    }

    override suspend fun upsertRule(rule: RecurringTransactionRule): RecurringTransactionRule = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val resolved = rule.copy(
            id = rule.id.ifBlank { UUID.randomUUID().toString() },
            updatedAt = now,
            syncState = SyncState.PENDING_UPLOAD
        )
        dao.upsert(resolved.toEntity())
        resolved
    }

    override suspend fun setEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        dao.updateEnabled(
            id = id,
            enabled = enabled,
            syncState = SyncState.PENDING_UPLOAD.name,
            updatedAt = System.currentTimeMillis()
        )
    }

    override suspend fun setNotificationsEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        dao.updateNotificationsEnabled(
            id = id,
            enabled = enabled,
            syncState = SyncState.PENDING_UPLOAD.name,
            updatedAt = System.currentTimeMillis()
        )
    }

    override suspend fun deleteRule(id: String) = withContext(Dispatchers.IO) {
        dao.softDelete(
            id = id,
            syncState = SyncState.PENDING_DELETE.name,
            updatedAt = System.currentTimeMillis()
        )
    }

    // ── Installment (EMI) plan ──────────────────────────────────────────────

    override fun observeOccurrences(ruleId: String): Flow<List<InstallmentOccurrence>> {
        return occurrenceDao.observeByRule(ruleId).map { entities ->
            entities.map { it.toDomain() }
        }.flowOn(Dispatchers.IO)
    }

    override fun observeAllOccurrences(): Flow<List<InstallmentOccurrence>> {
        return occurrenceDao.observeAll().map { entities ->
            entities.map { it.toDomain() }
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun getOccurrences(ruleId: String): List<InstallmentOccurrence> = withContext(Dispatchers.IO) {
        occurrenceDao.getByRule(ruleId).map { it.toDomain() }
    }

    /**
     * Progress is counted from the settled occurrences (paid or skipped) rather
     * than read from a stored counter, so the plan terms and its progress can
     * never disagree — and a loan completes itself the moment its last
     * installment is settled, with no separate bookkeeping step to be missed.
     */
    override suspend fun getInstallmentPlan(ruleId: String): InstallmentPlan? = withContext(Dispatchers.IO) {
        val rule = dao.getById(ruleId)?.toDomain() ?: return@withContext null
        // REGULAR rules never expose a plan, even though converted-to-REGULAR
        // rules retain their (inert) plan terms so a later conversion loses nothing.
        if (!rule.isInstallment) return@withContext null

        val total = rule.installmentTotalMinor ?: return@withContext null
        val perInstallment = rule.installmentAmountMinor ?: return@withContext null
        val totalCount = rule.installmentTotalCount ?: return@withContext null

        val paid = occurrenceDao.countPaid(ruleId)
        val skipped = occurrenceDao.countSkipped(ruleId)
        val paidAmount = occurrenceDao.sumPaidMinor(ruleId)

        InstallmentPlan(
            totalAmountMinor = total,
            installmentAmountMinor = perInstallment,
            totalInstallments = totalCount,
            paidInstallments = paid,
            skippedInstallments = skipped,
            totalPaidMinor = paidAmount,
            // Clamped: an overpayment (or a plan whose terms were edited down)
            // must never report a negative balance.
            remainingAmountMinor = (total - paidAmount).coerceAtLeast(0L),
            status = when {
                rule.installmentStatus == InstallmentStatus.CANCELLED -> InstallmentStatus.CANCELLED
                // Settled — nothing left to act on — mirrors the schedule's own
                // definition, so a plan whose remaining slots were skipped is
                // finished rather than reported as still running.
                totalCount > 0 && paid + skipped >= totalCount -> InstallmentStatus.COMPLETED
                else -> InstallmentStatus.ACTIVE
            },
            nextDueAt = occurrenceDao.getPendingByRule(ruleId).firstOrNull()?.dueAt
        )
    }

    override suspend fun convertToInstallment(
        ruleId: String,
        totalAmountMinor: Long,
        installmentAmountMinor: Long,
        totalInstallments: Int,
        firstDueAt: Long
    ): RecurringTransactionRule? = withContext(Dispatchers.IO) {
        val existing = dao.getById(ruleId) ?: return@withContext null
        val rule = existing.toDomain()
        val now = System.currentTimeMillis()

        // Any slot this rule had before — including ones soft-deleted by an
        // earlier convertToRegular — so a REGULAR -> INSTALLMENT -> REGULAR ->
        // INSTALLMENT round trip restores paid state instead of resetting it.
        val priorSlots = occurrenceDao.getAllByRuleIncludingDeleted(ruleId)
            .associateBy { it.id }

        // Occurrences the series has already charged, oldest first: the template
        // transaction is occurrence 1 (the payment the rule was created from) and
        // every schedule-generated row follows it.
        //
        // Deliberately REGULAR-only: re-timing an existing plan must keep
        // honoring the caller's firstDueAt and revive its own ledger untouched.
        val template = if (rule.isInstallment) null else {
            transactionDao.getById(rule.transactionId)?.takeIf { !it.isDeleted }
        }
        // Only the schedule's legacy "{ruleId}_{date}" rows are adoptable — a
        // slot's own transaction belongs to its slot and is revived by id above.
        val generated = transactionDao.getLiveByRecurringRule(ruleId)
            .filter { it.id != rule.transactionId && it.id !in priorSlots.keys }
            .sortedBy { it.createdAt }
        // Resuming only applies once the series has actually run: until then this
        // is a brand-new plan and nothing is settled on the user's behalf.
        val resuming = generated.isNotEmpty() && template != null
        // The plan starts where the SERIES started — the rule's own anchor, i.e.
        // the date the recurring rule was created. Not today, and not whichever
        // transaction currently happens to be the template: an edit can repoint
        // that at a newer transaction, which must not re-date the series.
        val seriesAnchor = rule.anchorAt.takeIf { it > 0L } ?: firstDueAt

        // When none of the series' payments can be found — entries the user added
        // by hand, or rows restored from cloud sync without the rule tag — the
        // lookup above is blind, and a plan of unsettled past slots would make the
        // worker charge for months the series already ran through: duplicate
        // payments, announced as fresh additions. The schedule's own record is
        // better evidence in that case: lastRunAt is the occurrence the series last
        // charged, so everything up to and including it was handled. Those slots
        // are settled without a link rather than left owed. With payments in hand
        // the lookup is trusted instead, which is what keeps a payment the user
        // deleted owed rather than marked paid.
        val seriesChargedThrough = if (!rule.isInstallment && template != null && generated.isEmpty()) {
            rule.lastRunAt
        } else {
            null
        }

        // A plan that resumes — by matching payments or by the series' own progress
        // — has to start where the series started, so its slots line up with the
        // months that already happened.
        val planStart = if (resuming || seriesChargedThrough != null) seriesAnchor else firstDueAt

        val dueDates = RecurringScheduleCalculator.occurrencesFrom(
            firstDueAt = planStart,
            frequency = rule.frequency,
            count = totalInstallments,
            baseAnchor = planStart
        )

        // Which transaction recorded which slot, 0-based. Slot 0 is the template:
        // the payment the rule was created from, so it is settled the moment the
        // series has run at all. The rest match by date, because a generated row
        // is stamped at its own occurrence — a payment the user deleted then
        // leaves its slot unsettled rather than shifting every later link by one.
        // If no date lines up at all (stored dates drifted from the rule's own
        // calendar) the series order is used instead, so a rule that has already
        // run always resumes rather than restarting at zero.
        val byDate = generated.associateBy { it.createdAt }
        val adoptedBySlot: Map<Int, String> = when {
            // Blind to the series' payments, but the template is still known: it is
            // the payment the rule was created from, so it records occurrence 1.
            seriesChargedThrough != null ->
                template?.id?.let { mapOf(0 to it) } ?: emptyMap()
            !resuming -> emptyMap()
            dueDates.drop(1).any { byDate.containsKey(it) } -> buildMap {
                template?.id?.let { put(0, it) }
                dueDates.drop(1).forEachIndexed { offset, dueAt ->
                    byDate[dueAt]?.let { put(offset + 1, it.id) }
                }
            }
            else -> (listOfNotNull(template?.id) + generated.map { it.id })
                .take(totalInstallments)
                .mapIndexed { index, id -> index to id }
                .toMap()
        }

        // Clear the whole schedule first, then write back exactly the current
        // plan. This drops slots left over from a longer previous plan while the
        // assoc-by-id above preserves the ones that still apply.
        occurrenceDao.softDeleteByRule(
            ruleId = ruleId,
            syncState = SyncState.PENDING_UPLOAD.name,
            updatedAt = now
        )

        val rows = dueDates.mapIndexed { index, dueAt ->
            val id = InstallmentOccurrence.idFor(ruleId, index + 1)
            val prior = priorSlots[id]
            // Stored slot state always wins; otherwise the slot adopts the
            // payment that recorded this occurrence, when one was found. A slot
            // with no payment left stays unsettled rather than claiming one.
            val adoptedTransactionId = if (prior != null) null else adoptedBySlot[index]
            // Occurrences the regular series already ran through, when their
            // payments cannot be identified (see seriesChargedThrough above).
            val chargedBySeries = seriesChargedThrough != null && dueAt <= seriesChargedThrough
            InstallmentOccurrenceEntity(
                id = id,
                ruleId = ruleId,
                installmentIndex = index + 1,
                dueAt = dueAt,
                amountMinor = installmentAmountMinor,
                // Settled slots are dated at their own occurrence, exactly like
                // the worker's own reconciliation of a due installment.
                paidAt = prior?.paidAt
                    ?: adoptedTransactionId?.let { dueAt }
                    ?: dueAt.takeIf { chargedBySeries },
                status = prior?.status
                    ?: adoptedTransactionId?.let { InstallmentOccurrenceStatus.PAID }
                    ?: if (chargedBySeries) {
                        InstallmentOccurrenceStatus.PAID
                    } else {
                        InstallmentOccurrenceStatus.PENDING
                    },
                transactionId = prior?.transactionId ?: adoptedTransactionId,
                createdAt = prior?.createdAt ?: now,
                updatedAt = now,
                syncState = SyncState.PENDING_UPLOAD,
                isDeleted = false
            )
        }
        occurrenceDao.upsertAll(rows)

        val paidCount = rows.count { it.status == InstallmentOccurrenceStatus.PAID }
        val updated = rule.copy(
            recurringType = RecurringType.INSTALLMENT,
            installmentTotalMinor = totalAmountMinor,
            installmentAmountMinor = installmentAmountMinor,
            installmentTotalCount = totalInstallments,
            installmentStatus = if (totalInstallments > 0 && paidCount >= totalInstallments) {
                InstallmentStatus.COMPLETED
            } else {
                InstallmentStatus.ACTIVE
            },
            updatedAt = now,
            syncState = SyncState.PENDING_UPLOAD
        )
        dao.upsert(updated.toEntity())
        // Adopt the ledger as the schedule: alerts and the worker now follow the
        // plan's next unpaid slot (and a plan created fully-settled, e.g. from
        // revived paid slots, closes itself immediately).
        syncInstallmentSchedule(ruleId)
        dao.getById(ruleId)?.toDomain() ?: updated
    }

    /**
     * Re-derive an installment rule's schedule fields from its slot ledger, so
     * every settlement path (pay / skip / undo / reconcile / conversion) keeps
     * the rule coherent with what is actually owed:
     *
     * - [RecurringTransactionRule.nextRunAt] becomes the earliest PENDING slot —
     *   advance alerts then fire at real slot dates. When nothing is pending the
     *   plan is fully settled: nextRunAt parks on the final slot's (past) date
     *   and the rule disables itself, which is what stops the worker's alert
     *   windows from ever firing for a closed loan.
     * - [RecurringTransactionRule.remainingCount] counts unsettled slots.
     * - [RecurringTransactionRule.lastNotifiedWindowDays] resets whenever the
     *   tracked pending slot changes: the new occurrence starts un-notified,
     *   exactly like the legacy advance loop does.
     * - A rule disabled BY THE SETTLEMENT (remainingCount == 0) is re-enabled
     *   when an undo re-opens a slot; a rule the user muted manually (slots
     *   still pending) is never resurrected.
     *
     * A no-op for REGULAR rules — their schedule fields belong to the worker's
     * advance loop; plan columns retained on a converted-to-REGULAR rule stay
     * inert until it is converted back. The worker never fights this sync: its
     * advance loop cannot start while nextRunAt points at a future slot, and it
     * skips disabled rules entirely once the plan closes.
     */
    private suspend fun syncInstallmentSchedule(ruleId: String) {
        val entity = dao.getById(ruleId) ?: return
        val rule = entity.toDomain()
        if (!rule.isInstallment) return

        val live = occurrenceDao.getByRule(ruleId)
        val pending = live.filter { it.status == InstallmentOccurrenceStatus.PENDING }
        val nextRunAt = pending.minOfOrNull { it.dueAt }
            ?: live.maxOfOrNull { it.dueAt }
            ?: System.currentTimeMillis()
        val settled = pending.isEmpty() && live.isNotEmpty()
        // The stored plan status is derived here, the same way the card derives
        // it from the ledger: a plan whose every slot is settled is COMPLETED,
        // and one that has an open slot again (an undone payment or skip) is
        // ACTIVE. A CANCELLED plan is the user's own decision, never rewritten.
        val totalCount = rule.installmentTotalCount ?: 0
        val planStatus = when {
            rule.installmentStatus == InstallmentStatus.CANCELLED -> InstallmentStatus.CANCELLED
            settled && (totalCount <= 0 || live.size >= totalCount) -> InstallmentStatus.COMPLETED
            pending.isNotEmpty() -> InstallmentStatus.ACTIVE
            else -> rule.installmentStatus
        }
        // Only rewrite the alert marker when the tracked slot actually changed,
        // so the current occurrence's already-fired windows survive.
        val trackedChanged = entity.nextRunAt != nextRunAt
        val synced = rule.copy(
            nextRunAt = nextRunAt,
            remainingCount = pending.size,
            isEnabled = if (settled) false else (rule.isEnabled || entity.remainingCount == 0),
            installmentStatus = planStatus,
            lastNotifiedWindowDays = if (trackedChanged) null else entity.lastNotifiedWindowDays,
            updatedAt = System.currentTimeMillis(),
            syncState = SyncState.PENDING_UPLOAD
        )
        if (synced.nextRunAt != entity.nextRunAt ||
            synced.remainingCount != entity.remainingCount ||
            synced.isEnabled != entity.isEnabled ||
            synced.installmentStatus != entity.installmentStatus ||
            synced.lastNotifiedWindowDays != entity.lastNotifiedWindowDays
        ) {
            dao.upsert(synced.toEntity())
        }
    }

    override suspend fun convertToRegular(ruleId: String): RecurringTransactionRule? = withContext(Dispatchers.IO) {
        val existing = dao.getById(ruleId) ?: return@withContext null
        val rule = existing.toDomain()
        val now = System.currentTimeMillis()

        // Freeze the ledger-derived schedule onto the rule BEFORE the slots go
        // away, so a mid-plan convert-back keeps running as a plain recurring
        // rule from the next unpaid date with the right number of payments left
        // (a fully-settled plan stays closed). Doing this after the soft-delete
        // would read an empty ledger and wrongly close the series.
        syncInstallmentSchedule(ruleId)
        val scheduled = dao.getById(ruleId)?.toDomain() ?: rule

        // Soft-delete the schedule rather than deleting it: the plan terms stay on
        // the rule and the occurrences stay in the table, so converting back is a
        // revive, not a rebuild — no paid state, amount or linked transaction is
        // lost. The template transaction and every generated transaction are
        // untouched either way.
        occurrenceDao.softDeleteByRule(
            ruleId = ruleId,
            syncState = SyncState.PENDING_UPLOAD.name,
            updatedAt = now
        )

        val updated = scheduled.copy(
            recurringType = RecurringType.REGULAR,
            installmentStatus = null,
            updatedAt = now,
            syncState = SyncState.PENDING_UPLOAD
        )
        dao.upsert(updated.toEntity())
        updated
    }

    // ── Installment (EMI) mutations ─────────────────────────────────────────

    override suspend fun payInstallment(
        occurrenceId: String,
        paidAt: Long
    ): InstallmentOccurrence? = withContext(Dispatchers.IO) {
        settleOccurrence(occurrenceId, paidAt)
    }

    override suspend fun payInstallments(occurrenceIds: List<String>, paidAt: Long): Int =
        withContext(Dispatchers.IO) {
            var paid = 0
            occurrenceIds.forEach { id ->
                if (settleOccurrence(id, paidAt) != null) paid++
            }
            paid
        }

    override suspend fun skipInstallment(occurrenceId: String): InstallmentOccurrence? =
        withContext(Dispatchers.IO) {
            val occurrence = occurrenceDao.getById(occurrenceId)
                ?.takeIf { !it.isDeleted && it.status == InstallmentOccurrenceStatus.PENDING }
                ?: return@withContext null
            val now = System.currentTimeMillis()
            occurrenceDao.updateStatus(
                id = occurrenceId,
                status = InstallmentOccurrenceStatus.SKIPPED.name,
                paidAt = null,
                transactionId = null,
                syncState = SyncState.PENDING_UPLOAD.name,
                updatedAt = now
            )
            // The skipped slot leaves the ledger, so the tracked due date moves
            // to the next unsent slot (resetting its alert marker) and the
            // remaining count drops — a plan whose every slot is skipped closes
            // itself rather than alerting forever on money the user waived.
            syncInstallmentSchedule(occurrence.ruleId)
            occurrenceDao.getById(occurrenceId)?.toDomain()
        }
    /**
     * Returns the slot to PENDING, and when it had been paid, soft-deletes the
     * transaction that slot generated (matched by its slot-derived id, so the
     * template and every other slot's transaction are structurally out of
     * reach). Also un-persists an auto-COMPLETED plan — the same
     * paid >= total comparison [getInstallmentPlan] derives with, so the stored
     * status and the derived one can never disagree about an undone plan.
     */
    override suspend fun undoInstallment(occurrenceId: String): InstallmentOccurrence? =
        withContext(Dispatchers.IO) {
            val occurrence = occurrenceDao.getById(occurrenceId)
                ?.takeIf { !it.isDeleted && it.status != InstallmentOccurrenceStatus.PENDING }
                ?: return@withContext null
            val now = System.currentTimeMillis()
            occurrenceDao.updateStatus(
                id = occurrenceId,
                status = InstallmentOccurrenceStatus.PENDING.name,
                paidAt = null,
                transactionId = null,
                syncState = SyncState.PENDING_UPLOAD.name,
                updatedAt = now
            )
            if (occurrence.status == InstallmentOccurrenceStatus.PAID) {
                occurrence.transactionId?.let { transactionId ->
                    transactionDao.softDelete(
                        id = transactionId,
                        syncState = SyncState.PENDING_UPLOAD.name,
                        updatedAt = now
                    )
                }
            }
            // Any undo re-opens a slot, so a plan completed by the settlement
            // just undone must stop claiming completion — including one that
            // was closed by a skip rather than by a payment. It used to be
            // reset only for paid slots, which left a stale COMPLETED behind.
            val reopenedRule = dao.getById(occurrence.ruleId)?.toDomain()
            if (reopenedRule != null && reopenedRule.installmentStatus == InstallmentStatus.COMPLETED) {
                dao.upsert(
                    reopenedRule.copy(
                        installmentStatus = InstallmentStatus.ACTIVE,
                        updatedAt = now,
                        syncState = SyncState.PENDING_UPLOAD
                    ).toEntity()
                )
            }
            // The re-opened slot may be the earliest one again and the plan may
            // have been closed by the settlement we just undid — re-derive the
            // schedule (and re-enable the rule) from the restored ledger.
            syncInstallmentSchedule(occurrence.ruleId)
            occurrenceDao.getById(occurrenceId)?.toDomain()
        }

    override suspend fun reconcileDueInstallments(ruleId: String, now: Long): List<String> =
        withContext(Dispatchers.IO) {
            val dueSlots = occurrenceDao.getPendingByRule(ruleId).filter { it.dueAt <= now }
            if (dueSlots.isEmpty()) return@withContext emptyList()

            // Each slot is dated at its own due date, so the ledger reads as if
            // the payment happened when it was actually due, whatever time the
            // worker ran.
            //
            // Only slots that gained a payment are reported. Settling upserts the
            // slot's own transaction id, so a leftover row from an earlier run
            // would be updated rather than inserted — and counting that as work
            // done made the notification announce transactions it never added.
            var settledCount = 0
            dueSlots.forEach { slot ->
                val alreadyHadAPayment = transactionDao.getById(slot.id) != null
                if (settleOccurrence(slot.id, slot.dueAt) != null && !alreadyHadAPayment) {
                    settledCount++
                }
            }
            if (settledCount == 0) return@withContext emptyList()

            // All slots of one plan share the template transaction's note —
            // load it once for the notification.
            val rule = dao.getById(ruleId)?.toDomain()
            val note = rule?.let { transactionDao.getById(it.transactionId)?.note } ?: ""
            List(settledCount) { note }
        }

    /**
     * Shared pay path: validate -> create the linked transaction -> mark PAID
     * -> persist auto-completion. Null when the slot is missing, soft-deleted,
     * or already settled, which makes the whole operation idempotent under
     * retry (crash after the transaction insert, worker re-run, double tap).
     */
    private suspend fun settleOccurrence(
        occurrenceId: String,
        paidAt: Long
    ): InstallmentOccurrence? {
        val occurrence = occurrenceDao.getById(occurrenceId)
            ?.takeIf { !it.isDeleted && it.status == InstallmentOccurrenceStatus.PENDING }
            ?: return null
        val rule = dao.getById(occurrence.ruleId)?.toDomain() ?: return null
        val template = transactionDao.getById(rule.transactionId) ?: return null
        val now = System.currentTimeMillis()

        // The slot id doubles as the transaction id — deterministic, so a retry
        // upserts the same row instead of duplicating a payment, and it can
        // never collide with the worker's legacy "{ruleId}_{timestamp}" ids.
        transactionDao.upsert(
            template.copy(
                id = occurrence.id,
                amountMinor = occurrence.amountMinor,
                occurredAt = paidAt,
                createdAt = paidAt,
                updatedAt = now,
                isDeleted = false,
                syncState = SyncState.PENDING_UPLOAD,
                sourceRecurringRuleId = rule.id
            )
        )
        markOccurrencePaid(occurrenceId, paidAt, occurrence.id, rule)
        return occurrenceDao.getById(occurrenceId)?.toDomain()
    }

    override suspend fun settleOccurrenceWithTransaction(
        occurrenceId: String,
        transactionId: String,
        paidAt: Long
    ): InstallmentOccurrence? = withContext(Dispatchers.IO) {
        val occurrence = occurrenceDao.getById(occurrenceId)
            ?.takeIf { !it.isDeleted && it.status == InstallmentOccurrenceStatus.PENDING }
            ?: return@withContext null
        val rule = dao.getById(occurrence.ruleId)?.toDomain() ?: return@withContext null
        // Nothing is written to `transactions` here: the payment the user entered
        // already exists (the Add Transaction screen saved it before the plan was
        // materialized), so the slot is only pointed at it.
        markOccurrencePaid(occurrenceId, paidAt, transactionId, rule)
        occurrenceDao.getById(occurrenceId)?.toDomain()
    }

    /**
     * Shared tail of every settlement: flip the slot to PAID against
     * [transactionId], persist auto-completion on the rule, then re-derive the
     * rule's schedule from the ledger (tracked due date, remaining count, alert
     * marker, and closing the series once the last installment is paid).
     */
    private suspend fun markOccurrencePaid(
        occurrenceId: String,
        paidAt: Long,
        transactionId: String,
        rule: RecurringTransactionRule
    ) {
        val now = System.currentTimeMillis()
        occurrenceDao.updateStatus(
            id = occurrenceId,
            status = InstallmentOccurrenceStatus.PAID.name,
            paidAt = paidAt,
            transactionId = transactionId,
            syncState = SyncState.PENDING_UPLOAD.name,
            updatedAt = now
        )

        // Persist completion so the plan's stored status matches the derived one.
        val totalCount = rule.installmentTotalCount
        if (rule.installmentStatus == InstallmentStatus.ACTIVE &&
            totalCount != null && totalCount > 0 &&
            occurrenceDao.countPaid(rule.id) >= totalCount
        ) {
            dao.upsert(
                rule.copy(
                    installmentStatus = InstallmentStatus.COMPLETED,
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                ).toEntity()
            )
        }
        syncInstallmentSchedule(rule.id)
    }
}
