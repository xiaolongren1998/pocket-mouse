package com.pocketmouse.diagnostics

import android.content.Context
import android.os.Build
import com.pocketmouse.bluetooth.HidRuntimeState
import com.pocketmouse.compatibility.BluetoothPlatform
import com.pocketmouse.data.DiagnosticSnapshot

class DiagnosticSnapshotProvider(
    private val context: Context,
    private val platform: BluetoothPlatform
) {
    fun capture(state: HidRuntimeState, proxyReady: Boolean): DiagnosticSnapshot =
        DiagnosticSnapshot(
            appVersion = runCatching {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull() ?: "unknown",
            androidApiLevel = platform.apiLevel,
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            bluetoothFeatureAvailable = platform.hasBluetoothFeature(),
            bluetoothEnabled = platform.isBluetoothEnabled(),
            hidProxyAvailable = proxyReady,
            registrationState = state.registration.name,
            connectionState = state.connection.name,
            lastErrorCode = state.lastErrorCode,
            capturedAtEpochMillis = System.currentTimeMillis()
        )
}

fun DiagnosticSnapshot.toDisplayText(): String = buildString {
    appendLine("采集时间: $capturedAtEpochMillis")
    appendLine("应用版本: $appVersion")
    appendLine("Android API: $androidApiLevel")
    appendLine("厂商/型号: $manufacturer $model")
    appendLine("蓝牙硬件: $bluetoothFeatureAvailable")
    appendLine("蓝牙开关: $bluetoothEnabled")
    appendLine("HID Profile: ${hidProxyAvailable ?: "未知"}")
    appendLine("HID 注册: $registrationState")
    appendLine("HID 连接: $connectionState")
    append("最近错误码: ${lastErrorCode ?: "无"}")
}
