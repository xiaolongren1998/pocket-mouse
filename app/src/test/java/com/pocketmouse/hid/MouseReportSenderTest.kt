package com.pocketmouse.hid

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MouseReportSenderTest {

    private class FakeTransport(
        var ready: Boolean = true,
        var shouldFail: (ByteArray) -> Boolean = { false }
    ) : ReportTransport {
        val sent = mutableListOf<ByteArray>()

        override val isReady: Boolean
            get() = ready

        override fun sendRaw(report: ByteArray): Boolean {
            if (shouldFail(report)) return false
            sent += report.copyOf()
            return true
        }
    }

    private fun ByteArray.hex(): String = joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    @Test
    fun clickLeft_sendsDownThenUp() {
        val transport = FakeTransport()
        val sender = MouseReportSender(transport)

        assertTrue(sender.click(MouseButton.LEFT))

        assertEquals(listOf("01 00 00 00", "00 00 00 00"), transport.sent.map { it.hex() })
        assertEquals(0, sender.heldButtons)
        assertTrue(transport.sent.all { it.size == 4 })
    }

    @Test
    fun heldButton_isKeptInMoveReports() {
        val transport = FakeTransport()
        val sender = MouseReportSender(transport)

        assertTrue(sender.buttonDown(MouseButton.LEFT))
        assertEquals(0x01, sender.heldButtons)
        assertTrue(sender.move(5, -3))
        assertTrue(sender.buttonUp(MouseButton.LEFT))
        assertEquals(0, sender.heldButtons)

        assertEquals(
            listOf("01 00 00 00", "01 05 FD 00", "00 00 00 00"),
            transport.sent.map { it.hex() }
        )
    }

    @Test
    fun rightButton_usesRightMaskAndDoesNotAffectLeft() {
        val transport = FakeTransport()
        val sender = MouseReportSender(transport)

        assertTrue(sender.buttonDown(MouseButton.RIGHT))
        assertTrue(sender.buttonDown(MouseButton.LEFT))
        assertTrue(sender.buttonUp(MouseButton.RIGHT))

        assertEquals(0x01, sender.heldButtons)
        assertEquals(
            listOf("02 00 00 00", "03 00 00 00", "01 00 00 00"),
            transport.sent.map { it.hex() }
        )
    }

    @Test
    fun largeMove_isSplitAcrossMultipleReports() {
        val transport = FakeTransport()
        val sender = MouseReportSender(transport)

        assertTrue(sender.move(300, 0))

        assertEquals(
            listOf("00 7F 00 00", "00 7F 00 00", "00 2E 00 00"),
            transport.sent.map { it.hex() }
        )
        assertEquals(300, transport.sent.sumOf { (it[1].toInt() and 0xFF).toByte().toInt() })
    }

    @Test
    fun scroll_keepsHeldButtonMask() {
        val transport = FakeTransport()
        val sender = MouseReportSender(transport)

        assertTrue(sender.buttonDown(MouseButton.MIDDLE))
        assertTrue(sender.scroll(-2))

        assertEquals(
            listOf("04 00 00 00", "04 00 00 FE"),
            transport.sent.map { it.hex() }
        )
    }

    @Test
    fun releaseAll_sendsZeroReportAndClearsHeldState() {
        val transport = FakeTransport()
        val sender = MouseReportSender(transport)

        assertTrue(sender.buttonDown(MouseButton.LEFT))
        assertTrue(sender.releaseAll())

        assertEquals(0, sender.heldButtons)
        assertEquals("00 00 00 00", transport.sent.last().hex())
    }

    @Test
    fun sendFailure_doesNotAdvanceButtonState() {
        val transport = FakeTransport(ready = false)
        val sender = MouseReportSender(transport)

        assertFalse(sender.buttonDown(MouseButton.LEFT))
        assertEquals(0, sender.heldButtons)
        assertTrue(transport.sent.isEmpty())

        transport.ready = true
        assertTrue(sender.buttonDown(MouseButton.LEFT))
        assertEquals(0x01, sender.heldButtons)
    }

    @Test
    fun failedMove_stopsSendingRemainingChunks() {
        val transport = FakeTransport(shouldFail = { it[1].toInt() == 127 })
        val sender = MouseReportSender(transport)

        assertFalse(sender.move(300, 0))
        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun releaseAll_whenSendFails_stillClearsLocalState() {
        val transport = FakeTransport()
        val sender = MouseReportSender(transport)

        assertTrue(sender.buttonDown(MouseButton.LEFT))
        transport.ready = false
        assertFalse(sender.releaseAll())
        assertEquals(0, sender.heldButtons)
    }

    @Test
    fun reset_clearsHeldButtonsWithoutSending() {
        val transport = FakeTransport()
        val sender = MouseReportSender(transport)

        assertTrue(sender.buttonDown(MouseButton.LEFT))
        val sentBefore = transport.sent.size
        sender.reset()

        assertEquals(0, sender.heldButtons)
        assertEquals(sentBefore, transport.sent.size)
    }

    @Test
    fun buildReports_areExactBytes() {
        val report = HidReportBuilder.encode(MouseReport(buttons = 0x01, x = -10, y = 10, wheel = 1))
        assertArrayEquals(byteArrayOf(0x01, (-10).toByte(), 0x0A, 0x01), report)
    }
}
