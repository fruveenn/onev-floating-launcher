package com.onev.app.window.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.onevDataStore: DataStore<Preferences> by preferencesDataStore(name = "onev_state")

/**
 * Persists the engine's own JSON documents (configuration, favorites, custom
 * order, usage counters). Kotlin never inspects or rewrites their contents.
 */
class SettingsStore(context: Context) {

    private val appContext = context.applicationContext
    private val stateKey = stringPreferencesKey("core_state_v1")

    suspend fun load(): String = appContext.onevDataStore.data.first()[stateKey] ?: ""

    suspend fun save(json: String) {
        appContext.onevDataStore.edit { preferences -> preferences[stateKey] = json }
    }
}
