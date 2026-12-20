package com.example.pocketai.model

enum class MemoryField(val key: String, val limit: Int) {
    NAME("name", 24),
    NICKNAME("nickname", 24),
    INTERESTS("interests", 72),
    PREFERENCES("preferences", 72),
    TOPIC("topic", 120),
}

data class PersonalMemory(
    val enabled: Boolean = false,
    val allowCloud: Boolean = false,
    val entries: Map<MemoryField, String> = emptyMap(),
)
