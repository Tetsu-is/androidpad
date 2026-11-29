package io.github.androidpad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal class HidOutputTest {
    @Test
    fun coalescesOnlyAdjacentMotionOfTheSameTypeAndKeepsFractions() {
        val scheduler = TestScheduler()
        val sent = mutableListOf<MouseInput>()
        val output = scheduler.output { sent.add(it) }
        output.reset(active = true)

        output.submit(MouseInput.Move(1.25f, -2.5f))
        output.submit(MouseInput.Move(0.5f, 0.25f))
        output.submit(MouseInput.Scroll(3.5f))
        output.submit(MouseInput.Move(0.75f, 1.5f))
        output.submit(MouseInput.Move(0.25f, -0.5f))

        scheduler.runDue()
        scheduler.advanceTo(8)
        scheduler.advanceTo(16)

        assertEquals(
            listOf(
                MouseInput.Move(1.75f, -2.25f),
                MouseInput.Scroll(3.5f),
                MouseInput.Move(1.0f, 1.0f),
            ),
            sent,
        )
    }

    @Test
    fun preservesClickEdgesBehindTheirEarlierMotionAndDoesNotPaceTheEdges() {
        val scheduler = TestScheduler()
        val sent = mutableListOf<MouseInput>()
        val output = scheduler.output { sent.add(it) }
        output.reset(active = true)

        output.submit(MouseInput.Move(1f, 0f))
        scheduler.runDue()
        output.submit(MouseInput.Move(2f, 0f))
        output.submit(MouseInput.Button(MouseButton.Left, pressed = true))
        output.submit(MouseInput.Button(MouseButton.Left, pressed = false))

        scheduler.runDue()

        assertEquals(
            listOf(
                MouseInput.Move(1f, 0f),
                MouseInput.Move(2f, 0f),
                MouseInput.Button(MouseButton.Left, pressed = true),
                MouseInput.Button(MouseButton.Left, pressed = false),
            ),
            sent,
        )

        val clickScheduler = TestScheduler()
        val clickSent = mutableListOf<MouseInput>()
        val clickOutput = clickScheduler.output { clickSent.add(it) }
        clickOutput.reset(active = true)
        clickOutput.submit(MouseInput.Button(MouseButton.Right, pressed = true))
        clickOutput.submit(MouseInput.Button(MouseButton.Right, pressed = false))
        clickScheduler.runDue()
        assertEquals(2, clickSent.size)
    }

    @Test
    fun removesStaleQueuedMotionBeforeMergingFreshInput() {
        val scheduler = TestScheduler()
        val sent = mutableListOf<MouseInput>()
        val output = scheduler.output { sent.add(it) }
        output.reset(active = true)

        output.submit(MouseInput.Move(1f, 0f))
        scheduler.runDue()
        output.submit(MouseInput.Move(10f, 0f))
        scheduler.now = 70
        output.submit(MouseInput.Move(2f, 0f))
        scheduler.now = 81
        output.submit(MouseInput.Move(3f, 0f))
        scheduler.runDue()

        assertEquals(listOf(MouseInput.Move(1f, 0f), MouseInput.Move(5f, 0f)), sent)
    }

    @Test
    fun usesModeratePacingAfterSlowSendAndRecoversAfterHealthySend() {
        val scheduler = TestScheduler()
        val sentAt = mutableListOf<Long>()
        var nextDuration = 0L
        val output = scheduler.output {
            sentAt.add(scheduler.now)
            scheduler.now += nextDuration
            nextDuration = 0L
        }
        output.reset(active = true)

        output.submit(MouseInput.Move(1f, 0f))
        scheduler.runDue()
        output.submit(MouseInput.Scroll(1f))
        nextDuration = 9
        scheduler.advanceTo(8)
        assertEquals(listOf(0L, 8L), sentAt)

        output.submit(MouseInput.Move(2f, 0f))
        scheduler.runDue()
        assertEquals(listOf(0L, 8L), sentAt)
        scheduler.advanceTo(20)
        assertEquals(listOf(0L, 8L, 20L), sentAt)

        output.submit(MouseInput.Scroll(2f))
        scheduler.runDue()
        assertEquals(3, sentAt.size)
        scheduler.advanceTo(28)
        assertEquals(listOf(0L, 8L, 20L, 28L), sentAt)
    }

    @Test
    fun slowSendUsesSevereIntervalAndDiscardsMotionAndResetClearPendingWork() {
        val scheduler = TestScheduler()
        val sentAt = mutableListOf<Long>()
        val sent = mutableListOf<MouseInput>()
        var firstDuration = 20L
        val output = scheduler.output { input ->
            sentAt.add(scheduler.now)
            sent.add(input)
            scheduler.now += firstDuration
            firstDuration = 0
        }
        output.reset(active = true)

        output.submit(MouseInput.Move(1f, 0f))
        output.submit(MouseInput.Scroll(1f))
        scheduler.runDue()
        assertEquals(listOf(0L), sentAt)
        scheduler.advanceTo(36)
        assertEquals(listOf(0L, 36L), sentAt)

        output.submit(MouseInput.Move(3f, 0f))
        output.submit(MouseInput.Button(MouseButton.Left, pressed = true))
        output.discardMotion()
        scheduler.runDue()
        assertEquals(MouseInput.Button(MouseButton.Left, pressed = true), sent.last())

        output.submit(MouseInput.Button(MouseButton.Left, pressed = false))
        output.reset(active = false)
        scheduler.advanceTo(500)
        assertEquals(3, sent.size)
        assertFalse(scheduler.hasCallbacks())
    }

    @Test
    fun resetFromSendFailureDeactivatesOutputAndSendRunsOutsideBufferLock() {
        val scheduler = TestScheduler()
        lateinit var output: HidOutput
        val submitted = CountDownLatch(1)
        output = scheduler.output {
            val producer = Thread {
                output.submit(MouseInput.Button(MouseButton.Left, pressed = true))
                submitted.countDown()
            }
            producer.start()
            assertTrue(submitted.await(1, TimeUnit.SECONDS))
            producer.join()
            output.reset(active = false)
        }
        output.reset(active = true)
        output.submit(MouseInput.Move(1f, 0f))

        scheduler.runDue()
        output.submit(MouseInput.Move(2f, 0f))
        scheduler.runDue()

        assertFalse(scheduler.hasCallbacks())
    }

    @Test
    fun canceledWakeCannotConsumeWorkFromAReconnectedSession() {
        val scheduler = TestScheduler()
        val sent = mutableListOf<MouseInput>()
        val output = scheduler.output { sent.add(it) }
        output.reset(active = true)
        output.submit(MouseInput.Move(1f, 0f))
        val canceledWake = scheduler.singleCallback()

        output.reset(active = false)
        output.reset(active = true)
        val currentMove = MouseInput.Move(2f, 0f)
        output.submit(currentMove)
        canceledWake.run()

        assertTrue(sent.isEmpty())
        scheduler.runDue()
        assertEquals(listOf(currentMove), sent)
    }

    private class TestScheduler {
        var now = 0L
        private val callbacks = mutableMapOf<Runnable, Long>()

        fun output(send: (MouseInput) -> Unit): HidOutput = HidOutput(
            uptimeMillis = { now },
            postAtTime = { callback, at -> callbacks[callback] = at },
            removeCallback = { callback -> callbacks.remove(callback) },
            send = send,
        )

        fun runDue() {
            while (true) {
                val next = callbacks.entries
                    .filter { it.value <= now }
                    .minByOrNull { it.value }
                    ?: return
                callbacks.remove(next.key)
                next.key.run()
            }
        }

        fun advanceTo(time: Long) {
            while (true) {
                val next = callbacks.entries
                    .filter { it.value <= time }
                    .minByOrNull { it.value }
                    ?: break
                callbacks.remove(next.key)
                now = maxOf(now, next.value)
                next.key.run()
            }
            now = maxOf(now, time)
        }

        fun hasCallbacks(): Boolean = callbacks.isNotEmpty()

        fun singleCallback(): Runnable = callbacks.keys.single()
    }
}
