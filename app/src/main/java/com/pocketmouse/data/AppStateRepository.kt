package com.pocketmouse.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.appStateDataStore: DataStore<Preferences> by preferencesDataStore(name = "app_state")

interface AppStateRepository {
    val onboardingCompleted: Flow<Boolean>
    suspend fun markOnboardingCompleted()
}

class DataStoreAppStateRepository(context: Context) : AppStateRepository {
    private val dataStore = context.applicationContext.appStateDataStore

    override val onboardingCompleted: Flow<Boolean> = dataStore.data.map {
        it[KEY_ONBOARDING_COMPLETED] ?: false
    }

    override suspend fun markOnboardingCompleted() {
        dataStore.edit { it[KEY_ONBOARDING_COMPLETED] = true }
    }

    private companion object {
        val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    }
}
