package com.pocketmouse.bluetooth

enum class HidRegistrationState {
    NOT_REQUESTED, REGISTERING, REGISTERED, UNREGISTERING, FAILED
}

enum class HidConnectionState {
    DISCONNECTED, CONNECTING, CONNECTED, DISCONNECTING, UNKNOWN
}

enum class PairingState {
    NOT_BONDED, BONDING, BONDED, BOND_NONE, UNKNOWN
}

data class HidRuntimeState(
    val registration: HidRegistrationState = HidRegistrationState.NOT_REQUESTED,
    val connection: HidConnectionState = HidConnectionState.DISCONNECTED,
    val bonded: PairingState = PairingState.UNKNOWN,
    val connectedDeviceAddress: String? = null,
    val lastErrorCode: String? = null
)

data class BondedDevice(
    val name: String?,
    val address: String
)

object ErrorCodes {
    const val API_UNSUPPORTED = "E_API_UNSUPPORTED"
    const val NO_BLUETOOTH = "E_NO_BLUETOOTH"
    const val PERMISSION_DENIED = "E_PERMISSION_DENIED"
    const val BT_DISABLED = "E_BT_DISABLED"
    const val HID_PROXY_UNAVAILABLE = "E_HID_PROXY_UNAVAILABLE"
    const val HID_REGISTER_FAILED = "E_HID_REGISTER_FAILED"
    const val DISCOVERABILITY_CANCELLED = "E_DISCOVERABILITY_CANCELLED"
    const val BOND_TIMEOUT = "E_BOND_TIMEOUT"
    const val HID_NOT_CONNECTED = "E_HID_NOT_CONNECTED"
    const val SEND_REPORT_FAILED = "E_SEND_REPORT_FAILED"
    const val APP_BACKGROUND_UNREGISTERED = "E_APP_BACKGROUND_UNREGISTERED"
    const val UNKNOWN = "E_UNKNOWN"
}
