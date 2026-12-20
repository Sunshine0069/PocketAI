package com.example.pocketai.model

enum class VoiceProfile(val cloudVoice: String? = null) {
    SOFT,
    SYSTEM,
    SERENA("Serena"),
    CHERRY("Cherry");

    val isCloud: Boolean get() = cloudVoice != null
}
