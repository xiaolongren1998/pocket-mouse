package com.pocketmouse.compatibility

import android.os.Build
import com.pocketmouse.bluetooth.ErrorCodes

/**
 * 运行时能力检查（FR-01）：不根据品牌或 Android 版本硬编码“支持”。
 * 顺序：API → 蓝牙硬件 → 权限 → 蓝牙开关 → HID Profile Proxy 运行时探测。
 */
class CompatibilityChecker(private val platform: BluetoothPlatform) {

    suspend fun check(): CompatibilityResult {
        val api = platform.apiLevel
        val feature = platform.hasBluetoothFeature()
        val adapter = platform.adapterAvailable()
        val missing = platform.missingPermissions()
        val enabled = platform.isBluetoothEnabled()

        fun result(
            status: CompatibilityStatus,
            proxy: Boolean? = null,
            code: String? = null,
            message: String
        ) = CompatibilityResult(
            status = status,
            apiLevel = api,
            bluetoothFeatureAvailable = feature,
            adapterAvailable = adapter,
            hidProfileProxyAvailable = proxy,
            missingPermissions = missing,
            reasonCode = code,
            userMessage = message
        )

        return when {
            api < Build.VERSION_CODES.P ->
                result(CompatibilityStatus.UNSUPPORTED_API, code = ErrorCodes.API_UNSUPPORTED,
                    message = "当前 Android 版本不满足 API 28 要求")

            !feature || !adapter ->
                result(CompatibilityStatus.NO_BLUETOOTH, code = ErrorCodes.NO_BLUETOOTH,
                    message = "设备没有可用蓝牙")

            missing.isNotEmpty() ->
                result(CompatibilityStatus.PERMISSION_REQUIRED, code = ErrorCodes.PERMISSION_DENIED,
                    message = "需要“附近设备”权限才能连接蓝牙电脑")

            !enabled ->
                result(CompatibilityStatus.BLUETOOTH_OFF, code = ErrorCodes.BT_DISABLED,
                    message = "请先打开手机蓝牙")

            else -> when (val proxy = platform.probeHidProfile()) {
                true -> result(CompatibilityStatus.SUPPORTED, proxy = true,
                    message = "当前设备支持原生蓝牙 HID 鼠标")
                false -> result(
                    CompatibilityStatus.HID_PROFILE_UNAVAILABLE, proxy = false,
                    code = ErrorCodes.HID_PROXY_UNAVAILABLE,
                    message = "当前设备未提供 Android 蓝牙 HID Device 能力"
                )
                null -> result(CompatibilityStatus.UNKNOWN, proxy = null,
                    code = ErrorCodes.UNKNOWN,
                    message = "无法确认 HID 能力，请重试")
            }
        }
    }
}
