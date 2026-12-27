package com.pocketmouse.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MouseSettingsValidatorTest {

    @Test
    fun clampsSensitivityToDocumentedRange() {
        val result = MouseSettingsValidator.clamp(
            MouseSettings(sensitivity = 9f, scrollSensitivity = 0.1f)
        )
        assertEquals(2.5f, result.sensitivity, 0.001f)
        assertEquals(0.5f, result.scrollSensitivity, 0.001f)
    }

    @Test
    fun atLeastOneDragModeRemainsEnabled() {
        val result = MouseSettingsValidator.clamp(
            MouseSettings(longPressDragEnabled = false, lockedDragEnabled = false)
        )
        assertTrue(result.longPressDragEnabled)
        assertFalse(result.lockedDragEnabled)
    }

    @Test
    fun lockedDragOnly_isAllowed() {
        val result = MouseSettingsValidator.clamp(
            MouseSettings(longPressDragEnabled = false, lockedDragEnabled = true)
        )
        assertFalse(result.longPressDragEnabled)
        assertTrue(result.lockedDragEnabled)
    }

    @Test
    fun defaults_keepTapToClickAndHapticsEnabled() {
        val defaults = MouseSettings()
        assertEquals(InputMode.TOUCHPAD, defaults.inputMode)
        assertTrue(defaults.tapToClickEnabled)
        assertTrue(defaults.hapticFeedbackEnabled)
        assertFalse(defaults.soundFeedbackEnabled)
    }

    @Test
    fun codec_roundTripsEnumsAndFallsBackSafely() {
        assertEquals(AccelerationMode.OFF, MouseSettingsCodec.accelerationFromString("OFF"))
        assertEquals(AccelerationMode.ENHANCED, MouseSettingsCodec.accelerationFromString("ENHANCED"))
        assertEquals(AccelerationMode.STANDARD, MouseSettingsCodec.accelerationFromString("garbage"))
        assertEquals("ENHANCED", MouseSettingsCodec.accelerationToString(AccelerationMode.ENHANCED))
        assertEquals(Handedness.LEFT, MouseSettingsCodec.handednessFromString("LEFT"))
        assertEquals(Handedness.RIGHT, MouseSettingsCodec.handednessFromString(null))
        assertEquals("LEFT", MouseSettingsCodec.handednessToString(Handedness.LEFT))
        assertEquals(InputMode.AIR_MOUSE, MouseSettingsCodec.inputModeFromString("AIR_MOUSE"))
        assertEquals(InputMode.TOUCHPAD, MouseSettingsCodec.inputModeFromString("garbage"))
        assertEquals(InputMode.TOUCHPAD, MouseSettingsCodec.inputModeFromString(null))
        assertEquals("AIR_MOUSE", MouseSettingsCodec.inputModeToString(InputMode.AIR_MOUSE))
    }
}
