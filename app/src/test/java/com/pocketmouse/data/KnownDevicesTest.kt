package com.pocketmouse.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64

class KnownDevicesTest {

    @Test
    fun knownDevicesCodec_roundTripsAllFieldsIncludingSpecialCharacters() {
        val devices = listOf(
            LastDevice("AA:BB:CC:DD:EE:79", "LAPTOP-K8CS7JON", 1_700_000_000_000L, "书房电脑"),
            LastDevice("11:22:33:44:55:66", null, null, null),
            LastDevice("AA:BB:CC:DD:EE:80", "PC|with\nseparator", 42L, "alias")
        )
        val encoded = encodeKnownDevices(devices)
        assertEquals(devices, decodeKnownDevices(encoded))
    }

    @Test
    fun knownDevicesCodec_ignoresMalformedLines() {
        val address = b64("AA:BB:CC:DD:EE:79")
        val timestamp = b64("123")
        val decoded = decodeKnownDevices("broken|line\n|||\n$address||$timestamp|")
        assertEquals(1, decoded.size)
        assertEquals("AA:BB:CC:DD:EE:79", decoded[0].address)
        assertEquals(123L, decoded[0].lastConnectedAtEpochMillis)
        assertTrue(decodeKnownDevices(null).isEmpty())
    }

    private fun b64(value: String): String =
        Base64.getEncoder().encodeToString(value.toByteArray(StandardCharsets.UTF_8))
}
