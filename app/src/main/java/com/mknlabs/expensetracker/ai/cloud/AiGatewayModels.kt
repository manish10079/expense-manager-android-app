package com.mknlabs.expensetracker.ai.cloud

/**
 * Typed failures from the AI gateway. ViewModels map these to user-facing outcomes
 * without knowing whether the request ran in direct or proxy mode.
 */
class AiGatewayException(
    val reason: Reason,
    cause: Throwable? = null,
) : Exception(reason.name, cause) {
    enum class Reason {
        Unauthorized,
        Blocked,
        DailyLimit,
        Maintenance,
        Busy,
        ProviderFailed,
        InvalidResponse,
    }
}

/** Response of POST /api/ai/authorize. */
data class AuthorizeResponse(
    val allowed: Boolean,
    val mode: String = "",
    val endpoint: String = "",
    val model: String = "",
    val remaining: Int = 0,
    val limit: Int = 0,
    val isPro: Boolean = false,
    val systemInstruction: String = "",
    val reason: String = "",
    val message: String = "",
)
