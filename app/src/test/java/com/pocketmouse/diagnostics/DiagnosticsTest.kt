package com.pocketmouse.diagnostics

import com.pocketmouse.bluetooth.ErrorCodes
import com.pocketmouse.bluetooth.ErrorMessages
import com.pocketmouse.data.DiagnosticSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsTest {

    @Test
    fun displayText_containsAllFieldsAndNoBluetoothAddress() {
        val snapshot = DiagnosticSnapshot(
            appVersion = "0.1.0",
            androidApiLevel = 33,
            manufacturer = "OPPO",
            model = "PEGM00",
            bluetoothFeatureAvailable = true,
            bluetoothEnabled = true,
            hidProxyAvailable = true,
            registrationState = "REGISTERED",
            connectionState = "CONNECTED",
            lastErrorCode = null,
            capturedAtEpochMillis = 1700000000000L
        )
        val text = snapshot.toDisplayText()
        assertTrue(text.contains("0.1.0"))
        assertTrue(text.contains("OPPO PEGM00"))
        assertTrue(text.contains("REGISTERED"))
        assertTrue(text.contains("CONNECTED"))
        assertTrue(text.contains("最近错误码: 无"))
        assertFalse(text.contains("EE:79"))
    }

    @Test
    fun errorMessages_coverAllDocumentedCodes() {
        val codes = listOf(
            ErrorCodes.API_UNSUPPORTED, ErrorCodes.NO_BLUETOOTH, ErrorCodes.PERMISSION_DENIED,
            ErrorCodes.BT_DISABLED, ErrorCodes.HID_PROXY_UNAVAILABLE, ErrorCodes.HID_REGISTER_FAILED,
            ErrorCodes.DISCOVERABILITY_CANCELLED, ErrorCodes.BOND_TIMEOUT, ErrorCodes.HID_NOT_CONNECTED,
            ErrorCodes.SEND_REPORT_FAILED, ErrorCodes.APP_BACKGROUND_UNREGISTERED, ErrorCodes.UNKNOWN
        )
        codes.forEach { code ->
            val message = ErrorMessages.messageFor(code)
            assertEquals("Missing message for $code", true, message != null && message.isNotBlank())
        }
        assertNull(ErrorMessages.messageFor(null))
    }
}
