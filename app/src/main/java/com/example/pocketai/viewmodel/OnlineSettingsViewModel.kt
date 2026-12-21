package com.example.pocketai.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketai.PocketAiApplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

internal class OnlineSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as PocketAiApplication).container.onlineRepository
    val enabled = repository.enabled.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val hasKey = repository.hasKey.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val saving = MutableStateFlow(false)
    val busy = saving.asStateFlow()
    private val failure = MutableStateFlow(false)
    val failed = failure.asStateFlow()

    fun toggle(value: Boolean) = write { repository.setEnabled(value) }

    fun saveKey(key: String) = write {
        require(key.length <= 512 && key.all { it in '!'..'~' })
        repository.saveKey(key)
    }

    private fun write(block: suspend () -> Unit) {
        if (!saving.compareAndSet(false, true)) return
        viewModelScope.launch {
            failure.value = false
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failure.value = true
            } finally {
                saving.value = false
            }
        }
    }
}
