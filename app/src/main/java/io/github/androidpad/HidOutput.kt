package io.github.androidpad

import java.util.ArrayDeque

internal class HidOutput(
    private val uptimeMillis: () -> Long,
    private val postAtTime: (Runnable, Long) -> Unit,
    private val removeCallback: (Runnable) -> Unit,
    private val send: (MouseInput) -> Unit,
) {
    private data class QueuedInput(val input: MouseInput, val queuedAt: Long)
    private data class Wake(val time: Long, val callback: Runnable)
    private data class Send(val input: MouseInput, val startedAt: Long, val generation: Long)

    private val lock = Any()
    private val queue = ArrayDeque<QueuedInput>()

    private var active = false
    private var generation = 0L
    private var dispatching = false
    private var scheduled: Wake? = null
    private var lastSendStart: Long? = null
    private var lastSlowFinish: Long? = null
    private var severeBackoffUntil: Long? = null
    private var pacingLevel = 0

    fun submit(input: MouseInput) {
        synchronized(lock) {
            if (!active) return
            val now = uptimeMillis()
            expireMotionLocked(now)
            enqueueLocked(input, now)
            scheduleNextLocked(now)
        }
    }

    fun reset(active: Boolean) {
        synchronized(lock) {
            generation++
            this.active = active
            queue.clear()
            lastSendStart = null
            lastSlowFinish = null
            severeBackoffUntil = null
            pacingLevel = 0
            cancelScheduledLocked()
        }
    }

    fun discardMotion() {
        synchronized(lock) {
            val iterator = queue.iterator()
            while (iterator.hasNext()) {
                if (iterator.next().input.isMotion()) iterator.remove()
            }
            scheduleNextLocked(uptimeMillis())
        }
    }

    private fun enqueueLocked(input: MouseInput, now: Long) {
        val previous = queue.peekLast()
        if (previous != null && now - previous.queuedAt < BASE_INTERVAL_MS) {
            val combined = previous.input.mergeWith(input)
            if (combined != null) {
                queue.removeLast()
                queue.addLast(QueuedInput(combined, previous.queuedAt))
                return
            }
        }
        queue.addLast(QueuedInput(input, now))
    }

    private fun dispatch(callback: Runnable) {
        val next = synchronized(lock) {
            if (scheduled?.callback !== callback) return
            scheduled = null
            if (!active || dispatching) return

            val now = uptimeMillis()
            expireMotionLocked(now)
            refreshPacingLocked(now)
            val head = queue.peekFirst() ?: return

            val dueAt = nextWakeAtLocked(head, now)
            if (dueAt > now) {
                scheduleAtLocked(dueAt)
                return
            }

            dispatching = true
            lastSendStart = now
            Send(pollInputLocked(), now, generation)
        }

        try {
            send(next.input)
        } finally {
            synchronized(lock) {
                if (active && generation == next.generation) {
                    val finishedAt = uptimeMillis()
                    updatePacingLocked(finishedAt - next.startedAt, finishedAt)
                }
                dispatching = false
                if (active) scheduleNextLocked(uptimeMillis())
            }
        }
    }

    private fun pollInputLocked(): MouseInput {
        var input = queue.removeFirst().input
        while (true) {
            val following = queue.peekFirst() ?: return input
            input = input.mergeWith(following.input) ?: return input
            queue.removeFirst()
        }
    }

    private fun expireMotionLocked(now: Long) {
        val iterator = queue.iterator()
        while (iterator.hasNext()) {
            val queued = iterator.next()
            if (queued.input.isMotion() && now - queued.queuedAt >= MOTION_MAX_AGE_MS) {
                iterator.remove()
            }
        }
    }

    private fun scheduleNextLocked(now: Long) {
        if (!active || dispatching) {
            cancelScheduledLocked()
            return
        }
        expireMotionLocked(now)
        refreshPacingLocked(now)
        val head = queue.peekFirst()
        if (head == null) {
            cancelScheduledLocked()
            return
        }

        scheduleAtLocked(nextWakeAtLocked(head, now))
    }

    private fun nextWakeAtLocked(head: QueuedInput, now: Long): Long {
        if (queue.any { !it.input.isMotion() }) return now
        val previousStart = lastSendStart
        val startDue = if (previousStart == null) now else previousStart + pacingIntervalLocked()
        val dueAt = maxOf(now, startDue, severeBackoffUntil ?: now)
        val expiryAt = head.queuedAt + MOTION_MAX_AGE_MS
        return minOf(dueAt, expiryAt)
    }

    private fun scheduleAtLocked(time: Long) {
        val current = scheduled
        if (current != null && current.time <= time) return
        current?.let { removeCallback(it.callback) }
        val callback = object : Runnable {
            override fun run() = dispatch(this)
        }
        scheduled = Wake(time, callback)
        postAtTime(callback, time)
    }

    private fun cancelScheduledLocked() {
        val wake = scheduled ?: return
        scheduled = null
        removeCallback(wake.callback)
    }

    private fun pacingIntervalLocked(): Long = when (pacingLevel) {
        2 -> SEVERE_INTERVAL_MS
        1 -> MODERATE_INTERVAL_MS
        else -> BASE_INTERVAL_MS
    }

    private fun refreshPacingLocked(now: Long) {
        val lastSlow = lastSlowFinish ?: return
        if (pacingLevel > 0 && now - lastSlow >= PACING_RECOVERY_MS) {
            pacingLevel = 0
            lastSlowFinish = null
        }
    }

    private fun updatePacingLocked(duration: Long, finishedAt: Long) {
        when {
            duration >= SEVERE_SEND_MS -> {
                pacingLevel = 2
                lastSlowFinish = finishedAt
                severeBackoffUntil = finishedAt + SEVERE_INTERVAL_MS
            }
            duration >= MODERATE_SEND_MS -> {
                pacingLevel = maxOf(pacingLevel, 1)
                lastSlowFinish = finishedAt
            }
            pacingLevel > 0 -> pacingLevel--
        }
    }

    private fun MouseInput.isMotion(): Boolean = this is MouseInput.Move || this is MouseInput.Scroll

    private fun MouseInput.mergeWith(following: MouseInput): MouseInput? = when {
        this is MouseInput.Move && following is MouseInput.Move ->
            MouseInput.Move(dx + following.dx, dy + following.dy)
        this is MouseInput.Scroll && following is MouseInput.Scroll ->
            MouseInput.Scroll(delta + following.delta)
        else -> null
    }

    private companion object {
        const val BASE_INTERVAL_MS = 8L
        const val MODERATE_INTERVAL_MS = 12L
        const val SEVERE_INTERVAL_MS = 16L
        const val MODERATE_SEND_MS = 8L
        const val SEVERE_SEND_MS = 16L
        const val MOTION_MAX_AGE_MS = 80L
        const val PACING_RECOVERY_MS = 250L
    }
}
