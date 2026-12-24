package com.pocketmouse.data

/**
 * 本地诊断快照（docs/05）。不包含蓝牙地址明文，仅本地展示，导出前需用户确认。
 */
data class DiagnosticSnapshot(
    val appVersion: String,
    val androidApiLevel: Int,
    val manufacturer: String,
    val model: String,
    val bluetoothFeatureAvailable: Boolean,
    val bluetoothEnabled: Boolean,
    val hidProxyAvailable: Boolean?,
    val registrationState: String,
    val connectionState: String,
    val lastErrorCode: String?,
    val capturedAtEpochMillis: Long
)
