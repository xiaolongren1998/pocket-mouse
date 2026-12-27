package com.pocketmouse.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class AirMouseTrackerTest {

    private fun quat(axisX: Float, axisY: Float, axisZ: Float, deg: Float): FloatArray {
        val rad = Math.toRadians(deg.toDouble()).toFloat()
        val s = sin(rad / 2f)
        return floatArrayOf(axisX * s, axisY * s, axisZ * s, cos(rad / 2f))
    }

    private fun multiply(a: FloatArray, b: FloatArray): FloatArray {
        val ax = a[0]; val ay = a[1]; val az = a[2]; val aw = a[3]
        val bx = b[0]; val by = b[1]; val bz = b[2]; val bw = b[3]
        return floatArrayOf(
            aw * bx + ax * bw + ay * bz - az * by,
            aw * by - ax * bz + ay * bw + az * bx,
            aw * bz + ax * by - ay * bx + az * bw,
            aw * bw - ax * bx - ay * by - az * bz
        )
    }

    @Test
    fun firstSampleAndStillness_produceZeroDelta() {
        val tracker = AirMouseTracker()
        val identity = quat(0f, 0f, 0f, 1f)
        assertTrue(tracker.update(identity[0], identity[1], identity[2], identity[3]).isZero)
        assertTrue(tracker.update(identity[0], identity[1], identity[2], identity[3]).isZero)
        assertTrue(tracker.update(identity[0], identity[1], identity[2], identity[3]).isZero)
    }

    @Test
    fun yawRight_mapsToPositiveHorizontal() {
        val tracker = AirMouseTracker()
        val identity = quat(0f, 0f, 0f, 1f)
        tracker.update(identity[0], identity[1], identity[2], identity[3])
        val yawRight = quat(0f, 1f, 0f, 10f)
        val delta = tracker.update(yawRight[0], yawRight[1], yawRight[2], yawRight[3])
        assertEquals(10f, delta.horizontalDeg, 0.05f)
        assertEquals(0f, delta.verticalDeg, 0.05f)
    }

    @Test
    fun pitchDown_mapsToPositiveVertical() {
        val tracker = AirMouseTracker()
        val identity = quat(0f, 0f, 0f, 1f)
        tracker.update(identity[0], identity[1], identity[2], identity[3])
        val pitchDown = quat(1f, 0f, 0f, 8f)
        val delta = tracker.update(pitchDown[0], pitchDown[1], pitchDown[2], pitchDown[3])
        assertEquals(8f, delta.verticalDeg, 0.05f)
        assertEquals(0f, delta.horizontalDeg, 0.05f)
    }

    @Test
    fun arbitraryReference_usesBodyFrameDelta() {
        val tracker = AirMouseTracker()
        val initial = quat(0f, 0f, 1f, 35f)
        tracker.update(initial[0], initial[1], initial[2], initial[3])
        val next = multiply(initial, quat(0f, 1f, 0f, 12f))
        val delta = tracker.update(next[0], next[1], next[2], next[3])
        assertEquals(12f, delta.horizontalDeg, 0.1f)
        assertEquals(0f, delta.verticalDeg, 0.1f)
    }

    @Test
    fun microJitter_isIgnoredByDeadzone() {
        val tracker = AirMouseTracker()
        val identity = quat(0f, 0f, 0f, 1f)
        tracker.update(identity[0], identity[1], identity[2], identity[3])
        val jitter = quat(0f, 1f, 0f, 0.02f)
        assertTrue(tracker.update(jitter[0], jitter[1], jitter[2], jitter[3]).isZero)
    }

    @Test
    fun largeJump_isClampedToMaxDelta() {
        val tracker = AirMouseTracker()
        val identity = quat(0f, 0f, 0f, 1f)
        tracker.update(identity[0], identity[1], identity[2], identity[3])
        val large = quat(0f, 1f, 0f, 60f)
        val delta = tracker.update(large[0], large[1], large[2], large[3])
        assertEquals(AirMouseTracker.DEFAULT_MAX_DELTA_DEG, delta.horizontalDeg, 0.05f)
        assertEquals(0f, delta.verticalDeg, 0.05f)
    }

    @Test
    fun setReferenceAndReset_preventJumpAfterClutch() {
        val tracker = AirMouseTracker()
        val identity = quat(0f, 0f, 0f, 1f)
        tracker.update(identity[0], identity[1], identity[2], identity[3])
        val rotated = quat(0f, 1f, 0f, 15f)
        tracker.setReference(rotated[0], rotated[1], rotated[2], rotated[3])
        assertTrue(tracker.update(rotated[0], rotated[1], rotated[2], rotated[3]).isZero)

        tracker.reset()
        val another = quat(1f, 0f, 0f, 10f)
        assertTrue(tracker.update(another[0], another[1], another[2], another[3]).isZero)
    }

    @Test
    fun consecutiveSteps_produceConsistentIncrements() {
        val tracker = AirMouseTracker()
        val identity = quat(0f, 0f, 0f, 1f)
        tracker.update(identity[0], identity[1], identity[2], identity[3])
        var previous = identity
        var total = 0f
        repeat(3) {
            val next = multiply(previous, quat(0f, 1f, 0f, 5f))
            total += tracker.update(next[0], next[1], next[2], next[3]).horizontalDeg
            previous = next
        }
        assertEquals(15f, total, 0.2f)
    }
}
