package com.example.pocketai.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal enum class ThemeMode {
    System, Light, Dark;

    fun isDark(systemDark: Boolean) = when (this) {
        System -> systemDark
        Light -> false
        Dark -> true
    }
}

internal enum class MotionMode { Detailed, Standard, Saver }

internal data class Appearance(
    val theme: ThemeMode = ThemeMode.Light,
    val motion: MotionMode = MotionMode.Standard,
    val haptics: Boolean = true,
)

internal class AppearanceRepository(private val store: DataStore<Preferences>) {
    private val theme = stringPreferencesKey("appearance_theme")
    private val motion = stringPreferencesKey("appearance_motion")
    private val haptics = booleanPreferencesKey("appearance_haptics")

    private fun read(values: Preferences) = Appearance(
        ThemeMode.entries.firstOrNull { it.name == values[theme] } ?: ThemeMode.Light,
        MotionMode.entries.firstOrNull { it.name == values[motion] } ?: MotionMode.Standard,
        values[haptics] ?: true,
    )

    val settings = store.data.catch {
        if (it is IOException) emit(emptyPreferences()) else throw it
    }.map(::read).distinctUntilChanged()

    suspend fun update(transform: (Appearance) -> Appearance) {
        store.edit {
            val value = transform(read(it))
            it[theme] = value.theme.name
            it[motion] = value.motion.name
            it[haptics] = value.haptics
        }
    }
}
