package com.pocketmouse.compatibility

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.pocketmouse.bluetooth.BluetoothPermissionGate
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 蓝牙平台抽象（docs/02 BluetoothPlatform），便于 CompatibilityChecker 单元测试。
 */
interface BluetoothPlatform {
    val apiLevel: Int
    fun hasBluetoothFeature(): Boolean
    fun adapterAvailable(): Boolean
    fun isBluetoothEnabled(): Boolean
    fun missingPermissions(): Set<String>
    suspend fun probeHidProfile(): Boolean?
}

class AndroidBluetoothPlatform(context: Context) : BluetoothPlatform {

    private val appContext = context.applicationContext
    private val adapter: BluetoothAdapter? =
        (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    override val apiLevel: Int = Build.VERSION.SDK_INT

    override fun hasBluetoothFeature(): Boolean =
        appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)

    override fun adapterAvailable(): Boolean = adapter != null

    override fun isBluetoothEnabled(): Boolean = try {
        adapter?.isEnabled == true
    } catch (e: SecurityException) {
        false
    }

    override fun missingPermissions(): Set<String> =
        BluetoothPermissionGate.missingPermissions(appContext).toSet()

    /**
     * 一次性探测 HID Device Profile Proxy 是否可用，探测后立即释放，避免与 HidDeviceManager 冲突。
     */
    override suspend fun probeHidProfile(): Boolean? {
        val currentAdapter = adapter ?: return false
        if (missingPermissions().isNotEmpty()) return null
        var acquired: BluetoothProfile? = null
        return try {
            withTimeoutOrNull(PROBE_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    val listener = object : BluetoothProfile.ServiceListener {
                        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                            acquired = proxy
                            if (cont.isActive) cont.resume(proxy is BluetoothHidDevice)
                        }

                        override fun onServiceDisconnected(profile: Int) {
                            if (cont.isActive) cont.resume(false)
                        }
                    }
                    val accepted = try {
                        currentAdapter.getProfileProxy(appContext, listener, BluetoothProfile.HID_DEVICE)
                    } catch (e: SecurityException) {
                        false
                    }
                    if (!accepted && cont.isActive) cont.resume(false)
                }
            }
        } finally {
            acquired?.let {
                runCatching { currentAdapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
            }
        }
    }

    companion object {
        private const val PROBE_TIMEOUT_MS = 3000L
    }
}
