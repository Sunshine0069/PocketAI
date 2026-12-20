package com.example.pocketai.data.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.example.pocketai.model.AudioIssue
import com.example.pocketai.model.VoiceAudio
import com.example.pocketai.model.VoiceOutput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal fun speechAttributes(conversation: Boolean): AudioAttributes =
    AudioAttributes.Builder()
        .setUsage(if (conversation) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

/** Main-thread owner of routing requests, scoped to the foreground voice chat. */
internal class VoiceAudioController(context: Context, private val pause: () -> Unit) {
    private val manager = checkNotNull(context.getSystemService(AudioManager::class.java))
    private val main = Handler(Looper.getMainLooper())
    private val mutable = MutableStateFlow(VoiceAudio())
    val state = mutable.asStateFlow()
    private var attached = false
    private var active = false
    private var changedMode = false
    private var requested: AudioDeviceInfo? = null
    private var focus: AudioFocusRequest? = null
    private val timeout = Runnable {
        if (active && state.value.switching) fail(AudioIssue.ROUTING)
    }

    private fun AudioDeviceInfo.output(): VoiceOutput? = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> VoiceOutput.SPEAKER
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> VoiceOutput.EARPIECE
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET -> VoiceOutput.BLUETOOTH
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_HEADSET -> VoiceOutput.WIRED
        else -> null
    }

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = refresh()
    }
    private val routeChanged = AudioManager.OnCommunicationDeviceChangedListener { device ->
        if (active) {
            if (device != null && device.id == requested?.id) {
                confirm(device)
            } else if (!state.value.switching && requested?.output()?.headset == true) {
                fail(AudioIssue.DISCONNECTED)
            } else if (!state.value.switching) {
                refresh(force = true)
            }
        }
    }

    fun attach() {
        if (attached) return
        attached = true
        try {
            manager.registerAudioDeviceCallback(devices, main)
            manager.addOnCommunicationDeviceChangedListener({ main.post(it) }, routeChanged)
            refresh()
        } catch (_: RuntimeException) {
            mutable.update { it.copy(issue = AudioIssue.ROUTING) }
        }
    }

    fun detach() {
        end()
        if (!attached) return
        attached = false
        runCatching { manager.unregisterAudioDeviceCallback(devices) }
        runCatching { manager.removeOnCommunicationDeviceChangedListener(routeChanged) }
        mutable.value = VoiceAudio()
    }

    fun begin(): Boolean {
        if (active) return true
        if (!attached) return false
        mutable.update { it.copy(issue = null) }
        return try {
            if (manager.mode != AudioManager.MODE_NORMAL) {
                mutable.update { it.copy(issue = AudioIssue.FOCUS) }
                return false
            }
            manager.mode = AudioManager.MODE_IN_COMMUNICATION
            changedMode = true
            active = true
            refresh()
            active
        } catch (_: RuntimeException) {
            fail(AudioIssue.ROUTING)
            false
        }
    }

    fun select(output: VoiceOutput) {
        if (output != VoiceOutput.AUTO && output !in state.value.outputs) return
        mutable.update { it.copy(selection = output, issue = null) }
        refresh()
    }

    private fun refresh(force: Boolean = false) {
        if (!attached) return
        try {
            val available = manager.availableCommunicationDevices.filter { it.output() != null }
            val outputs = available.mapNotNull { it.output() }.toSet()
            val old = requested
            val disconnected = old?.output()?.headset == true && available.none { it.id == old.id }
            mutable.update {
                it.copy(outputs = outputs, selection = it.selection.takeIf { choice ->
                    choice == VoiceOutput.AUTO || choice in outputs
                } ?: VoiceOutput.AUTO)
            }
            if (!active) return
            if (disconnected) return fail(AudioIssue.DISCONNECTED)
            val target = state.value.selection.resolve(outputs)
            val device = available.firstOrNull { it.output() == target } ?: return fail(AudioIssue.ROUTING)
            if (!force && old?.id == device.id) return
            requested = device
            mutable.update { it.copy(switching = true) }
            main.removeCallbacks(timeout)
            if (!manager.setCommunicationDevice(device)) return fail(AudioIssue.ROUTING)
            if (manager.communicationDevice?.id == device.id) confirm(device)
            else main.postDelayed(timeout, 30_000L)
        } catch (_: RuntimeException) {
            fail(AudioIssue.ROUTING)
        }
    }

    private fun confirm(device: AudioDeviceInfo) {
        main.removeCallbacks(timeout)
        mutable.update { it.copy(current = device.output(), switching = false) }
    }

    fun setInterruption(enabled: Boolean, keepOpening: Boolean) {
        mutable.update { it.copy(interruptEnabled = enabled, keepOpening = enabled && keepOpening, issue = it.issue?.takeUnless { issue ->
            issue == AudioIssue.ECHO || issue == AudioIssue.DETECTION
        }) }
    }

    fun detectionFailed(issue: AudioIssue) {
        mutable.update { it.copy(interruptEnabled = false, keepOpening = false, issue = issue) }
    }

    // Recognition services can request focus themselves. Only hold our focus during playback.
    fun acquireFocus(): AudioFocusRequest? {
        if (!active) return null
        lateinit var request: AudioFocusRequest
        request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(speechAttributes(true))
            .setOnAudioFocusChangeListener({ change ->
                if (active && focus === request && change < 0) fail(AudioIssue.FOCUS)
            }, main)
            .build()
        val granted = runCatching {
            manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }.getOrDefault(false)
        if (!granted) {
            fail(AudioIssue.FOCUS)
            return null
        }
        focus = request
        return request
    }

    fun releaseFocus(request: AudioFocusRequest? = focus) {
        if (request == null || focus !== request) return
        focus = null
        runCatching { manager.abandonAudioFocusRequest(request) }
    }

    private fun fail(issue: AudioIssue) {
        if (active) pause()
        end()
        mutable.update { it.copy(issue = issue) }
    }

    fun end() {
        active = false
        main.removeCallbacks(timeout)
        releaseFocus(focus)
        if (requested != null) runCatching { manager.clearCommunicationDevice() }
        requested = null
        if (changedMode) runCatching { manager.mode = AudioManager.MODE_NORMAL }
        changedMode = false
        mutable.update { it.copy(current = null, switching = false) }
    }
}
