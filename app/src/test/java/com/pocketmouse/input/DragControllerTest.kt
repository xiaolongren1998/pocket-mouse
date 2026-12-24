package com.pocketmouse.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DragControllerTest {

    @Test
    fun longPressDrag_lifecycleEmitsDownAndUp() {
        val controller = DragController()
        assertEquals(emptyList<MouseCommand>(), controller.onLongPressCandidate())
        assertEquals(DragMode.LONG_PRESS_PENDING, controller.mode)
        assertEquals(listOf(MouseCommand.ButtonDown(MouseButton.LEFT)), controller.onDragStart())
        assertTrue(controller.isDragMoveAllowed)
        assertEquals(listOf(MouseCommand.ButtonUp(MouseButton.LEFT)), controller.onDragEnd())
        assertFalse(controller.isButtonHeld)
        assertEquals(DragMode.IDLE, controller.mode)
    }

    @Test
    fun longPressCancelled_emitsNoButtonCommand() {
        val controller = DragController()
        controller.onLongPressCandidate()
        assertEquals(emptyList<MouseCommand>(), controller.onLongPressCancelled())
        assertEquals(DragMode.IDLE, controller.mode)
    }

    @Test
    fun lockedDrag_toggleDownAndUp() {
        val controller = DragController()
        assertEquals(listOf(MouseCommand.ButtonDown(MouseButton.LEFT)), controller.toggleLockedDrag())
        assertTrue(controller.isLocked)
        assertTrue(controller.isDragMoveAllowed)
        assertEquals(listOf(MouseCommand.ButtonUp(MouseButton.LEFT)), controller.toggleLockedDrag())
        assertFalse(controller.isLocked)
    }

    @Test
    fun lockedToggleDuringLongPressDrag_doesNotDuplicateDown() {
        val controller = DragController()
        controller.onLongPressCandidate()
        controller.onDragStart()
        assertEquals(emptyList<MouseCommand>(), controller.toggleLockedDrag())
        assertTrue(controller.isLocked)
        assertEquals(listOf(MouseCommand.ButtonUp(MouseButton.LEFT)), controller.toggleLockedDrag())
    }

    @Test
    fun forceRelease_emitsButtonUpOnlyWhenHeldAndResets() {
        val controller = DragController()
        assertEquals(emptyList<MouseCommand>(), controller.forceRelease())

        controller.toggleLockedDrag()
        assertEquals(listOf(MouseCommand.ButtonUp(MouseButton.LEFT)), controller.forceRelease())
        assertEquals(DragMode.IDLE, controller.mode)
        assertEquals(emptyList<MouseCommand>(), controller.forceRelease())
    }
}
