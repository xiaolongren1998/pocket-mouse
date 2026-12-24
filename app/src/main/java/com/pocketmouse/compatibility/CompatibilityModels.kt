package com.pocketmouse.compatibility

enum class CompatibilityStatus {
    CHECKING, SUPPORTED, UNSUPPORTED_API,
    NO_BLUETOOTH, HID_PROFILE_UNAVAILABLE,
    PERMISSION_REQUIRED, BLUETOOTH_OFF, UNKNOWN
}

data class CompatibilityResult(
    val status: CompatibilityStatus,
    val apiLevel: Int,
    val bluetoothFeatureAvailable: Boolean,
    val adapterAvailable: Boolean,
    val hidProfileProxyAvailable: Boolean?,
    val missingPermissions: Set<String> = emptySet(),
    val reasonCode: String? = null,
    val userMessage: String
)
