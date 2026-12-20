package com.example.pocketai.model

internal enum class VoiceOutput {
    AUTO, SPEAKER, EARPIECE, WIRED, BLUETOOTH;

    val headset: Boolean get() = this == WIRED || this == BLUETOOTH

    fun resolve(available: Set<VoiceOutput>): VoiceOutput? {
        if (this != AUTO) return takeIf { it in available }
        return listOf(WIRED, BLUETOOTH, SPEAKER, EARPIECE).firstOrNull { it in available }
    }
}

internal enum class AudioIssue { DISCONNECTED, ROUTING, FOCUS, DETECTION, ECHO }

internal data class VoiceAudio(
    val outputs: Set<VoiceOutput> = emptySet(),
    val selection: VoiceOutput = VoiceOutput.AUTO,
    val current: VoiceOutput? = null,
    val switching: Boolean = false,
    val interruptEnabled: Boolean = false,
    val keepOpening: Boolean = false,
    val issue: AudioIssue? = null,
) {
    fun monitorOutput(speaking: Boolean): VoiceOutput? =
        current?.takeIf { speaking && interruptEnabled && !switching && it != VoiceOutput.AUTO }
}
