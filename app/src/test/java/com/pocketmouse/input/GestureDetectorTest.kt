package com.pocketmouse.input

import org.junit.Assert.assertEquals
import org.junit.Test

class GestureDetectorTest {

    @Test
    fun singleTap_emitsTap() {
        val detector = GestureDetector()
        assertEquals(emptyList<Gesture>(), detector.handle(TouchEvent.Down(1, 100f, 100f, 1000L)))
        assertEquals(listOf(Gesture.Tap), detector.handle(TouchEvent.Up(1, 100f, 100f, 1050L)))
        assertEquals(GestureDetector.Mode.IDLE, detector.mode)
    }

    @Test
    fun doubleTap_withinWindow_emitsTapThenDoubleTap() {
        val detector = GestureDetector()
        detector.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        assertEquals(listOf(Gesture.Tap), detector.handle(TouchEvent.Up(1, 100f, 100f, 1050L)))
        detector.handle(TouchEvent.Down(1, 104f, 102f, 1200L))
        assertEquals(listOf(Gesture.DoubleTap), detector.handle(TouchEvent.Up(1, 104f, 102f, 1250L)))
    }

    @Test
    fun twoTapsBeyondWindow_areTwoIndependentTaps() {
        val detector = GestureDetector()
        detector.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        detector.handle(TouchEvent.Up(1, 100f, 100f, 1050L))
        detector.handle(TouchEvent.Down(1, 100f, 100f, 1500L))
        assertEquals(listOf(Gesture.Tap), detector.handle(TouchEvent.Up(1, 100f, 100f, 1550L)))
    }

    @Test
    fun moveBeyondSlop_emitsCursorMoveAndSuppressesTap() {
        val detector = GestureDetector()
        detector.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        assertEquals(
            listOf(Gesture.CursorMove(30f, 0f, 20L)),
            detector.handle(TouchEvent.Move(1, 130f, 100f, 1020L))
        )
        assertEquals(emptyList<Gesture>(), detector.handle(TouchEvent.Up(1, 130f, 100f, 1040L)))
    }

    @Test
    fun longPressThenMove_entersLongPressDrag() {
        val detector = GestureDetector()
        detector.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        assertEquals(listOf(Gesture.LongPressDragCandidate), detector.onTimeTick(1350L))
        assertEquals(
            listOf(Gesture.DragStart, Gesture.DragMove(30f, 0f, 10L)),
            detector.handle(TouchEvent.Move(1, 130f, 100f, 1360L))
        )
        assertEquals(GestureDetector.Mode.DRAGGING, detector.mode)
        assertEquals(listOf(Gesture.DragEnd), detector.handle(TouchEvent.Up(1, 130f, 100f, 1400L)))
    }

    @Test
    fun longPressWithoutMove_thenUp_isCancelledWithoutTap() {
        val detector = GestureDetector()
        detector.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        assertEquals(listOf(Gesture.LongPressDragCandidate), detector.onTimeTick(1350L))
        assertEquals(
            listOf(Gesture.LongPressDragCancelled),
            detector.handle(TouchEvent.Up(1, 100f, 100f, 1400L))
        )
        assertEquals(GestureDetector.Mode.IDLE, detector.mode)
    }

    @Test
    fun longPressDragDisabled_noCandidateAndNoTapAfterTimeout() {
        val detector = GestureDetector(GestureConfig(longPressDragEnabled = false))
        detector.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        assertEquals(emptyList<Gesture>(), detector.onTimeTick(1500L))
        assertEquals(emptyList<Gesture>(), detector.handle(TouchEvent.Up(1, 100f, 100f, 1600L)))
    }

    @Test
    fun twoFingerVerticalMove_emitsScrollOnly() {
        val detector = GestureDetector()
        detector.handle(TouchEvent.Down(1, 100f, 200f, 1000L))
        assertEquals(emptyList<Gesture>(), detector.handle(TouchEvent.Down(2, 200f, 200f, 1010L)))
        assertEquals(GestureDetector.Mode.TWO_FINGER_SCROLL, detector.mode)
        assertEquals(listOf(Gesture.Scroll(-15f)), detector.handle(TouchEvent.Move(1, 100f, 170f, 1020L)))
        assertEquals(listOf(Gesture.Scroll(-30f)), detector.handle(TouchEvent.Move(2, 200f, 140f, 1030L)))
        assertEquals(emptyList<Gesture>(), detector.handle(TouchEvent.Up(1, 100f, 170f, 1040L)))
        assertEquals(emptyList<Gesture>(), detector.handle(TouchEvent.Up(2, 200f, 140f, 1050L)))
        assertEquals(GestureDetector.Mode.IDLE, detector.mode)
    }

    @Test
    fun cancelDuringDrag_emitsDragEnd() {
        val detector = GestureDetector()
        detector.handle(TouchEvent.Down(1, 100f, 100f, 1000L))
        detector.onTimeTick(1350L)
        detector.handle(TouchEvent.Move(1, 130f, 100f, 1360L))
        assertEquals(listOf(Gesture.DragEnd), detector.handle(TouchEvent.Cancel(1400L)))
        assertEquals(GestureDetector.Mode.IDLE, detector.mode)
    }
}
