package com.pocketmouse.compatibility

import com.pocketmouse.bluetooth.ErrorCodes
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompatibilityCheckerTest {

    private class FakePlatform(
        override val apiLevel: Int = 33,
        private val feature: Boolean = true,
        private val adapter: Boolean = true,
        private val enabled: Boolean = true,
        private val missing: Set<String> = emptySet(),
        private val probe: Boolean? = true
    ) : BluetoothPlatform {
        var probeCalled = false
        override fun hasBluetoothFeature(): Boolean = feature
        override fun adapterAvailable(): Boolean = adapter
        override fun isBluetoothEnabled(): Boolean = enabled
        override fun missingPermissions(): Set<String> = missing
        override suspend fun probeHidProfile(): Boolean? {
            probeCalled = true
            return probe
        }
    }

    @Test
    fun apiBelow28_isUnsupported() = runTest {
        val platform = FakePlatform(apiLevel = 27)
        val result = CompatibilityChecker(platform).check()
        assertEquals(CompatibilityStatus.UNSUPPORTED_API, result.status)
        assertEquals(ErrorCodes.API_UNSUPPORTED, result.reasonCode)
        assertFalse(platform.probeCalled)
    }

    @Test
    fun missingBluetoothFeature_isNoBluetooth() = runTest {
        val result = CompatibilityChecker(FakePlatform(feature = false)).check()
        assertEquals(CompatibilityStatus.NO_BLUETOOTH, result.status)
        assertEquals(ErrorCodes.NO_BLUETOOTH, result.reasonCode)
        assertFalse(result.bluetoothFeatureAvailable)
    }

    @Test
    fun missingAdapter_isNoBluetooth() = runTest {
        val result = CompatibilityChecker(FakePlatform(adapter = false)).check()
        assertEquals(CompatibilityStatus.NO_BLUETOOTH, result.status)
        assertFalse(result.adapterAvailable)
    }

    @Test
    fun missingPermissions_isPermissionRequiredAndDoesNotProbe() = runTest {
        val platform = FakePlatform(missing = setOf("android.permission.BLUETOOTH_CONNECT"))
        val result = CompatibilityChecker(platform).check()
        assertEquals(CompatibilityStatus.PERMISSION_REQUIRED, result.status)
        assertEquals(ErrorCodes.PERMISSION_DENIED, result.reasonCode)
        assertTrue(result.missingPermissions.contains("android.permission.BLUETOOTH_CONNECT"))
        assertFalse(platform.probeCalled)
    }

    @Test
    fun bluetoothOff_isBluetoothOff() = runTest {
        val result = CompatibilityChecker(FakePlatform(enabled = false)).check()
        assertEquals(CompatibilityStatus.BLUETOOTH_OFF, result.status)
        assertEquals(ErrorCodes.BT_DISABLED, result.reasonCode)
    }

    @Test
    fun hidProxyAvailable_isSupported() = runTest {
        val result = CompatibilityChecker(FakePlatform(probe = true)).check()
        assertEquals(CompatibilityStatus.SUPPORTED, result.status)
        assertEquals(true, result.hidProfileProxyAvailable)
        assertNull(result.reasonCode)
    }

    @Test
    fun hidProxyUnavailable_reportsUnsupportedWithoutGuessing() = runTest {
        val result = CompatibilityChecker(FakePlatform(probe = false)).check()
        assertEquals(CompatibilityStatus.HID_PROFILE_UNAVAILABLE, result.status)
        assertEquals(false, result.hidProfileProxyAvailable)
        assertEquals(ErrorCodes.HID_PROXY_UNAVAILABLE, result.reasonCode)
    }

    @Test
    fun proxyProbeNull_reportsUnknown() = runTest {
        val result = CompatibilityChecker(FakePlatform(probe = null)).check()
        assertEquals(CompatibilityStatus.UNKNOWN, result.status)
        assertEquals(ErrorCodes.UNKNOWN, result.reasonCode)
    }
}
