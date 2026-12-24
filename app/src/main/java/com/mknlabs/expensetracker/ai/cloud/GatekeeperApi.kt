package com.mknlabs.expensetracker.ai.cloud

import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Calls our own backend gatekeeper (authorize, refund) and the voice fallback
 * transcription callable. The user's auth token goes ONLY to these endpoints.
 */
@Singleton
class GatekeeperApi @Inject constructor() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance("us-central1")

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private suspend fun backendHeaders(): Map<String, String> {
        val user = FirebaseAuth.getInstance().currentUser
            ?: throw AiGatewayException(AiGatewayException.Reason.Unauthorized)
        val idToken = user.getIdToken(false).await().token
            ?: throw AiGatewayException(AiGatewayException.Reason.Unauthorized)
        val appCheckToken = try {
            FirebaseAppCheck.getInstance().getAppCheckToken(false).await().token
        } catch (error: Exception) {
            throw AiGatewayException(AiGatewayException.Reason.Unauthorized, error)
        }
        if (appCheckToken.isNullOrBlank()) {
            throw AiGatewayException(AiGatewayException.Reason.Unauthorized)
        }
        return mapOf(
            "Authorization" to "Bearer $idToken",
            "X-Firebase-AppCheck" to appCheckToken,
        )
    }

    suspend fun authorize(
        locale: String,
        currency: String,
        expenseCategories: List<String>,
        incomeCategories: List<String>,
        paymentMethods: List<String>,
    ): AuthorizeResponse = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("locale", locale)
            .put("currency", currency)
            .put("expenseCategories", JSONArray(expenseCategories))
            .put("incomeCategories", JSONArray(incomeCategories))
            .put("paymentMethods", JSONArray(paymentMethods))
            .toString()
        val request = Request.Builder()
            .url("$BACKEND_BASE/api/ai/authorize")
            .post(payload.toRequestBody(jsonMediaType))
            .apply { backendHeaders().forEach { (key, value) -> header(key, value) } }
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(body) }.getOrNull()
            if (response.code == 200 && json != null && json.optBoolean("allowed", false)) {
                return@withContext AuthorizeResponse(
                    allowed = true,
                    mode = json.optString("mode"),
                    endpoint = json.optString("endpoint"),
                    model = json.optString("model"),
                    remaining = json.optInt("remaining"),
                    limit = json.optInt("limit"),
                    isPro = json.optBoolean("isPro", false),
                    systemInstruction = json.optString("systemInstruction"),
                )
            }
            val reason = json?.optString("reason").orEmpty()
            val mapped = when {
                reason == "limit_reached" || response.code == 429 ->
                    AiGatewayException.Reason.DailyLimit
                reason == "account_blocked" || response.code == 403 ->
                    AiGatewayException.Reason.Blocked
                reason == "unauthorized" || response.code == 401 ->
                    AiGatewayException.Reason.Unauthorized
                else -> AiGatewayException.Reason.Maintenance
            }
            throw AiGatewayException(mapped)
        }
    }

    /** Best-effort refund when a direct provider call failed. Never throws. */
    suspend fun refund() {
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("$BACKEND_BASE/api/ai/refund")
                    .post("{}".toRequestBody(jsonMediaType))
                    .apply { backendHeaders().forEach { (key, value) -> header(key, value) } }
                    .build()
                client.newCall(request).execute().use { it.body?.string() }
            }
        }
    }

    /** The user's Firebase ID token, used only for proxy mode requests to our backend. */
    suspend fun userToken(): String {
        val user = FirebaseAuth.getInstance().currentUser
            ?: throw AiGatewayException(AiGatewayException.Reason.Unauthorized)
        return user.getIdToken(false).await().token
            ?: throw AiGatewayException(AiGatewayException.Reason.Unauthorized)
    }

    /** Groq Whisper fallback through the server callable. Returns the transcript. */
    suspend fun transcribe(audioBase64: String, mimeType: String): String {
        val result = try {
            functions
                .getHttpsCallable("aiTranscribe")
                .call(mapOf("audioBase64" to audioBase64, "mimeType" to mimeType))
                .await()
        } catch (error: Exception) {
            throw AiGatewayException(AiGatewayException.Reason.ProviderFailed, error)
        }
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<*, *> ?: emptyMap<String, Any>()
        return (data["text"] as? String)?.trim().orEmpty()
    }

    private companion object {
        const val BACKEND_BASE = "https://expense-tracker-2ea00.web.app"
    }
}
