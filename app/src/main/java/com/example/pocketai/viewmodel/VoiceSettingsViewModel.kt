package com.example.pocketai.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketai.PocketAiApplication
import com.example.pocketai.data.voice.WakeResult
import com.example.pocketai.model.VoiceOutputError
import com.example.pocketai.model.VoiceProfile
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface WakeTest {
    data object Idle : WakeTest
    data object Loading : WakeTest
    data object Listening : WakeTest
    data class Finished(val result: WakeResult) : WakeTest
}

internal data class VoiceSettingsState(
    val active: VoiceProfile = VoiceProfile.SOFT,
    val hasKey: Boolean = false,
    val busy: Boolean = true,
    val playing: Boolean = false,
    val failure: VoiceOutputError? = null,
    val storageError: Boolean = false,
    val revision: Int = 0,
    val wakeTest: WakeTest = WakeTest.Idle,
)

internal class VoiceSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as PocketAiApplication).container
    private val profiles = container.voiceProfiles
    private val speaker = container.createReplySpeaker()
    private val mutableState = MutableStateFlow(VoiceSettingsState())
    val state = mutableState.asStateFlow()
    private var preview: Job? = null
    private var wakeJob: Job? = null
    val homeWakeEnabled = container.wakeWordPreferences.enabled
    val backgroundWake = container.backgroundWake.state
    val lockScreenWake = container.backgroundWake.lockScreenEnabled

    fun setLockScreenWake(enabled: Boolean) = container.backgroundWake.setLockScreenEnabled(enabled)

    fun startBackgroundWake() {
        stop()
        container.backgroundWake.start()
    }

    fun stopBackgroundWake() = container.backgroundWake.stop()

    private val savingWake = MutableStateFlow(false)
    val wakeSaving = savingWake.asStateFlow()
    private val saveFailed = MutableStateFlow(false)
    val wakeSaveFailed = saveFailed.asStateFlow()

    fun setHomeWake(enabled: Boolean) {
        if (savingWake.value) return
        savingWake.value = true
        saveFailed.value = false
        viewModelScope.launch {
            try {
                container.wakeWordPreferences.setEnabled(enabled)
            } catch (_: IOException) {
                saveFailed.value = true
            } finally {
                savingWake.value = false
            }
        }
    }

    init {
        updateProfiles {}
    }

    fun save(profile: VoiceProfile, key: String) = updateProfiles { profiles.apply(profile, key) }

    fun clear() = updateProfiles { profiles.clearKey() }

    private fun updateProfiles(change: suspend () -> Unit) {
        stop()
        mutableState.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                change()
                val profile = profiles.selected()
                val hasKey = profiles.hasKey()
                mutableState.update {
                    VoiceSettingsState(profile, hasKey, busy = false, revision = it.revision + 1)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(busy = false, storageError = true) }
            }
        }
    }

    fun listen(profile: VoiceProfile, key: String, sample: String) {
        stop()
        mutableState.update { it.copy(playing = true) }
        preview = viewModelScope.launch {
            val failure = speaker.play(sample, profile, key)
            mutableState.update { it.copy(playing = false, failure = failure) }
        }
    }

    fun testWakeWord() {
        if (state.value.busy || wakeJob?.isActive == true) return
        stop()
        mutableState.update { it.copy(wakeTest = WakeTest.Loading) }
        wakeJob = viewModelScope.launch {
            val result = container.wakeWordEngine.listen {
                mutableState.update { it.copy(wakeTest = WakeTest.Listening) }
            }
            mutableState.update { it.copy(wakeTest = WakeTest.Finished(result)) }
        }
    }

    fun stopWakeTest() {
        wakeJob?.cancel()
        wakeJob = null
        mutableState.update { it.copy(wakeTest = WakeTest.Idle) }
    }

    fun stop() {
        stopWakeTest()
        preview?.cancel()
        preview = null
        speaker.release()
        mutableState.update { it.copy(playing = false, failure = null) }
    }

    override fun onCleared() {
        speaker.destroy()
        super.onCleared()
    }
}
