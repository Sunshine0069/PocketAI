package com.example.pocketai.data.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class ChatCompletionRequest(
    val model: String,
    val messages: List<ChatRequestMessage>,
    val stream: Boolean = false,
)

@Serializable
data class ChatRequestMessage(
    val role: String,
    val content: String,
)

@Serializable
data class ChatCompletionResponse(
    val choices: List<ChatCompletionChoice> = emptyList(),
    val error: ApiErrorDto? = null,
)

@Serializable
data class ChatCompletionChoice(
    val message: ChatResponseMessage? = null,
    val delta: ChatResponseMessage? = null,
    @kotlinx.serialization.SerialName("finish_reason")
    val finishReason: String? = null,
)

@Serializable
data class ChatResponseMessage(
    val role: String = "",
    val content: String? = null,
)

@Serializable
data class ApiErrorEnvelope(
    val error: ApiErrorDto? = null,
)

@Serializable
data class ApiErrorDto(
    val message: String? = null,
)
