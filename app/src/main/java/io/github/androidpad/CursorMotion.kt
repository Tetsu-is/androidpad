package io.github.androidpad

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

internal class CursorMotion(
    density: Float,
    private val uptimeMillis: () -> Long,
    private val postAtTime: (Runnable, Long) -> Unit,
    private val removeCallback: (Runnable) -> Unit,
    private val emit: (MouseInput) -> Unit,
) {
    private val countsPerPixel = 2.5f / density
    private val heldButtons = mutableSetOf<MouseButton>()

    private var lastSampleTime: Long? = null
    private var lastXDirection = 0
    private var lastYDirection = 0
    private var velocityX = 0f
    private var velocityY = 0f
    private var predictionDebtX = 0f
    private var predictionDebtY = 0f
    private var scheduledPrediction: Runnable? = null
    private var lastScrollTime: Long? = null
    private var scrollVelocity = 0f
    private var inertiaTick: Runnable? = null
    private var inertiaRunning = false
    private var inertiaLastTime = 0L

    fun submit(input: MouseInput) {
        when (input) {
            is MouseInput.Move -> submitMove(input)
            is MouseInput.Button -> {
                resetPrediction()
                stopInertia()
                if (input.pressed) heldButtons.add(input.button) else heldButtons.remove(input.button)
                emit(input)
            }
            is MouseInput.Scroll -> {
                resetPrediction()
                stopInertia()
                trackScroll(input.delta)
                emit(input)
            }
            is MouseInput.Shortcut -> {
                resetPrediction()
                stopInertia()
                emit(input)
            }
        }
    }

    fun cancel() {
        resetPrediction()
        stopInertia()
        lastScrollTime = null
        scrollVelocity = 0f
        heldButtons.clear()
    }

    fun stopInertia() {
        inertiaTick?.let(removeCallback)
        inertiaTick = null
        if (inertiaRunning) {
            inertiaRunning = false
            scrollVelocity = 0f
            lastScrollTime = null
        }
    }

    fun releaseScroll() {
        val sampleTime = lastScrollTime
        val now = uptimeMillis()
        val velocity = scrollVelocity
        lastScrollTime = null
        scrollVelocity = 0f
        if (sampleTime == null || now - sampleTime > MAX_RELEASE_GAP_MILLIS ||
            abs(velocity) < INERTIA_START_VELOCITY
        ) {
            return
        }

        scrollVelocity = velocity
        inertiaRunning = true
        inertiaLastTime = now
        scheduleInertia(now + INERTIA_INTERVAL_MILLIS)
    }

    private fun trackScroll(delta: Float) {
        val now = uptimeMillis()
        val previous = lastScrollTime
        val elapsed = previous?.let { now - it }
        scrollVelocity = if (elapsed == null || elapsed <= 0L || elapsed > MAX_SAMPLE_GAP_MILLIS * 2) {
            0f
        } else {
            val measured = delta / elapsed
            if (scrollVelocity == 0f || measured.sign() != scrollVelocity.sign()) {
                measured
            } else {
                scrollVelocity * 0.4f + measured * 0.6f
            }
        }
        lastScrollTime = now
    }

    private fun scheduleInertia(at: Long) {
        val callback = object : Runnable {
            override fun run() {
                if (inertiaTick !== this) return
                inertiaTick = null
                stepInertia()
            }
        }
        inertiaTick = callback
        postAtTime(callback, at)
    }

    private fun stepInertia() {
        val now = uptimeMillis()
        val elapsed = (now - inertiaLastTime).coerceAtLeast(1L)
        inertiaLastTime = now
        val delta = scrollVelocity * elapsed
        scrollVelocity *= exp(-elapsed / INERTIA_DECAY_MILLIS)
        emit(MouseInput.Scroll(delta))
        if (abs(scrollVelocity) < INERTIA_STOP_VELOCITY) {
            scrollVelocity = 0f
            inertiaRunning = false
        } else {
            scheduleInertia(now + INERTIA_INTERVAL_MILLIS)
        }
    }

    fun endMotion() {
        resetPrediction()
    }

    private fun submitMove(input: MouseInput.Move) {
        val now = uptimeMillis()
        val rawX = input.dx * countsPerPixel
        val rawY = input.dy * countsPerPixel

        if (heldButtons.isNotEmpty()) {
            resetPrediction()
            emitMove(rawX, rawY)
            return
        }

        cancelScheduledPrediction()
        val (moveX, remainingDebtX) = reconcileAxis(rawX, predictionDebtX)
        val (moveY, remainingDebtY) = reconcileAxis(rawY, predictionDebtY)
        predictionDebtX = remainingDebtX
        predictionDebtY = remainingDebtY
        emitMove(moveX, moveY)
        updateVelocity(rawX, rawY, now)
        schedulePrediction()
    }

    private fun reconcileAxis(delta: Float, debt: Float): Pair<Float, Float> {
        if (debt == 0f) return delta to 0f
        if (delta == 0f) return 0f to debt
        if (delta.sign() != debt.sign()) return delta to 0f

        val paid = minOf(abs(delta), abs(debt))
        val remainingDebt = debt - paid * debt.sign()
        return (delta - paid * delta.sign()) to remainingDebt
    }

    private fun updateVelocity(dx: Float, dy: Float, now: Long) {
        val previousTime = lastSampleTime
        val elapsed = previousTime?.let { now - it }
        if (elapsed == null || elapsed <= 0L || elapsed > MAX_SAMPLE_GAP_MILLIS) {
            velocityX = 0f
            velocityY = 0f
            lastXDirection = 0
            lastYDirection = 0
        } else {
            velocityX = smoothVelocity(dx, elapsed, lastXDirection, velocityX)
            velocityY = smoothVelocity(dy, elapsed, lastYDirection, velocityY)
        }

        lastXDirection = dx.sign()
        lastYDirection = dy.sign()
        lastSampleTime = now
    }

    private fun smoothVelocity(delta: Float, elapsed: Long, previousDirection: Int, previousVelocity: Float): Float {
        val direction = delta.sign()
        if (direction == 0 || direction != previousDirection) return 0f

        val measured = abs(delta) / elapsed
        return if (previousVelocity == 0f) measured else (previousVelocity + measured) / 2f
    }

    private fun schedulePrediction() {
        val sampleTime = lastSampleTime ?: return
        if (heldButtons.isNotEmpty() || (velocityX == 0f && velocityY == 0f)) return

        val callback = object : Runnable {
            override fun run() {
                if (scheduledPrediction !== this) return
                scheduledPrediction = null
                predict(sampleTime)
            }
        }
        scheduledPrediction = callback
        postAtTime(callback, sampleTime + PREDICTION_DELAY_MILLIS)
    }

    private fun predict(sampleTime: Long) {
        if (heldButtons.isNotEmpty() || lastSampleTime != sampleTime) return

        val elapsed = uptimeMillis() - sampleTime
        if (elapsed < PREDICTION_DELAY_MILLIS || elapsed > MAX_PREDICTION_AGE_MILLIS) return

        val dx = velocityX * lastXDirection * elapsed
        val dy = velocityY * lastYDirection * elapsed
        val magnitude = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (magnitude == 0f) return
        val alreadyPredicted = hypot(
            predictionDebtX.toDouble(),
            predictionDebtY.toDouble(),
        ).toFloat()
        val scale = ((MAX_PREDICTION_COUNTS - alreadyPredicted) / magnitude).coerceIn(0f, 1f)
        if (scale == 0f) return

        val predictedX = dx * scale
        val predictedY = dy * scale
        predictionDebtX += predictedX
        predictionDebtY += predictedY
        emit(MouseInput.Move(predictedX, predictedY))
    }

    private fun emitMove(dx: Float, dy: Float) {
        if (dx != 0f || dy != 0f) emit(MouseInput.Move(dx, dy))
    }

    private fun resetPrediction() {
        cancelScheduledPrediction()
        lastSampleTime = null
        lastXDirection = 0
        lastYDirection = 0
        velocityX = 0f
        velocityY = 0f
        predictionDebtX = 0f
        predictionDebtY = 0f
    }

    private fun cancelScheduledPrediction() {
        scheduledPrediction?.let(removeCallback)
        scheduledPrediction = null
    }

    private fun Float.sign(): Int = when {
        this > 0f -> 1
        this < 0f -> -1
        else -> 0
    }

    private companion object {
        const val PREDICTION_DELAY_MILLIS = 12L
        const val MAX_PREDICTION_AGE_MILLIS = 18L
        const val MAX_SAMPLE_GAP_MILLIS = 40L
        const val MAX_PREDICTION_COUNTS = 2f
        const val MAX_RELEASE_GAP_MILLIS = 50L
        const val INERTIA_INTERVAL_MILLIS = 16L
        const val INERTIA_DECAY_MILLIS = 325f
        const val INERTIA_START_VELOCITY = 0.3f
        const val INERTIA_STOP_VELOCITY = 0.05f
    }
}
