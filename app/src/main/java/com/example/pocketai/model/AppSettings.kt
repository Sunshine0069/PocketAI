package com.example.pocketai.model

data class AppSettings(
    val baseUrl: String = DEFAULT_BASE_URL,
    val modelName: String = DEFAULT_MODEL_NAME,
    val selectedEngine: AiEngineType = AiEngineType.REMOTE,
    val autoSpeak: Boolean = false,
    val hasApiKey: Boolean = false,
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://api.openai.com/v1"
        const val DEFAULT_MODEL_NAME = "deepseek-flash"

        val SUPPORTED_MODEL_NAMES = listOf(
            "deepseek-flash",
            "deepseek-v4-pro",
        )

        fun normalizeModelName(value: String): String {
            return value.takeIf { it in SUPPORTED_MODEL_NAMES } ?: DEFAULT_MODEL_NAME
        }
    }
}
