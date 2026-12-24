package com.mknlabs.expensetracker.ai

import android.os.SystemClock
import com.mknlabs.expensetracker.ai.cloud.AiGatewayException
import com.mknlabs.expensetracker.ai.cloud.AiParseContract
import com.mknlabs.expensetracker.ai.cloud.AiParseRequest
import com.mknlabs.expensetracker.ai.cloud.AiParseResponse
import com.mknlabs.expensetracker.ai.cloud.AiParsedTransaction
import com.mknlabs.expensetracker.ai.cloud.DynamicLlmApi
import com.mknlabs.expensetracker.ai.cloud.GatekeeperApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Single client entry point for AI parsing. The UI and ViewModels never know whether a
 * request ran in "direct" mode (device calls the free provider) or "proxy" mode.
 *
 * - Fail closed: no provider call without an allowed /authorize response.
 * - One in-flight request at a time, and at least 1100 ms between requests.
 * - Direct failures trigger a best-effort refund so the daily credit is not lost.
 * - The user's backend auth token is sent only to our backend, never to the provider.
 */
@Singleton
class AiRepository @Inject constructor(
    private val gatekeeperApi: GatekeeperApi,
    private val dynamicLlmApi: DynamicLlmApi,
) {

    private val inFlight = Mutex()
    private val lastRequestAt = AtomicLong(0L)

    suspend fun parseExpenseText(request: AiParseRequest): AiParseResponse {
        if (!inFlight.tryLock()) {
            throw AiGatewayException(AiGatewayException.Reason.Busy)
        }
        try {
            val waitMs = COOLDOWN_MS - (SystemClock.elapsedRealtime() - lastRequestAt.get())
            if (waitMs > 0) delay(waitMs)

            val auth = gatekeeperApi.authorize(
                locale = request.locale,
                currency = request.currency,
                expenseCategories = request.expenseCategories,
                incomeCategories = request.incomeCategories,
                paymentMethods = request.paymentMethods,
            )
            if (!auth.allowed) {
                throw AiGatewayException(AiGatewayException.Reason.Maintenance)
            }
            val mode = auth.mode.trim().lowercase()
            if (mode != MODE_DIRECT && mode != MODE_PROXY) {
                refundQuietly()
                throw AiGatewayException(AiGatewayException.Reason.InvalidResponse)
            }
            if (auth.endpoint.toHttpUrlOrNull() == null || auth.model.isBlank()) {
                refundQuietly()
                throw AiGatewayException(AiGatewayException.Reason.InvalidResponse)
            }

            val messages = buildMessages(auth.systemInstruction, request)
            val bearerToken = if (mode == MODE_PROXY) gatekeeperApi.userToken() else null

            val content = try {
                dynamicLlmApi.chatCompletion(
                    endpoint = auth.endpoint,
                    model = auth.model,
                    messages = messages,
                    bearerToken = bearerToken,
                )
            } catch (error: AiGatewayException) {
                if (mode == MODE_DIRECT) refundQuietly()
                throw error
            }

            val transactions = try {
                parseTransactions(content, request)
            } catch (error: AiGatewayException) {
                if (mode == MODE_DIRECT) refundQuietly()
                throw error
            }

            // A transaction array (or an empty array) is a successful parse and keeps the
            // charged credit. Only failures above are refunded.
            return AiParseResponse(
                transactions = transactions,
                totalDetected = transactions.size,
                isPro = auth.isPro,
            )
        } finally {
            lastRequestAt.set(SystemClock.elapsedRealtime())
            inFlight.unlock()
        }
    }

    suspend fun transcribeAudio(audioBase64: String, mimeType: String): String {
        return gatekeeperApi.transcribe(audioBase64, mimeType)
    }

    private suspend fun refundQuietly() {
        runCatching { gatekeeperApi.refund() }
    }

    private fun buildMessages(systemInstruction: String, request: AiParseRequest): List<Pair<String, String>> {
        val time = AiParseContract.localTimeContext()
        val date = time["localDate"] as? String ?: ""
        val clock = time["localTime"] as? String ?: ""
        val offsetMinutes = (time["utcOffsetMinutes"] as? Number)?.toInt() ?: 0
        val zoneId = (time["timeZoneId"] as? String).orEmpty()
        val sign = if (offsetMinutes < 0) "-" else "+"
        val absOffset = abs(offsetMinutes)
        val offsetLabel = "UTC$sign${String.format("%02d:%02d", absOffset / 60, absOffset % 60)}"
        val zoneSuffix = if (zoneId.isNotBlank()) ", $zoneId" else ""
        val userBlock = buildString {
            appendLine("Current local date/time: $date $clock ($offsetLabel$zoneSuffix)")
            appendLine("User locale: ${request.locale}")
            appendLine("User currency: ${request.currency}")
            appendLine("User input:")
            append(request.text.trim())
        }
        return listOf(
            "system" to systemInstruction,
            "user" to userBlock,
        )
    }

    /** Mirrors the server validator so a malformed or out-of-list model reply is rejected. */
    private fun parseTransactions(content: String, request: AiParseRequest): List<AiParsedTransaction> {
        val root = stripToJsonObject(content)
        val rootKeys = root.keys().asSequence().toSet()
        if (rootKeys != setOf("transactions")) invalid()
        val rows = root.optJSONArray("transactions") ?: invalid()

        val expense = nameSet(request.expenseCategories.ifEmpty { AiParseContract.FALLBACK_EXPENSE_CATEGORIES })
        val income = nameSet(request.incomeCategories.ifEmpty { AiParseContract.FALLBACK_INCOME_CATEGORIES })
        val payment = nameSet(request.paymentMethods.ifEmpty { AiParseContract.FALLBACK_PAYMENT_METHODS })

        val out = ArrayList<AiParsedTransaction>(rows.length())
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: invalid()
            val keys = row.keys().asSequence().toSet()
            if (keys.size !in 5..7 || !AiParseContract.ALLOWED_TRANSACTION_KEYS.containsAll(keys)) invalid()

            val amount = (row.opt("amount") as? Number)?.toDouble() ?: invalid()
            if (!amount.isFinite()) invalid()
            val typeId = (row.opt("type_id") as? Number)?.toInt() ?: invalid()
            if (typeId != AiParseContract.TYPE_INCOME && typeId != AiParseContract.TYPE_EXPENSE) invalid()
            if (row.opt("note") !is String) invalid()
            if (row.opt("category") !is String) invalid()
            if (row.opt("payment_method") !is String) invalid()

            val categoryKey = (row.optString("category")).trim().lowercase()
            val paymentKey = (row.optString("payment_method")).trim().lowercase()
            val canonicalCategory = (if (typeId == AiParseContract.TYPE_INCOME) income else expense)[categoryKey]
                ?: invalid()
            val canonicalPayment = payment[paymentKey] ?: invalid()
            val createdAt = AiParseContract.createdAtToEpochMillis(
                row.opt("created_at"),
                row.opt("time_format"),
            )

            out.add(
                AiParsedTransaction(
                    amount = amount,
                    category = canonicalCategory,
                    paymentMethod = canonicalPayment,
                    note = row.optString("note"),
                    typeId = typeId,
                    createdAt = createdAt,
                )
            )
        }
        return out
    }

    private fun stripToJsonObject(text: String): JSONObject {
        val trimmed = text.trim()
        val fence = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE).find(trimmed)
        val body = fence?.groupValues?.getOrNull(1)?.trim() ?: trimmed
        val start = body.indexOf('{')
        val end = body.lastIndexOf('}')
        if (start < 0 || end <= start) invalid()
        return runCatching { JSONObject(body.substring(start, end + 1)) }.getOrElse { invalid() }
    }

    private fun nameSet(list: List<String>): Map<String, String> {
        val map = HashMap<String, String>(list.size)
        for (name in list) {
            map[name.trim().lowercase()] = name
        }
        return map
    }

    private fun invalid(): Nothing {
        throw AiGatewayException(AiGatewayException.Reason.InvalidResponse)
    }

    private companion object {
        const val COOLDOWN_MS = 1100L
        const val MODE_DIRECT = "direct"
        const val MODE_PROXY = "proxy"
    }
}
