package com.pocketmouse.hid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HidReportBuilderTest {

    private fun ByteArray.hex(): String = joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    @Test
    fun descriptor_matchesProtocolDocument() {
        val expected = "05 01 09 02 A1 01 09 01 A1 00 05 09 19 01 29 03 " +
            "15 00 25 01 95 03 75 01 81 02 " +
            "95 01 75 05 81 03 " +
            "05 01 09 30 09 31 09 38 " +
            "15 81 25 7F 75 08 95 03 81 06 " +
            "C0 C0"
        assertEquals(expected, HidDescriptor.mouseReportDescriptor.hex())
        assertEquals(52, HidDescriptor.mouseReportDescriptor.size)
    }

    @Test
    fun idleReport_isAllZero() {
        assertEquals("00 00 00 00", HidReportBuilder.build(0).hex())
        assertEquals(4, HidReportBuilder.build(0).size)
    }

    @Test
    fun moveReport_matchesDocumentExample() {
        val report = HidReportBuilder.build(buttons = 0, x = 20, y = 10)
        assertEquals("00 14 0A 00", report.hex())
    }

    @Test
    fun buttonReports_matchDocumentExamples() {
        assertEquals("01 00 00 00", HidReportBuilder.build(MouseButton.LEFT.mask).hex())
        assertEquals("02 00 00 00", HidReportBuilder.build(MouseButton.RIGHT.mask).hex())
        assertEquals("04 00 00 00", HidReportBuilder.build(MouseButton.MIDDLE.mask).hex())
        assertEquals("03 00 00 00", HidReportBuilder.build(0x03).hex())
    }

    @Test
    fun scrollReport_upOneIs0xFF() {
        val report = HidReportBuilder.build(buttons = 0, wheel = -1)
        assertEquals("00 00 00 FF", report.hex())
    }

    @Test
    fun negativeMovement_isTwosComplement() {
        val report = HidReportBuilder.build(buttons = 0, x = -1, y = -127)
        assertEquals("00 FF 81 00", report.hex())
    }

    @Test
    fun build_rejectsOutOfRangeValues() {
        assertThrows(IllegalArgumentException::class.java) {
            HidReportBuilder.build(buttons = 0, x = 128)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HidReportBuilder.build(buttons = 0, y = -128)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HidReportBuilder.build(buttons = 0, wheel = 200)
        }
        assertThrows(IllegalArgumentException::class.java) {
            HidReportBuilder.build(buttons = 0x08)
        }
    }

    @Test
    fun splitMove_zeroDelta_producesNoReports() {
        assertTrue(HidReportBuilder.splitMove(buttons = 0, dx = 0, dy = 0).isEmpty())
    }

    @Test
    fun splitMove_largePositiveDelta_isSplitIntoInt8Chunks() {
        val reports = HidReportBuilder.splitMove(buttons = 0, dx = 300, dy = 0)
        assertEquals(3, reports.size)
        assertEquals(127, reports[0].x)
        assertEquals(127, reports[1].x)
        assertEquals(46, reports[2].x)
        assertEquals(0, reports.sumOf { it.y })
    }

    @Test
    fun splitMove_largeNegativeDelta_preservesTotalAndButtons() {
        val reports = HidReportBuilder.splitMove(buttons = MouseButton.LEFT.mask, dx = -300, dy = -200)
        assertTrue(reports.all { it.buttons == 0x01 })
        assertEquals(-300, reports.sumOf { it.x })
        assertEquals(-200, reports.sumOf { it.y })
        assertTrue(reports.all { it.x in -127..127 && it.y in -127..127 })
    }

    @Test
    fun splitMove_everyEncodedReportIsFourBytes() {
        val reports = HidReportBuilder.splitMove(buttons = 0x03, dx = 500, dy = -500)
        assertTrue(reports.isNotEmpty())
        assertTrue(reports.all { HidReportBuilder.encode(it).size == 4 })
    }

    @Test
    fun splitWheel_splitsOutOfRangeWheelAndKeepsButtons() {
        val reports = HidReportBuilder.splitWheel(buttons = MouseButton.RIGHT.mask, wheel = -300)
        assertEquals(listOf(-127, -127, -46), reports.map { it.wheel })
        assertTrue(reports.all { it.buttons == 0x02 })
    }
}
