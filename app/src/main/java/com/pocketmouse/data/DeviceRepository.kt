package com.pocketmouse.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.nio.charset.StandardCharsets
import java.util.Base64

private val Context.lastDeviceDataStore: DataStore<Preferences> by preferencesDataStore(name = "last_device")

data class LastDevice(
    val address: String,
    val displayName: String?,
    val lastConnectedAtEpochMillis: Long?,
    val userAlias: String? = null
)

interface DeviceRepository {
    val lastDevice: Flow<LastDevice?>
    /** 本应用配对或成功建立 HID 连接过的电脑，不包含系统里与本应用无关的蓝牙设备。 */
    val knownDevices: Flow<List<LastDevice>>
    /** 记录上次连接设备，并同步加入本应用设备列表。 */
    suspend fun save(device: LastDevice)
    /** 仅记录本应用配对流程中发现的新设备（尚未建立 HID 连接）。 */
    suspend fun rememberPaired(device: LastDevice)
    /** 从本应用设备列表移除；若同时是上次连接设备，也清除上次连接记录。 */
    suspend fun forget(address: String)
    /** 清除上次连接设备记录（保留本应用设备列表）。 */
    suspend fun clear()
    /** 清除全部本地设备记录。 */
    suspend fun clearAll()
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

    override val knownDevices: Flow<List<LastDevice>> = dataStore.data.map { prefs ->
        decodeKnownDevices(prefs[KEY_KNOWN_DEVICES])
    }

    override suspend fun save(device: LastDevice) {
        dataStore.edit { prefs ->
            writeLastDevice(prefs, device)
            val known = decodeKnownDevices(prefs[KEY_KNOWN_DEVICES]).toMutableList()
            val index = known.indexOfFirst { it.address.equals(device.address, ignoreCase = true) }
            if (index >= 0) {
                val previous = known[index]
                known[index] = previous.copy(
                    displayName = device.displayName ?: previous.displayName,
                    lastConnectedAtEpochMillis = device.lastConnectedAtEpochMillis
                        ?: previous.lastConnectedAtEpochMillis,
                    userAlias = device.userAlias ?: previous.userAlias
                )
            } else {
                known.add(device)
            }
            prefs[KEY_KNOWN_DEVICES] = encodeKnownDevices(known)
        }
    }

    override suspend fun rememberPaired(device: LastDevice) {
        dataStore.edit { prefs ->
            val known = decodeKnownDevices(prefs[KEY_KNOWN_DEVICES]).toMutableList()
            val index = known.indexOfFirst { it.address.equals(device.address, ignoreCase = true) }
            if (index >= 0) {
                val previous = known[index]
                known[index] = previous.copy(
                    displayName = device.displayName ?: previous.displayName,
                    lastConnectedAtEpochMillis = previous.lastConnectedAtEpochMillis
                        ?: device.lastConnectedAtEpochMillis,
                    userAlias = device.userAlias ?: previous.userAlias
                )
            } else {
                known.add(device)
            }
            prefs[KEY_KNOWN_DEVICES] = encodeKnownDevices(known)
        }
    }

    override suspend fun forget(address: String) {
        dataStore.edit { prefs ->
            val known = decodeKnownDevices(prefs[KEY_KNOWN_DEVICES])
                .filterNot { it.address.equals(address, ignoreCase = true) }
            prefs[KEY_KNOWN_DEVICES] = encodeKnownDevices(known)
            if (prefs[KEY_ADDRESS]?.equals(address, ignoreCase = true) == true) {
                clearLastDevicePrefs(prefs)
            }
        }
    }

    override suspend fun clear() {
        dataStore.edit { prefs -> clearLastDevicePrefs(prefs) }
    }

    override suspend fun clearAll() {
        dataStore.edit { it.clear() }
    }

    private fun writeLastDevice(prefs: MutablePreferences, device: LastDevice) {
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

    private fun clearLastDevicePrefs(prefs: MutablePreferences) {
        prefs.remove(KEY_ADDRESS)
        prefs.remove(KEY_DISPLAY_NAME)
        prefs.remove(KEY_LAST_CONNECTED_AT)
        prefs.remove(KEY_USER_ALIAS)
    }

    private companion object {
        val KEY_ADDRESS = stringPreferencesKey("address")
        val KEY_DISPLAY_NAME = stringPreferencesKey("display_name")
        val KEY_LAST_CONNECTED_AT = longPreferencesKey("last_connected_at_epoch_millis")
        val KEY_USER_ALIAS = stringPreferencesKey("user_alias")
        val KEY_KNOWN_DEVICES = stringPreferencesKey("known_devices")
    }
}

internal fun encodeKnownDevices(devices: List<LastDevice>): String =
    devices.joinToString("\n") { device ->
        listOf(
            device.address,
            device.displayName.orEmpty(),
            device.lastConnectedAtEpochMillis?.toString().orEmpty(),
            device.userAlias.orEmpty()
        ).joinToString("|", transform = ::encodeDeviceField)
    }

internal fun decodeKnownDevices(raw: String?): List<LastDevice> =
    raw.orEmpty().lineSequence().mapNotNull { line ->
        val parts = line.split("|")
        if (parts.size != 4) return@mapNotNull null
        val address = decodeDeviceField(parts[0]).takeIf { it.isNotBlank() } ?: return@mapNotNull null
        LastDevice(
            address = address,
            displayName = decodeDeviceField(parts[1]).takeIf { it.isNotBlank() },
            lastConnectedAtEpochMillis = decodeDeviceField(parts[2]).toLongOrNull(),
            userAlias = decodeDeviceField(parts[3]).takeIf { it.isNotBlank() }
        )
    }.toList()

private fun encodeDeviceField(value: String): String =
    Base64.getEncoder().encodeToString(value.toByteArray(StandardCharsets.UTF_8))

private fun decodeDeviceField(value: String): String = try {
    String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8)
} catch (e: IllegalArgumentException) {
    ""
}
