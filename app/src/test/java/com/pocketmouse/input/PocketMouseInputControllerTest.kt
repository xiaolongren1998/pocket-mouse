package com.pocketmouse.input

import com.pocketmouse.data.AccelerationMode
import com.pocketmouse.data.InputMode
import com.pocketmouse.data.MouseSettings
import com.pocketmouse.hid.MouseButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PocketMouseInputControllerTest {

    private class FakeSink : MouseCommandSink {
        val received = mutableListOf<MouseCommand>()
        override fun accept(command: MouseCommand) {
            received += command
        }

        fun drain(): List<MouseCommand> {
            val snapshot = received.toList()
            received.clear()
            return snapshot
        }
    }

    private fun controller(
        sink: FakeSink,
        settings: MouseSettings = MouseSettings(accelerationMode = AccelerationMode.OFF)
    ): PocketMouseInputController = PocketMouseInputController(sink, settings)

    @Test
    fun tap_sendsLeftClickAndRespectsTapToClickSetting() {
        val sink = FakeSink()
        val controller = controller(sink)
        controller.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        controller.handle(TouchEvent.Up(1, 100f, 100f, 1050L))
        assertEquals(
            listOf(MouseCommand.ButtonDown(MouseButton.LEFT), MouseCommand.ButtonUp(MouseButton.LEFT)),
            sink.drain()
        )

        controller.setSettings(
            MouseSettings(accelerationMode = AccelerationMode.OFF, tapToClickEnabled = false)
        )
        controller.handle(TouchEvent.Down(1, 100f, 100f, 2000L))
        controller.handle(TouchEvent.Up(1, 100f, 100f, 2050L))
        assertEquals(emptyList<MouseCommand>(), sink.drain())
    }

    @Test
    fun doubleTap_sendsTwoLeftClicks() {
        val sink = FakeSink()
        val controller = controller(sink)
        controller.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        controller.handle(TouchEvent.Up(1, 100f, 100f, 1050L))
        controller.handle(TouchEvent.Down(1, 102f, 100f, 1200L))
        controller.handle(TouchEvent.Up(1, 102f, 100f, 1250L))
        assertEquals(
            listOf(
                MouseCommand.ButtonDown(MouseButton.LEFT),
                MouseCommand.ButtonUp(MouseButton.LEFT),
                MouseCommand.ButtonDown(MouseButton.LEFT),
                MouseCommand.ButtonUp(MouseButton.LEFT)
            ),
            sink.drain()
        )
    }

    @Test
    fun doubleTap_whenTapToClickDisabled_sendsNothing() {
        val sink = FakeSink()
        val controller = controller(
            sink,
            MouseSettings(accelerationMode = AccelerationMode.OFF, tapToClickEnabled = false)
        )
        controller.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        controller.handle(TouchEvent.Up(1, 100f, 100f, 1050L))
        controller.handle(TouchEvent.Down(1, 102f, 100f, 1200L))
        controller.handle(TouchEvent.Up(1, 102f, 100f, 1250L))
        assertEquals(emptyList<MouseCommand>(), sink.drain())
    }

    @Test
    fun rightClick_sendsRightDownAndUp() {
        val sink = FakeSink()
        val controller = controller(sink)
        controller.onRightClick()
        assertEquals(
            listOf(MouseCommand.ButtonDown(MouseButton.RIGHT), MouseCommand.ButtonUp(MouseButton.RIGHT)),
            sink.drain()
        )
    }

    @Test
    fun singleFingerMove_mapsPixelsToRelativeMove() {
        val sink = FakeSink()
        val controller = controller(sink)
        controller.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        controller.handle(TouchEvent.Move(1, 150f, 100f, 1020L))
        assertEquals(listOf(MouseCommand.Move(31, 0)), sink.drain())
        controller.handle(TouchEvent.Up(1, 150f, 100f, 1040L))
        assertEquals(emptyList<MouseCommand>(), sink.drain())
    }

    @Test
    fun airMouseRotation_onlyMovesInAirMode() {
        val sink = FakeSink()
        val controller = controller(sink)
        controller.onAirMouseRotation(AirRotationDelta(10f, 0f), 20L)
        assertEquals(emptyList<MouseCommand>(), sink.drain())

        controller.setSettings(
            MouseSettings(
                inputMode = InputMode.AIR_MOUSE,
                accelerationMode = AccelerationMode.OFF
            )
        )
        controller.onAirMouseRotation(AirRotationDelta(10f, 0f), 20L)
        // 10° * 16px/° * 0.62 = 99.2 -> 99
        assertEquals(listOf(MouseCommand.Move(99, 0)), sink.drain())

        controller.onAirMouseRotation(AirRotationDelta(0f, -5f), 20L)
        assertEquals(listOf(MouseCommand.Move(0, -49)), sink.drain())
    }

    @Test
    fun airMouseRotation_respectsConnectedState() {
        val sink = FakeSink()
        val controller = controller(
            sink,
            MouseSettings(
                inputMode = InputMode.AIR_MOUSE,
                accelerationMode = AccelerationMode.OFF
            )
        )
        controller.setConnected(false)
        controller.onAirMouseRotation(AirRotationDelta(10f, 10f), 20L)
        assertEquals(listOf(MouseCommand.ReleaseAll), sink.drain())
    }

    @Test
    fun twoFingerScroll_sendsWheelAndSuppressesCursorMove() {
        val sink = FakeSink()
        val controller = controller(sink)
        controller.handle(TouchEvent.Down(1, 100f, 200f, 1000L))
        controller.handle(TouchEvent.Down(2, 200f, 200f, 1010L))
        controller.handle(TouchEvent.Move(1, 100f, 170f, 1020L))
        controller.handle(TouchEvent.Move(2, 200f, 140f, 1030L))
        assertEquals(
            listOf(MouseCommand.Scroll(-1), MouseCommand.Scroll(-1)),
            sink.drain()
        )
    }

    @Test
    fun longPressDrag_sendsLeftDownThenMoveThenUp() {
        val sink = FakeSink()
        val controller = controller(sink)
        controller.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        assertEquals(emptyList<MouseCommand>(), controller.onTimeTick(1350L))
        controller.handle(TouchEvent.Move(1, 150f, 100f, 1360L))
        assertEquals(
            listOf(MouseCommand.ButtonDown(MouseButton.LEFT), MouseCommand.Move(31, 0)),
            sink.drain()
        )
        controller.handle(TouchEvent.Up(1, 150f, 100f, 1400L))
        assertEquals(listOf(MouseCommand.ButtonUp(MouseButton.LEFT)), sink.drain())
    }

    @Test
    fun lockedDrag_holdsButtonMovesAndSuppressesTap() {
        val sink = FakeSink()
        val controller = controller(sink)
        controller.onLockedDragToggle()
        assertEquals(listOf(MouseCommand.ButtonDown(MouseButton.LEFT)), sink.drain())
        assertTrue(controller.isLocked)

        controller.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        controller.handle(TouchEvent.Move(1, 150f, 100f, 1020L))
        assertEquals(listOf(MouseCommand.Move(31, 0)), sink.drain())
        controller.handle(TouchEvent.Up(1, 150f, 100f, 1040L))
        assertEquals(emptyList<MouseCommand>(), sink.drain())

        controller.onLockedDragToggle()
        assertEquals(listOf(MouseCommand.ButtonUp(MouseButton.LEFT)), sink.drain())
        assertFalse(controller.isLocked)
    }

    @Test
    fun lockedDragDisabled_toggleDoesNothing() {
        val sink = FakeSink()
        val controller = controller(
            sink,
            MouseSettings(accelerationMode = AccelerationMode.OFF, lockedDragEnabled = false)
        )
        controller.onLockedDragToggle()
        assertEquals(emptyList<MouseCommand>(), sink.drain())
        assertFalse(controller.isLocked)
    }

    @Test
    fun disconnect_forceReleasesAndIgnoresFurtherInput() {
        val sink = FakeSink()
        val controller = controller(sink)
        controller.onLockedDragToggle()
        assertEquals(listOf(MouseCommand.ButtonDown(MouseButton.LEFT)), sink.drain())

        controller.setConnected(false)
        assertEquals(
            listOf(MouseCommand.ButtonUp(MouseButton.LEFT), MouseCommand.ReleaseAll),
            sink.drain()
        )
        controller.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        controller.handle(TouchEvent.Up(1, 100f, 100f, 1050L))
        controller.onTouchMove(50f, 0f, 16L)
        controller.onRightClick()
        controller.onLockedDragToggle()
        assertEquals(emptyList<MouseCommand>(), sink.drain())

        controller.setConnected(true)
        controller.onTap()
        assertEquals(
            listOf(MouseCommand.ButtonDown(MouseButton.LEFT), MouseCommand.ButtonUp(MouseButton.LEFT)),
            sink.drain()
        )
    }

    @Test
    fun independentButtonPad_emitsDownThenUpAndIgnoresInputWhenDisconnected() {
        val sink = FakeSink()
        val controller = controller(sink)
        controller.onButtonDown(MouseButton.LEFT)
        controller.onButtonDown(MouseButton.RIGHT)
        controller.onButtonUp(MouseButton.LEFT)
        controller.onButtonUp(MouseButton.RIGHT)
        assertEquals(
            listOf(
                MouseCommand.ButtonDown(MouseButton.LEFT),
                MouseCommand.ButtonDown(MouseButton.RIGHT),
                MouseCommand.ButtonUp(MouseButton.LEFT),
                MouseCommand.ButtonUp(MouseButton.RIGHT)
            ),
            sink.drain()
        )

        controller.setConnected(false)
        controller.onButtonDown(MouseButton.LEFT)
        controller.onButtonUp(MouseButton.LEFT)
        assertEquals(listOf(MouseCommand.ReleaseAll), sink.drain())
    }

    @Test
    fun interfaceMethods_scrollAndDragMoveUseSameEngines() {
        val sink = FakeSink()
        val controller = controller(sink)
        controller.onScroll(-24f)
        controller.onLongPressDragStart()
        controller.onDragMove(50f, 0f, 16L)
        controller.onDragEnd()
        assertEquals(
            listOf(
                MouseCommand.Scroll(-1),
                MouseCommand.ButtonDown(MouseButton.LEFT),
                MouseCommand.Move(31, 0),
                MouseCommand.ButtonUp(MouseButton.LEFT)
            ),
            sink.drain()
        )
    }

    @Test
    fun discreteEvents_emitButtonScrollAndDragFeedback() {
        val sink = FakeSink()
        val feedback = mutableListOf<FeedbackEvent>()
        val controller = PocketMouseInputController(
            sink,
            MouseSettings(accelerationMode = AccelerationMode.OFF),
            feedbackListener = feedback::add
        )
        controller.onButtonDown(MouseButton.LEFT)
        controller.onButtonUp(MouseButton.LEFT)
        controller.onScroll(-24f)
        controller.onLockedDragToggle()
        controller.onLockedDragToggle()
        assertEquals(
            listOf(
                FeedbackEvent.BUTTON_DOWN,
                FeedbackEvent.BUTTON_UP,
                FeedbackEvent.SCROLL_NOTCH,
                FeedbackEvent.BUTTON_DOWN,
                FeedbackEvent.DRAG_LOCKED,
                FeedbackEvent.BUTTON_UP,
                FeedbackEvent.DRAG_UNLOCKED
            ),
            feedback
        )
    }
}
