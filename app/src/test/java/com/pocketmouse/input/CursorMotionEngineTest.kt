package com.pocketmouse.input

import com.pocketmouse.data.AccelerationMode
import com.pocketmouse.data.MouseSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CursorMotionEngineTest {

    @Test
    fun offMode_usesLinearGainWithoutAcceleration() {
        val engine = CursorMotionEngine(MouseSettings(accelerationMode = AccelerationMode.OFF))
        assertEquals(1f, engine.accelerationFactor(5f), 0.001f)
        val delta = engine.map(dxPx = 10f, dyPx = 0f, deltaTimeMs = 16L)
        assertEquals(6, delta.dx)
        assertEquals(0, delta.dy)
    }

    @Test
    fun accelerationModes_areMonotonicAndClamped() {
        val off = CursorMotionEngine(MouseSettings(accelerationMode = AccelerationMode.OFF))
        val standard = CursorMotionEngine(MouseSettings(accelerationMode = AccelerationMode.STANDARD))
        val enhanced = CursorMotionEngine(MouseSettings(accelerationMode = AccelerationMode.ENHANCED))

        assertEquals(1f, off.accelerationFactor(1f), 0.001f)
        // 阈值以下保持线性，保护慢速精准定位
        assertEquals(1f, standard.accelerationFactor(0.3f), 0.001f)
        assertEquals(1f, enhanced.accelerationFactor(0.2f), 0.001f)
        assertEquals(1.25f, standard.accelerationFactor(1f), 0.001f)
        assertEquals(1.7f, enhanced.accelerationFactor(1f), 0.001f)
        assertEquals(2f, standard.accelerationFactor(100f), 0.001f)
        assertEquals(3f, enhanced.accelerationFactor(100f), 0.001f)
    }

    @Test
    fun baseGain_compensatesWindowsPointerAmplification() {
        // M0 实测 Windows 约 1.6 倍放大，0.62 count/px * 1.6 ≈ 1 px/px
        assertEquals(0.62f, CursorMotionEngine.BASE_GAIN, 0.001f)
        assertTrue(CursorMotionEngine.BASE_GAIN * 1.6f in 0.98f..1.02f)
    }

    @Test
    fun sensitivity_scalesOutput() {
        val engine = CursorMotionEngine(
            MouseSettings(sensitivity = 2.0f, accelerationMode = AccelerationMode.OFF)
        )
        val delta = engine.map(dxPx = 10f, dyPx = 0f, deltaTimeMs = 16L)
        assertEquals(12, delta.dx)
    }

    @Test
    fun subCountMovement_accumulatesAcrossEvents() {
        val engine = CursorMotionEngine(MouseSettings(accelerationMode = AccelerationMode.OFF))
        val outputs = (1..5).map { engine.map(dxPx = 1f, dyPx = 0f, deltaTimeMs = 16L).dx }
        assertEquals(listOf(0, 1, 0, 1, 1), outputs)
        assertEquals(3, outputs.sum())
    }

    @Test
    fun negativeSubCountMovement_accumulatesWithSign() {
        val engine = CursorMotionEngine(MouseSettings(accelerationMode = AccelerationMode.OFF))
        val outputs = (1..5).map { engine.map(dxPx = -1f, dyPx = 0f, deltaTimeMs = 16L).dx }
        assertEquals(-3, outputs.sum())
        assertTrue(outputs.all { it == 0 || it == -1 })
    }

    @Test
    fun zeroDeltaTime_doesNotProduceNaN() {
        val engine = CursorMotionEngine()
        val delta = engine.map(dxPx = 10f, dyPx = -10f, deltaTimeMs = 0L)
        assertEquals(12, delta.dx)
        assertEquals(-12, delta.dy)
    }

    @Test
    fun resetAndUpdateSettings_clearRemainder() {
        val engine = CursorMotionEngine(MouseSettings(accelerationMode = AccelerationMode.OFF))
        engine.map(dxPx = 1f, dyPx = 0f, deltaTimeMs = 16L) // 余数 0.6
        engine.reset()
        assertEquals(6, engine.map(dxPx = 10f, dyPx = 0f, deltaTimeMs = 16L).dx)

        engine.map(dxPx = 1f, dyPx = 0f, deltaTimeMs = 16L)
        engine.updateSettings(MouseSettings(sensitivity = 2.0f, accelerationMode = AccelerationMode.OFF))
        assertEquals(12, engine.map(dxPx = 10f, dyPx = 0f, deltaTimeMs = 16L).dx)
    }
}
