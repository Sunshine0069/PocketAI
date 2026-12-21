package com.example.pocketai.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketai.PocketAiApplication
import com.example.pocketai.data.local.Appearance
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal class AppearanceViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = (app as PocketAiApplication).container.appearance
    val settings = repository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Appearance())
    private val failed = MutableStateFlow(false)
    val saveFailed = failed.asStateFlow()

    fun update(transform: (Appearance) -> Appearance) {
        viewModelScope.launch {
            failed.value = false
            try {
                repository.update(transform)
            } catch (_: IOException) {
                failed.value = true
            }
        }
    }
}
