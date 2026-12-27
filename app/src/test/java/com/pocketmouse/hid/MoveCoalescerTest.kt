package com.pocketmouse.hid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveCoalescerTest {

    @Test
    fun accumulatesWithinWindowAndFlushesAt60Hz() {
        var now = 1_000L
        val coalescer = MoveCoalescer(intervalMs = 16L) { now }

        val first = coalescer.accumulate(3, -1)
        assertEquals(MoveCoalescer.MoveFlush(0, 0, 16L), first)
        assertTrue(coalescer.hasPending)

        now += 8L
        val second = coalescer.accumulate(4, 2)
        assertEquals(MoveCoalescer.MoveFlush(0, 0, 8L), second)

        now += 8L
        val third = coalescer.accumulate(1, 0)
        assertEquals(MoveCoalescer.MoveFlush(8, 1, 0L), third)
        assertFalse(coalescer.hasPending)
    }

    @Test
    fun drainFlushesPendingBeforeDiscreteEvents() {
        var now = 500L
        val coalescer = MoveCoalescer(intervalMs = 16L) { now }
        coalescer.accumulate(2, 3)
        coalescer.accumulate(-1, 1)

        assertEquals(MoveCoalescer.MoveFlush(1, 4, 0L), coalescer.drain())
        assertEquals(MoveCoalescer.MoveFlush.EMPTY, coalescer.drain())
    }

    @Test
    fun clearDiscardsPendingMove() {
        val coalescer = MoveCoalescer(intervalMs = 16L) { 0L }
        coalescer.accumulate(10, 10)
        coalescer.clear()
        assertFalse(coalescer.hasPending)
        assertEquals(MoveCoalescer.MoveFlush.EMPTY, coalescer.drain())
    }

    @Test
    fun zeroDeltaDoesNotOpenWindow() {
        val coalescer = MoveCoalescer(intervalMs = 16L) { 100L }
        assertEquals(MoveCoalescer.MoveFlush.EMPTY, coalescer.accumulate(0, 0))
        assertFalse(coalescer.hasPending)
    }

    @Test
    fun highFrequencyInput_preservesTotalDisplacement() {
        var now = 0L
        val coalescer = MoveCoalescer(intervalMs = 16L) { now }
        var sentX = 0
        var sentY = 0
        var reports = 0
        var flushAt = Long.MAX_VALUE

        fun send(flush: MoveCoalescer.MoveFlush) {
            if (flush.dx != 0 || flush.dy != 0) {
                sentX += flush.dx
                sentY += flush.dy
                reports++
            }
        }

        repeat(120) {
            now += 4L // 250Hz 触控采样
            val decision = coalescer.accumulate(2, -3)
            if (decision.delayMs == 0L) {
                flushAt = Long.MAX_VALUE
                send(decision)
            } else if (flushAt == Long.MAX_VALUE) {
                flushAt = now + decision.delayMs
            }
            // 模拟到期的一次性冲刷任务
            if (now >= flushAt) {
                flushAt = Long.MAX_VALUE
                send(coalescer.drain())
            }
        }
        send(coalescer.drain())

        assertEquals(120 * 2, sentX)
        assertEquals(120 * -3, sentY)
        // 16ms 窗口 + 4ms 采样量化，约 24 帧，显著少于 120 次原始输入
        assertTrue(reports in 20..31)
        assertFalse(coalescer.hasPending)
    }
}
