package com.example.pocketai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.pocketai.ui.chat.ChatRoute
import com.example.pocketai.ui.settings.SettingsRoute

@Composable
fun PocketAiApp() {
    var showSettings by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = showSettings) {
        showSettings = false
    }

    if (showSettings) {
        SettingsRoute(
            onNavigateBack = { showSettings = false },
        )
    } else {
        ChatRoute(
            onOpenSettings = { showSettings = true },
        )
    }
}
