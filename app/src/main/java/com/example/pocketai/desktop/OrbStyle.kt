package com.example.pocketai.desktop

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.example.pocketai.data.local.settingsDataStore
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val diameterKey = intPreferencesKey("orb_dp")
private val opacityKey = intPreferencesKey("orb_opacity")

internal data class OrbStyle(val diameter: Int = 64, val opacity: Int = 100) {
    suspend fun save(context: Context) {
        context.settingsDataStore.edit {
            it[diameterKey] = diameter
            it[opacityKey] = opacity
        }
    }
}

internal fun Context.orbStyle() = settingsDataStore.data.map {
    OrbStyle((it[diameterKey] ?: 64).coerceIn(48, 96), (it[opacityKey] ?: 100).coerceIn(35, 100))
}.distinctUntilChanged().catch {
    if (it is IOException) emit(OrbStyle()) else throw it
}
