package com.pocketmouse.input

import com.pocketmouse.data.MouseSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollControllerTest {

    @Test
    fun fingerUp_producesNegativeWheelAndDownPositive() {
        val controller = ScrollController()
        assertEquals(-1, controller.toWheel(-24f))
        assertEquals(1, controller.toWheel(24f))
    }

    @Test
    fun smallScrolls_accumulateFractionalRemainder() {
        val controller = ScrollController()
        val outputs = listOf(controller.toWheel(-10f), controller.toWheel(-10f), controller.toWheel(-10f))
        assertEquals(listOf(0, -1, 0), outputs)
        assertEquals(-1, outputs.sum())
    }

    @Test
    fun scrollSensitivity_scalesWheelCounts() {
        val controller = ScrollController(MouseSettings(scrollSensitivity = 2.0f))
        assertEquals(-1, controller.toWheel(-12f))
    }

    @Test
    fun reset_clearsAccumulatedRemainder() {
        val controller = ScrollController()
        assertEquals(0, controller.toWheel(-10f))
        controller.reset()
        assertEquals(0, controller.toWheel(-10f))
    }

    @Test
    fun updateSettings_appliesNewSensitivityAndResets() {
        val controller = ScrollController()
        controller.toWheel(-10f)
        controller.updateSettings(MouseSettings(scrollSensitivity = 2.0f))
        assertEquals(-1, controller.toWheel(-12f))
    }
}
