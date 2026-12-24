package com.mknlabs.expensetracker.ai.cloud

import kotlinx.coroutines.Dispatchers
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
 * OpenAI-compatible chat completion call to a runtime URL supplied by /authorize.
 * No provider URL or model is hardcoded here. The bearer token is attached ONLY when
 * the caller passes one (proxy mode); in direct mode the user token never reaches the
 * third-party provider.
 */
@Singleton
class DynamicLlmApi @Inject constructor() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun chatCompletion(
        endpoint: String,
        model: String,
        messages: List<Pair<String, String>>,
        bearerToken: String?,
    ): String = withContext(Dispatchers.IO) {
        val messagesArray = JSONArray()
        messages.forEach { (role, content) ->
            messagesArray.put(JSONObject().put("role", role).put("content", content))
        }
        val payload = JSONObject()
            .put("model", model)
            .put("temperature", 0.1)
            .put("response_format", JSONObject().put("type", "json_object"))
            .put("stream", false)
            .put("messages", messagesArray)
            .toString()
        val builder = Request.Builder()
            .url(endpoint)
            .post(payload.toRequestBody(jsonMediaType))
        if (!bearerToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $bearerToken")
        }
        val body = try {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    throw AiGatewayException(AiGatewayException.Reason.ProviderFailed)
                }
                response.body?.string().orEmpty()
            }
        } catch (error: AiGatewayException) {
            throw error
        } catch (error: Exception) {
            throw AiGatewayException(AiGatewayException.Reason.ProviderFailed, error)
        }
        val content = runCatching {
            JSONObject(body)
                .optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
        }.getOrNull().orEmpty()
        if (content.isBlank()) {
            throw AiGatewayException(AiGatewayException.Reason.InvalidResponse)
        }
        content
    }
}
