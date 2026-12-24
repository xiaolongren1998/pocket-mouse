package com.pocketmouse.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.lastDeviceDataStore: DataStore<Preferences> by preferencesDataStore(name = "last_device")

data class LastDevice(
    val address: String,
    val displayName: String?,
    val lastConnectedAtEpochMillis: Long?,
    val userAlias: String? = null
)

interface DeviceRepository {
    val lastDevice: Flow<LastDevice?>
    suspend fun save(device: LastDevice)
    suspend fun clear()
}

/**
 * 只保存用户选择的设备标识与本地别名，不保存配对密钥；
 * 设备是否仍然配对必须向 Android Bluetooth API 查询（docs/05）。
 */
class DataStoreDeviceRepository(context: Context) : DeviceRepository {

    private val dataStore = context.applicationContext.lastDeviceDataStore

    override val lastDevice: Flow<LastDevice?> = dataStore.data.map { prefs ->
        val address = prefs[KEY_ADDRESS] ?: return@map null
        LastDevice(
            address = address,
            displayName = prefs[KEY_DISPLAY_NAME],
            lastConnectedAtEpochMillis = prefs[KEY_LAST_CONNECTED_AT],
            userAlias = prefs[KEY_USER_ALIAS]
        )
    }

    override suspend fun save(device: LastDevice) {
        dataStore.edit { prefs ->
            prefs[KEY_ADDRESS] = device.address
            if (device.displayName != null) prefs[KEY_DISPLAY_NAME] = device.displayName
            else prefs.remove(KEY_DISPLAY_NAME)
            if (device.lastConnectedAtEpochMillis != null) {
                prefs[KEY_LAST_CONNECTED_AT] = device.lastConnectedAtEpochMillis
            } else {
                prefs.remove(KEY_LAST_CONNECTED_AT)
            }
            if (device.userAlias != null) prefs[KEY_USER_ALIAS] = device.userAlias
            else prefs.remove(KEY_USER_ALIAS)
        }
    }

    override suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private companion object {
        val KEY_ADDRESS = stringPreferencesKey("address")
        val KEY_DISPLAY_NAME = stringPreferencesKey("display_name")
        val KEY_LAST_CONNECTED_AT = longPreferencesKey("last_connected_at_epoch_millis")
        val KEY_USER_ALIAS = stringPreferencesKey("user_alias")
    }
}
