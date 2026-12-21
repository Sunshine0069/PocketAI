package com.example.pocketai.model

enum class AiErrorKind {
    MISSING_API_KEY,
    INVALID_CONFIGURATION,
    NETWORK,
    TIMEOUT,
    AUTHENTICATION,
    RATE_LIMITED,
    SERVER_ERROR,
    API_REJECTED,
    INVALID_RESPONSE,
    EMPTY_RESPONSE,
    ENGINE_UNAVAILABLE,
    LOCAL_MODEL_NOT_INSTALLED,
    LOCAL_MODEL_LOAD_FAILED,
    LOCAL_MODEL_INFERENCE_FAILED,
    ONLINE_TOOL,
    UNKNOWN,
}

data class AiError(
    val kind: AiErrorKind,
    val statusCode: Int? = null,
    val detail: String? = null,
)

class AiException(
    val error: AiError,
    cause: Throwable? = null,
) : Exception(error.kind.name, cause)
