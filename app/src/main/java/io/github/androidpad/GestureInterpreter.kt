package io.github.androidpad

internal const val THREE_FINGER_SWIPE_DP = 16f

sealed interface MouseInput {
    data class Move(val dx: Float, val dy: Float) : MouseInput
    data class Scroll(val delta: Float) : MouseInput
    data class Button(val button: MouseButton, val pressed: Boolean) : MouseInput
    data class Shortcut(val chord: KeyChord) : MouseInput
}

enum class MouseButton {
    Left,
    Right,
}

data class PadPoint(
    val id: Long,
    val x: Float,
    val y: Float,
)

class GestureInterpreter(
    touchSlop: Float,
    private val tapTimeoutMillis: Long,
    private val emit: (MouseInput) -> Unit,
    private val onMotionEnd: () -> Unit = {},
    private val onTouchStart: () -> Unit = {},
    private val onScrollRelease: () -> Unit = {},
    threeFingerSwipeSlop: Float = THREE_FINGER_SWIPE_DP,
    private val shortcutFor: (SwipeDirection) -> KeyChord? = { null },
) {
    private enum class Mode {
        None,
        Single,
        Two,
        Three,
        Suppressed,
    }

    private val touchSlop = touchSlop.coerceAtLeast(0f)
    private val swipeSlop = this.touchSlop * SWIPE_SLOP_FRACTION
    private val threeFingerSwipeSlop = threeFingerSwipeSlop.coerceAtLeast(0f)
    private val heldButtons = mutableSetOf<MouseButton>()
    private var activeIds = emptySet<Long>()
    private var mode = Mode.None
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var moveStarted = false
    private var scrollStarted = false
    private var canceledTouch = false
    private var contactOrigins = emptyMap<Long, PadPoint>()
    private var contactGroupStartedAt = 0L
    private var tapStartedAt = 0L
    private var tapOrigins: Map<Long, PadPoint>? = null

    fun update(points: List<PadPoint>, timeMillis: Long) {
        if (canceledTouch) {
            if (points.isEmpty()) canceledTouch = false
            return
        }

        val pointsById = points.associateBy(PadPoint::id)
        val ids = pointsById.keys
        if (ids.isEmpty()) {
            if (activeIds.isNotEmpty()) finishContact(timeMillis)
            return
        }
        trackTap(pointsById, timeMillis)

        val centroidX = pointsById.values.sumOf { it.x.toDouble() }.toFloat() / ids.size
        val centroidY = pointsById.values.sumOf { it.y.toDouble() }.toFloat() / ids.size

        if (activeIds.isEmpty()) {
            onTouchStart()
            activeIds = ids
            contactOrigins = pointsById
            contactGroupStartedAt = timeMillis
            rebase(ids.size, centroidX, centroidY)
            return
        }

        if (ids != activeIds) {
            val previousMode = mode
            val keepHorizontalOrigins = previousMode == Mode.Two && ids.size == 3 &&
                ids.containsAll(activeIds) && !scrollStarted &&
                timeMillis - contactGroupStartedAt in 0L..THIRD_FINGER_JOIN_MILLIS
            onMotionEnd()
            activeIds = ids
            if (previousMode == Mode.Suppressed || previousMode == Mode.Three) {
                mode = Mode.Suppressed
                return
            }
            contactOrigins = if (keepHorizontalOrigins) {
                pointsById.mapValues { (id, point) ->
                    point.copy(x = contactOrigins[id]?.x ?: point.x)
                }
            } else {
                pointsById
            }
            contactGroupStartedAt = timeMillis
            rebase(ids.size, centroidX, centroidY)
            return
        }

        when (mode) {
            Mode.Single -> updateSingle(pointsById.values.first())
            Mode.Two -> updateTwo(centroidY)
            Mode.Three -> updateThree(pointsById.values)
            Mode.Suppressed, Mode.None -> Unit
        }
    }

    fun button(button: MouseButton, pressed: Boolean) {
        val changed = if (pressed) heldButtons.add(button) else heldButtons.remove(button)
        if (!changed) return

        tapOrigins = null
        if (mode == Mode.Three) mode = Mode.Suppressed
        emit(MouseInput.Button(button, pressed))
    }

    fun cancel() {
        onMotionEnd()
        canceledTouch = canceledTouch || activeIds.isNotEmpty()
        activeIds = emptySet()
        mode = Mode.None
        contactOrigins = emptyMap()
        tapOrigins = null
        moveStarted = false
        scrollStarted = false
        MouseButton.entries.forEach { button ->
            if (heldButtons.remove(button)) emit(MouseInput.Button(button, pressed = false))
        }
    }

    private fun trackTap(points: Map<Long, PadPoint>, timeMillis: Long) {
        if (activeIds.isEmpty()) {
            tapStartedAt = timeMillis
            tapOrigins = points.takeIf { it.size <= 2 && heldButtons.isEmpty() }
            return
        }

        val origins = tapOrigins ?: return
        if (points.size > 2 || timeMillis - tapStartedAt !in 0L..tapTimeoutMillis ||
            points.values.any { point ->
                val origin = origins[point.id] ?: return@any false
                kotlin.math.hypot((point.x - origin.x).toDouble(), (point.y - origin.y).toDouble()) > touchSlop
            }
        ) {
            tapOrigins = null
            return
        }

        if (!activeIds.containsAll(points.keys)) {
            tapOrigins = if (origins.size == 1 && points.size == 2 && points.keys.containsAll(activeIds)) {
                points + origins
            } else {
                null
            }
        }
    }

    private fun rebase(count: Int, x: Float, y: Float) {
        startX = x
        startY = y
        lastX = x
        lastY = y
        moveStarted = false
        scrollStarted = false
        mode = when (count) {
            1 -> Mode.Single
            2 -> Mode.Two
            3 -> if (heldButtons.isEmpty()) Mode.Three else Mode.Suppressed
            else -> Mode.Suppressed
        }
    }

    private fun updateSingle(point: PadPoint) {
        val dx = point.x - lastX
        val dy = point.y - lastY
        if (!moveStarted) {
            val totalX = point.x - startX
            val totalY = point.y - startY
            val distance = kotlin.math.hypot(totalX.toDouble(), totalY.toDouble())
            val movementSlop = if (MouseButton.Left in heldButtons) 0f else swipeSlop
            if (distance > movementSlop) {
                moveStarted = true
                tapOrigins = null
                val scale = (1 - movementSlop / distance).toFloat()
                emit(MouseInput.Move(totalX * scale, totalY * scale))
            }
        } else if (dx != 0f || dy != 0f) {
            emit(MouseInput.Move(dx, dy))
        }
        lastX = point.x
        lastY = point.y
    }

    private fun updateTwo(centroidY: Float) {
        val delta = centroidY - lastY
        if (!scrollStarted) {
            val total = centroidY - startY
            if (kotlin.math.abs(total) > swipeSlop) {
                scrollStarted = true
                tapOrigins = null
                emit(MouseInput.Scroll(total))
            }
        } else if (delta != 0f) {
            emit(MouseInput.Scroll(delta))
        }
        lastY = centroidY
    }

    private fun updateThree(points: Collection<PadPoint>) {
        val totalX = points.map { it.x - contactOrigins.getValue(it.id).x }.sorted()[1]
        val totalY = points.map { it.y - contactOrigins.getValue(it.id).y }.sorted()[1]
        if (kotlin.math.hypot(totalX.toDouble(), totalY.toDouble()) <= threeFingerSwipeSlop) return
        val absX = kotlin.math.abs(totalX)
        val absY = kotlin.math.abs(totalY)
        val direction = when {
            absX >= absY * 1.25f -> if (totalX < 0f) SwipeDirection.Left else SwipeDirection.Right
            absY >= absX * 1.25f -> if (totalY < 0f) SwipeDirection.Up else SwipeDirection.Down
            else -> return
        }
        mode = Mode.Suppressed
        shortcutFor(direction)?.let { emit(MouseInput.Shortcut(it)) }
    }

    private fun finishContact(timeMillis: Long) {
        onMotionEnd()
        if (mode == Mode.Two && scrollStarted) onScrollRelease()
        val tapButton = if (timeMillis - tapStartedAt in 0L..tapTimeoutMillis) {
            when (tapOrigins?.size) {
                1 -> MouseButton.Left
                2 -> MouseButton.Right
                else -> null
            }
        } else {
            null
        }

        activeIds = emptySet()
        mode = Mode.None
        contactOrigins = emptyMap()
        tapOrigins = null
        moveStarted = false
        scrollStarted = false

        if (tapButton != null) {
            emit(MouseInput.Button(tapButton, pressed = true))
            emit(MouseInput.Button(tapButton, pressed = false))
        }
    }

    private companion object {
        const val SWIPE_SLOP_FRACTION = 0.4f
        const val THIRD_FINGER_JOIN_MILLIS = 120L
    }
}
