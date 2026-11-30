package io.github.androidpad

import org.junit.Assert.assertEquals
import org.junit.Test

class GestureInterpreterTest {
    private val point = PadPoint(1L, 0f, 0f)

    @Test
    fun shortSingleFingerContactEmitsLeftClick() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(touchSlop = 8f, tapTimeoutMillis = 250, emit = inputs::add)

        interpreter.update(listOf(point), 100)
        interpreter.update(listOf(point.copy(x = 2f, y = 1f)), 160)
        interpreter.update(emptyList(), 220)

        assertEquals(
            listOf(
                MouseInput.Button(MouseButton.Left, pressed = true),
                MouseInput.Button(MouseButton.Left, pressed = false),
            ),
            inputs,
        )
    }

    @Test
    fun movementStartsWithoutReplayingTheTapSlop() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(touchSlop = 5f, tapTimeoutMillis = 250, emit = inputs::add)

        interpreter.update(listOf(point), 0)
        interpreter.update(listOf(point.copy(y = 2f)), 20)
        interpreter.update(listOf(point.copy(y = 10f)), 40)
        interpreter.update(listOf(point.copy(x = 1f, y = 12f)), 50)
        interpreter.update(emptyList(), 60)

        assertEquals(
            listOf(MouseInput.Move(0f, 8f), MouseInput.Move(1f, 2f)),
            inputs,
        )
    }

    @Test
    fun movingAnotherFingerWhileLeftButtonIsHeldDragsUntilRelease() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(touchSlop = 5f, tapTimeoutMillis = 250, emit = inputs::add)

        interpreter.button(MouseButton.Left, pressed = true)
        interpreter.update(listOf(point), 100)
        interpreter.update(listOf(point.copy(x = 2f)), 120)
        interpreter.update(emptyList(), 140)
        interpreter.button(MouseButton.Left, pressed = false)

        assertEquals(
            listOf(
                MouseInput.Button(MouseButton.Left, pressed = true),
                MouseInput.Move(2f, 0f),
                MouseInput.Button(MouseButton.Left, pressed = false),
            ),
            inputs,
        )
    }

    @Test
    fun cancelReleasesTheHeldButtonWithoutClickingTheTouchSurface() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(touchSlop = 5f, tapTimeoutMillis = 250, emit = inputs::add)

        interpreter.button(MouseButton.Right, pressed = true)
        interpreter.update(listOf(point), 100)
        interpreter.cancel()
        interpreter.cancel()
        interpreter.update(emptyList(), 140)

        assertEquals(
            listOf(
                MouseInput.Button(MouseButton.Right, pressed = true),
                MouseInput.Button(MouseButton.Right, pressed = false),
            ),
            inputs,
        )
    }

    @Test
    fun twoFingerTapWithStaggeredContactsClicksRightOnceAfterBothLift() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(touchSlop = 5f, tapTimeoutMillis = 250, emit = inputs::add)
        val second = PadPoint(2L, 30f, 0f)

        interpreter.update(listOf(point), 100)
        interpreter.update(listOf(point.copy(x = 1f), second), 120)
        interpreter.update(listOf(second), 160)
        assertEquals(emptyList<MouseInput>(), inputs)
        interpreter.update(emptyList(), 180)

        assertEquals(
            listOf(
                MouseInput.Button(MouseButton.Right, pressed = true),
                MouseInput.Button(MouseButton.Right, pressed = false),
            ),
            inputs,
        )
    }

    @Test
    fun twoFingerMovementInOppositeDirectionsDoesNotClick() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(touchSlop = 5f, tapTimeoutMillis = 250, emit = inputs::add)
        val second = PadPoint(2L, 30f, 0f)

        interpreter.update(listOf(point, second), 100)
        interpreter.update(listOf(point.copy(x = -10f), second.copy(x = 40f)), 120)
        interpreter.update(emptyList(), 150)

        assertEquals(emptyList<MouseInput>(), inputs)
    }

    @Test
    fun twoFingerTapTimeoutStartsWhenTheFirstFingerTouches() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(touchSlop = 5f, tapTimeoutMillis = 250, emit = inputs::add)
        val second = PadPoint(2L, 30f, 0f)

        interpreter.update(listOf(point), 100)
        interpreter.update(listOf(point, second), 300)
        interpreter.update(emptyList(), 380)

        assertEquals(emptyList<MouseInput>(), inputs)
    }

    @Test
    fun contactLongerThanTapTimeoutDoesNotClick() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(touchSlop = 5f, tapTimeoutMillis = 250, emit = inputs::add)

        interpreter.update(listOf(point), 0)
        interpreter.update(emptyList(), 251)

        assertEquals(emptyList<MouseInput>(), inputs)
    }

    @Test
    fun twoFingerVerticalMotionScrollsCentroidDelta() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(touchSlop = 2f, tapTimeoutMillis = 250, emit = inputs::add)

        interpreter.update(listOf(PadPoint(1, 0f, 0f), PadPoint(2, 20f, 0f)), 0)
        interpreter.update(listOf(PadPoint(2, 20f, 4f), PadPoint(1, 0f, 4f)), 20)
        interpreter.update(listOf(PadPoint(1, 0f, 9f), PadPoint(2, 20f, 9f)), 40)
        interpreter.update(emptyList(), 60)

        assertEquals(listOf(MouseInput.Scroll(4f), MouseInput.Scroll(5f)), inputs)
    }

    @Test
    fun deliberateTwoFingerScrollStartsBeforeTheFullTapSlop() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(touchSlop = 8f, tapTimeoutMillis = 250, emit = inputs::add)
        val fingers = listOf(point, PadPoint(2, 20f, 0f))

        interpreter.update(fingers, 0)
        interpreter.update(fingers.map { it.copy(y = 3f) }, 20)
        assertEquals(emptyList<MouseInput>(), inputs)
        interpreter.update(fingers.map { it.copy(y = 4f) }, 40)
        interpreter.update(emptyList(), 60)

        assertEquals(listOf(MouseInput.Scroll(4f)), inputs)
    }

    @Test
    fun fingerMembershipChangeRebasesTwoFingerScroll() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(touchSlop = 2f, tapTimeoutMillis = 250, emit = inputs::add)

        interpreter.update(listOf(PadPoint(1, 0f, 0f), PadPoint(2, 20f, 0f)), 0)
        interpreter.update(listOf(PadPoint(2, 20f, 100f), PadPoint(3, 0f, 100f)), 10)
        interpreter.update(listOf(PadPoint(3, 0f, 110f), PadPoint(2, 20f, 110f)), 20)

        assertEquals(listOf(MouseInput.Scroll(10f)), inputs)
    }

    @Test
    fun cursorMotionEndsWhenTheFingerLiftsOrTheFingerCountChanges() {
        var ended = 0
        val interpreter = GestureInterpreter(
            touchSlop = 2f,
            tapTimeoutMillis = 250,
            emit = {},
            onMotionEnd = { ended++ },
        )

        interpreter.update(listOf(point), 0)
        interpreter.update(listOf(point.copy(x = 10f)), 8)
        assertEquals(0, ended)
        interpreter.update(listOf(point, PadPoint(2, 20f, 0f)), 16)
        assertEquals(1, ended)
        interpreter.update(emptyList(), 24)
        assertEquals(2, ended)
    }

    @Test
    fun moreThanTwoFingersSuppressesTapAndMotion() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(touchSlop = 2f, tapTimeoutMillis = 250, emit = inputs::add)

        interpreter.update(listOf(point), 0)
        interpreter.update(
            listOf(point, PadPoint(2, 20f, 0f), PadPoint(3, 40f, 0f)),
            10,
        )
        interpreter.update(emptyList(), 20)

        assertEquals(emptyList<MouseInput>(), inputs)
    }

    @Test
    fun threeFingerSwipesInAnyDirectionDoNotSendInput() {
        val cases = listOf(
            0f to -32f,
            0f to 32f,
            -32f to 0f,
            32f to 0f,
        )

        cases.forEach { (deltaX, deltaY) ->
            val inputs = mutableListOf<MouseInput>()
            val interpreter = GestureInterpreter(
                touchSlop = 5f,
                tapTimeoutMillis = 250,
                emit = inputs::add,
            )

            interpreter.update(threeFingerPoints(), 0)
            interpreter.update(threeFingerPoints(deltaX, deltaY), 10)
            interpreter.update(threeFingerPoints(deltaX * 1.5f, deltaY * 1.5f), 20)
            interpreter.update(emptyList(), 30)

            assertEquals(emptyList<MouseInput>(), inputs)
        }
    }

    @Test
    fun configuredThreeFingerSwipesEmitTheMappedChord() {
        val cases = listOf(
            Triple(0f, -40f, SwipeDirection.Up),
            Triple(0f, 40f, SwipeDirection.Down),
            Triple(-40f, 0f, SwipeDirection.Left),
            Triple(40f, 0f, SwipeDirection.Right),
        )

        cases.forEach { (deltaX, deltaY, expectedDirection) ->
            val inputs = mutableListOf<MouseInput>()
            val observedDirections = mutableListOf<SwipeDirection>()
            val chord = KeyChord(GestureKey.A, modifierMask = 0x15)
            val interpreter = GestureInterpreter(
                touchSlop = 5f,
                tapTimeoutMillis = 250,
                emit = inputs::add,
                threeFingerSwipeSlop = 28f,
                shortcutFor = { direction ->
                    observedDirections += direction
                    if (direction == expectedDirection) chord else null
                },
            )

            interpreter.update(threeFingerPoints(), 0)
            interpreter.update(threeFingerPoints(deltaX, deltaY), 10)
            interpreter.update(emptyList(), 20)

            assertEquals(listOf(expectedDirection), observedDirections)
            assertEquals(listOf(MouseInput.Shortcut(chord)), inputs)
        }
    }

    @Test
    fun horizontalSwipeIncludesMotionBeforeTheThirdFingerJoins() {
        for ((sign, expected) in listOf(-1f to SwipeDirection.Left, 1f to SwipeDirection.Right)) {
            val directions = mutableListOf<SwipeDirection>()
            val interpreter = GestureInterpreter(
                touchSlop = 5f,
                tapTimeoutMillis = 250,
                emit = {},
                shortcutFor = {
                    directions += it
                    null
                },
            )

            interpreter.update(threeFingerPoints().take(2), 0)
            interpreter.update(threeFingerPoints(21f * sign).take(2), 30)
            interpreter.update(threeFingerPoints(21f * sign), 40)
            interpreter.update(threeFingerPoints(34f * sign), 60)
            interpreter.update(emptyList(), 70)

            assertEquals(listOf(expected), directions)
        }
    }

    @Test
    fun horizontalSwipeFollowsTwoFingersWhenTheOtherFingerDriftsVertically() {
        val directions = mutableListOf<SwipeDirection>()
        val interpreter = GestureInterpreter(
            touchSlop = 5f,
            tapTimeoutMillis = 250,
            emit = {},
            shortcutFor = {
                directions += it
                null
            },
        )
        val initial = threeFingerPoints()

        interpreter.update(initial, 0)
        interpreter.update(threeFingerPoints(36f).take(2) + initial.last().copy(y = 100f), 40)
        interpreter.update(emptyList(), 70)

        assertEquals(listOf(SwipeDirection.Right), directions)
    }

    @Test
    fun threeFingerShortcutTriggersOnAShortDeliberateSwipe() {
        val chord = KeyChord(GestureKey.A)
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(
            touchSlop = 8f,
            tapTimeoutMillis = 250,
            emit = inputs::add,
            shortcutFor = { if (it == SwipeDirection.Right) chord else null },
        )

        interpreter.update(threeFingerPoints(), 0)
        interpreter.update(threeFingerPoints(15f), 30)
        assertEquals(emptyList<MouseInput>(), inputs)
        interpreter.update(threeFingerPoints(18f), 45)
        interpreter.update(threeFingerPoints(30f), 60)
        interpreter.update(emptyList(), 70)

        assertEquals(listOf(MouseInput.Shortcut(chord)), inputs)
    }

    @Test
    fun unassignedThreeFingerSwipeIsConsideredOnlyOnce() {
        val inputs = mutableListOf<MouseInput>()
        val observedDirections = mutableListOf<SwipeDirection>()
        val interpreter = GestureInterpreter(
            touchSlop = 5f,
            tapTimeoutMillis = 250,
            emit = inputs::add,
            shortcutFor = { direction ->
                observedDirections += direction
                null
            },
        )

        interpreter.update(threeFingerPoints(), 0)
        interpreter.update(threeFingerPoints(40f, 0f), 10)
        interpreter.update(threeFingerPoints(40f, 60f), 20)
        interpreter.update(emptyList(), 30)

        assertEquals(listOf(SwipeDirection.Right), observedDirections)
        assertEquals(emptyList<MouseInput>(), inputs)
    }

    @Test
    fun threeFingerShortcutRequiresUninterruptedContact() {
        val chord = KeyChord(GestureKey.A, modifierMask = 0x03)
        val shortcutFor: (SwipeDirection) -> KeyChord? = { chord }

        val fourthFingerInputs = mutableListOf<MouseInput>()
        val fourthFingerInterpreter = GestureInterpreter(
            touchSlop = 2f,
            tapTimeoutMillis = 250,
            emit = fourthFingerInputs::add,
            shortcutFor = shortcutFor,
        )
        fourthFingerInterpreter.update(threeFingerPoints(), 0)
        fourthFingerInterpreter.update(threeFingerPoints(60f, 0f).plus(PadPoint(4, 60f, 0f)), 10)
        fourthFingerInterpreter.update(threeFingerPoints(120f, 0f), 20)
        fourthFingerInterpreter.update(emptyList(), 30)
        assertEquals(emptyList<MouseInput>(), fourthFingerInputs)

        val replacementInputs = mutableListOf<MouseInput>()
        val replacementInterpreter = GestureInterpreter(
            touchSlop = 2f,
            tapTimeoutMillis = 250,
            emit = replacementInputs::add,
            shortcutFor = shortcutFor,
        )
        replacementInterpreter.update(threeFingerPoints(), 0)
        replacementInterpreter.update(
            listOf(PadPoint(1, 0f, 0f), PadPoint(2, 20f, 0f), PadPoint(4, 40f, 0f)),
            10,
        )
        replacementInterpreter.update(
            listOf(PadPoint(1, 60f, 0f), PadPoint(2, 80f, 0f), PadPoint(4, 100f, 0f)),
            20,
        )
        replacementInterpreter.update(emptyList(), 30)
        assertEquals(emptyList<MouseInput>(), replacementInputs)

        val canceledInputs = mutableListOf<MouseInput>()
        val canceledInterpreter = GestureInterpreter(
            touchSlop = 2f,
            tapTimeoutMillis = 250,
            emit = canceledInputs::add,
            shortcutFor = shortcutFor,
        )
        canceledInterpreter.update(threeFingerPoints(), 0)
        canceledInterpreter.cancel()
        canceledInterpreter.update(threeFingerPoints(60f, 0f), 10)
        canceledInterpreter.update(emptyList(), 20)
        canceledInterpreter.update(threeFingerPoints(), 30)
        canceledInterpreter.update(threeFingerPoints(60f, 0f), 40)
        canceledInterpreter.update(emptyList(), 50)
        assertEquals(listOf(MouseInput.Shortcut(chord)), canceledInputs)
    }

    @Test
    fun threeFingerCaptureSuppressesInputAfterStaggeredLiftOrReplacement() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(
            touchSlop = 2f,
            tapTimeoutMillis = 250,
            emit = inputs::add,
        )

        interpreter.update(threeFingerPoints(), 0)
        interpreter.update(threeFingerPoints(8f, 0f), 10)
        interpreter.update(threeFingerPoints(8f, 0f).dropLast(1), 20)
        interpreter.update(listOf(PadPoint(1, 100f, 100f), PadPoint(2, 120f, 100f)), 30)
        interpreter.update(emptyList(), 40)

        assertEquals(emptyList<MouseInput>(), inputs)

        val replacementInputs = mutableListOf<MouseInput>()
        val replacementInterpreter = GestureInterpreter(
            touchSlop = 2f,
            tapTimeoutMillis = 250,
            emit = replacementInputs::add,
        )
        replacementInterpreter.update(threeFingerPoints(), 0)
        replacementInterpreter.update(threeFingerPoints(8f, 0f), 10)
        replacementInterpreter.update(
            listOf(PadPoint(1, 0f, 0f), PadPoint(2, 20f, 0f), PadPoint(4, 40f, 0f)),
            20,
        )
        replacementInterpreter.update(threeFingerPoints(80f, 0f), 30)
        replacementInterpreter.update(emptyList(), 40)

        assertEquals(emptyList<MouseInput>(), replacementInputs)
    }

    @Test
    fun fourFingerSequenceDoesNotResumeMotionWhenFingerCountDrops() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(
            touchSlop = 2f,
            tapTimeoutMillis = 250,
            emit = inputs::add,
        )

        interpreter.update(threeFingerPoints().plus(PadPoint(4, 60f, 0f)), 0)
        interpreter.update(threeFingerPoints(100f, 100f), 10)
        interpreter.update(listOf(PadPoint(1, 200f, 200f), PadPoint(2, 220f, 200f)), 20)
        interpreter.update(emptyList(), 30)

        assertEquals(emptyList<MouseInput>(), inputs)
    }

    @Test
    fun cancelingThreeFingerContactDoesNotSendInput() {
        val inputs = mutableListOf<MouseInput>()
        val interpreter = GestureInterpreter(
            touchSlop = 2f,
            tapTimeoutMillis = 250,
            emit = inputs::add,
        )

        interpreter.update(threeFingerPoints(), 0)
        interpreter.update(threeFingerPoints(8f, 0f), 10)
        interpreter.cancel()
        interpreter.update(emptyList(), 20)

        assertEquals(emptyList<MouseInput>(), inputs)
    }

    @Test
    fun tapsReportTheRecognizedButton() {
        val taps = mutableListOf<MouseButton>()
        val interpreter = GestureInterpreter(
            touchSlop = 8f,
            tapTimeoutMillis = 250,
            emit = {},
            onTap = taps::add,
        )

        interpreter.update(listOf(point), 0)
        interpreter.update(emptyList(), 50)
        interpreter.update(listOf(point, PadPoint(2L, 40f, 0f)), 100)
        interpreter.update(emptyList(), 150)

        assertEquals(listOf(MouseButton.Left, MouseButton.Right), taps)
    }

    @Test
    fun movementAndOnScreenButtonsDoNotReportTaps() {
        val taps = mutableListOf<MouseButton>()
        val interpreter = GestureInterpreter(
            touchSlop = 5f,
            tapTimeoutMillis = 250,
            emit = {},
            onTap = taps::add,
        )

        interpreter.update(listOf(point), 0)
        interpreter.update(listOf(point.copy(y = 20f)), 20)
        interpreter.update(emptyList(), 40)
        interpreter.update(listOf(point), 100)
        interpreter.update(emptyList(), 500)
        interpreter.button(MouseButton.Left, pressed = true)
        interpreter.button(MouseButton.Left, pressed = false)

        assertEquals(emptyList<MouseButton>(), taps)
    }

    private fun threeFingerPoints(deltaX: Float = 0f, deltaY: Float = 0f) = listOf(
        PadPoint(1L, deltaX, deltaY),
        PadPoint(2L, 20f + deltaX, deltaY),
        PadPoint(3L, 40f + deltaX, deltaY),
    )
}
