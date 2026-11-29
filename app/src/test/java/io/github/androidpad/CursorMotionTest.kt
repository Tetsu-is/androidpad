package io.github.androidpad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CursorMotionTest {
    private val clock = ManualClock()
    private val emitted = mutableListOf<MouseInput>()
    private val motion = cursorMotion(2f, emitted::add)

    @Test
    fun realMotionIsEmittedImmediatelyAndScaledByDensity() {
        motion.submit(MouseInput.Move(4f, -2f))
        motion.submit(MouseInput.Move(2f, 0f))

        assertEquals(listOf(MouseInput.Move(5f, -2.5f), MouseInput.Move(2.5f, 0f)), emitted)
    }

    @Test
    fun predictsAfterTwelveMillisecondsUsingSmoothedTimestampedVelocity() {
        motion.submit(MouseInput.Move(0.4f, 0f))
        clock.advanceTo(4)
        motion.submit(MouseInput.Move(0.4f, 0f))

        assertEquals(16L, clock.scheduled?.time)
        assertEquals(listOf(MouseInput.Move(0.5f, 0f), MouseInput.Move(0.5f, 0f)), emitted)

        clock.advanceTo(16)

        assertEquals(MouseInput.Move(1.5f, 0f), emitted.last())
        assertNull(clock.scheduled)
    }

    @Test
    fun predictionDisplacementIsLimitedToTwoHidCounts() {
        motion.submit(MouseInput.Move(4f, 0f))
        clock.advanceTo(1)
        motion.submit(MouseInput.Move(4f, 0f))
        clock.advanceTo(13)

        assertEquals(MouseInput.Move(2f, 0f), emitted.last())
    }

    @Test
    fun realForwardMotionPaysPredictionDebtAndReverseMotionPassesThrough() {
        motion.submit(MouseInput.Move(0.4f, 0f))
        clock.advanceTo(4)
        motion.submit(MouseInput.Move(0.4f, 0f))
        clock.advanceTo(16)
        clock.advanceTo(17)
        motion.submit(MouseInput.Move(0.4f, 0f))

        assertEquals(3, emitted.size)

        clock.advanceTo(18)
        motion.submit(MouseInput.Move(-0.4f, 0f))
        assertEquals(MouseInput.Move(-0.5f, 0f), emitted.last())
    }

    @Test
    fun repeatedPredictionsKeepTotalOutstandingDebtWithinTwoCounts() {
        motion.submit(MouseInput.Move(0.4f, 0f))
        clock.advanceTo(4)
        motion.submit(MouseInput.Move(0.4f, 0f))

        var actualTotal = 1.0
        repeat(8) {
            val predictionTime = clock.scheduled?.time ?: return@repeat
            clock.advanceTo(predictionTime)
            clock.advanceTo(clock.now + 1)
            motion.submit(MouseInput.Move(0.01f, 0f))
            actualTotal += 0.025

            val emittedTotal = emitted.filterIsInstance<MouseInput.Move>().sumOf { it.dx.toDouble() }
            assertTrue(emittedTotal - actualTotal <= 2.0001)
        }
    }

    @Test
    fun directionChangeCancelsOutstandingPredictionAndUsesRealReverseDelta() {
        motion.submit(MouseInput.Move(0.4f, 0f))
        clock.advanceTo(4)
        motion.submit(MouseInput.Move(0.4f, 0f))
        clock.advanceTo(16)
        motion.submit(MouseInput.Move(-0.4f, 0f))
        val countAfterReverse = emitted.size
        clock.advanceTo(30)

        assertEquals(MouseInput.Move(-0.5f, 0f), emitted[countAfterReverse - 1])
        assertEquals(countAfterReverse, emitted.size)
        assertNull(clock.scheduled)
    }

    @Test
    fun lateCallbackPredictsAtMostEighteenMillisecondsAndIgnoresLaterCallbacks() {
        motion.submit(MouseInput.Move(0.4f, 0f))
        clock.advanceTo(4)
        motion.submit(MouseInput.Move(0.4f, 0f))

        clock.advanceTo(18)
        assertEquals(MouseInput.Move(1.75f, 0f), emitted.last())

        val countAfterPrediction = emitted.size
        motion.submit(MouseInput.Move(0.4f, 0f))
        clock.advanceTo(40)
        assertEquals(countAfterPrediction, emitted.size)
    }

    @Test
    fun cancelAndGestureEndRemovePredictionAndResetVelocityAndDebt() {
        motion.submit(MouseInput.Move(0.4f, 0f))
        clock.advanceTo(4)
        motion.submit(MouseInput.Move(0.4f, 0f))
        motion.cancel()
        clock.advanceTo(16)
        assertEquals(2, emitted.size)
        assertNull(clock.scheduled)

        motion.submit(MouseInput.Move(0.4f, 0f))
        assertNull(clock.scheduled)

        clock.advanceTo(20)
        motion.submit(MouseInput.Move(0.4f, 0f))
        motion.endMotion()
        clock.advanceTo(32)
        assertEquals(4, emitted.size)
        assertNull(clock.scheduled)
    }

    @Test
    fun idleResumeNeedsTwoSamplesBeforePrediction() {
        motion.submit(MouseInput.Move(0.4f, 0f))
        clock.advanceTo(60)
        motion.submit(MouseInput.Move(0.4f, 0f))

        assertNull(clock.scheduled)

        clock.advanceTo(64)
        motion.submit(MouseInput.Move(0.4f, 0f))
        assertEquals(76L, clock.scheduled?.time)
    }

    @Test
    fun buttonAndScrollPassImmediatelyAndResetPrediction() {
        val button = MouseInput.Button(MouseButton.Left, true)
        val scroll = MouseInput.Scroll(3f)
        motion.submit(MouseInput.Move(0.4f, 0f))
        clock.advanceTo(4)
        motion.submit(MouseInput.Move(0.4f, 0f))
        motion.submit(button)
        motion.submit(MouseInput.Move(0.4f, 0f))
        motion.submit(scroll)
        clock.advanceTo(16)

        assertEquals(
            listOf(
                MouseInput.Move(0.5f, 0f),
                MouseInput.Move(0.5f, 0f),
                button,
                MouseInput.Move(0.5f, 0f),
                scroll,
            ),
            emitted,
        )
        assertNull(clock.scheduled)
    }

    @Test
    fun draggingDisablesPredictionUntilButtonReleaseAndFreshSamples() {
        val down = MouseInput.Button(MouseButton.Left, true)
        val up = MouseInput.Button(MouseButton.Left, false)
        motion.submit(down)
        motion.endMotion()
        motion.submit(MouseInput.Move(0.4f, 0f))
        clock.advanceTo(4)
        motion.submit(MouseInput.Move(0.4f, 0f))
        assertNull(clock.scheduled)

        motion.submit(up)
        motion.submit(MouseInput.Move(0.4f, 0f))
        assertNull(clock.scheduled)
        clock.advanceTo(8)
        motion.submit(MouseInput.Move(0.4f, 0f))
        assertEquals(20L, clock.scheduled?.time)
    }

    @Test
    fun fastScrollReleaseContinuesWithDecayingInertia() {
        motion.submit(MouseInput.Scroll(10f))
        clock.advanceTo(10)
        motion.submit(MouseInput.Scroll(10f))
        emitted.clear()
        clock.advanceTo(15)
        motion.releaseScroll()

        assertEquals(31L, clock.scheduled?.time)
        clock.advanceTo(31)
        clock.advanceTo(47)
        val deltas = emitted.map { (it as MouseInput.Scroll).delta }

        assertEquals(2, deltas.size)
        assertTrue(deltas[0] > 0f && deltas[1] > 0f && deltas[1] < deltas[0])
    }

    @Test
    fun slowOrStaleScrollReleaseDoesNotStartInertia() {
        motion.submit(MouseInput.Scroll(1f))
        clock.advanceTo(10)
        motion.submit(MouseInput.Scroll(1f))
        motion.releaseScroll()
        assertNull(clock.scheduled)

        motion.submit(MouseInput.Scroll(10f))
        clock.advanceTo(20)
        motion.submit(MouseInput.Scroll(10f))
        clock.advanceTo(100)
        motion.releaseScroll()
        assertNull(clock.scheduled)
    }

    @Test
    fun touchOrButtonStopsInertia() {
        motion.submit(MouseInput.Scroll(10f))
        clock.advanceTo(10)
        motion.submit(MouseInput.Scroll(10f))
        motion.releaseScroll()
        motion.stopInertia()
        assertNull(clock.scheduled)

        motion.submit(MouseInput.Scroll(10f))
        clock.advanceTo(20)
        motion.submit(MouseInput.Scroll(10f))
        motion.releaseScroll()
        motion.submit(MouseInput.Button(MouseButton.Left, true))
        assertNull(clock.scheduled)
    }

    private fun cursorMotion(density: Float, emit: (MouseInput) -> Unit): CursorMotion =
        CursorMotion(density, { clock.now }, clock::post, clock::remove, emit)

    private class ManualClock {
        data class Task(val callback: Runnable, val time: Long)

        var now = 0L
            private set
        var scheduled: Task? = null
            private set

        fun post(callback: Runnable, time: Long) {
            check(scheduled == null)
            scheduled = Task(callback, time)
        }

        fun remove(callback: Runnable) {
            if (scheduled?.callback == callback) scheduled = null
        }

        fun advanceTo(time: Long) {
            now = time
            val next = scheduled ?: return
            if (next.time <= time) {
                scheduled = null
                next.callback.run()
            }
        }
    }
}
