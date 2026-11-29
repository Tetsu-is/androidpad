package io.github.androidpad

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MouseReportsTest {
    private val reports = MouseReports()

    @Test
    fun largeMotionFitsInOneReportWithoutLosingDistanceOrButtonState() {
        reports.encode(MouseInput.Button(MouseButton.Left, true))

        val packets = reports.encode(MouseInput.Move(330f, -250f))

        assertEquals(1, packets.size)
        assertArrayEquals(byteArrayOf(1, 74, 1, 6, -1, 0), packets.single())
    }

    @Test
    fun fractionsCarryOverToTheNextReport() {
        assertTrue(reports.encode(MouseInput.Move(0.75f, -0.75f)).isEmpty())
        assertArrayEquals(
            byteArrayOf(0, 1, 0, -1, -1, 0),
            reports.encode(MouseInput.Move(0.5f, -0.5f)).single(),
        )
    }

    @Test
    fun downwardFingerMotionProducesNegativeWheelTicks() {
        assertTrue(reports.encode(MouseInput.Scroll(12f)).isEmpty())
        assertArrayEquals(
            byteArrayOf(0, 0, 0, 0, 0, -2),
            reports.encode(MouseInput.Scroll(36f)).single(),
        )
        assertArrayEquals(
            byteArrayOf(0, 0, 0, 0, 0, 1),
            reports.encode(MouseInput.Scroll(-24f)).single(),
        )
    }

    @Test
    fun scrollSendsTheFirstTickAfterHalfAQuantumInEitherDirection() {
        for (sign in listOf(-1, 1)) {
            reports.reset()

            val first = reports.encode(MouseInput.Scroll(13f * sign)).single()
            assertEquals(-sign, first.last().toInt())
            assertTrue(reports.encode(MouseInput.Scroll(11f * sign)).isEmpty())
            val next = reports.encode(MouseInput.Scroll(24f * sign)).single()
            assertEquals(-sign, next.last().toInt())
        }
    }

    @Test
    fun releasingOneButtonPreservesTheOtherAndResetClearsEverything() {
        reports.encode(MouseInput.Button(MouseButton.Left, true))
        assertArrayEquals(
            byteArrayOf(3, 0, 0, 0, 0, 0),
            reports.encode(MouseInput.Button(MouseButton.Right, true)).single(),
        )
        assertArrayEquals(
            byteArrayOf(2, 0, 0, 0, 0, 0),
            reports.encode(MouseInput.Button(MouseButton.Left, false)).single(),
        )
        reports.encode(MouseInput.Move(0.75f, 0.75f))
        reports.encode(MouseInput.Scroll(12f))
        assertArrayEquals(byteArrayOf(0, 0, 0, 0, 0, 0), reports.reset())
        assertTrue(reports.encode(MouseInput.Move(0.5f, 0.5f)).isEmpty())
        assertTrue(reports.encode(MouseInput.Scroll(12f)).isEmpty())
    }

    @Test
    fun bootModeSplitsMotionIntoSignedEightBitReports() {
        val packets = reports.encode(MouseInput.Move(330f, -250f), bootMode = true)

        assertEquals(3, packets.size)
        assertArrayEquals(byteArrayOf(0, 127, -127), packets[0])
        assertArrayEquals(byteArrayOf(0, 127, -123), packets[1])
        assertArrayEquals(byteArrayOf(0, 76, 0), packets[2])
    }

    @Test
    fun bootModeButtonAndNeutralReportsHaveThreeByteLayout() {
        assertArrayEquals(
            byteArrayOf(1, 0, 0),
            reports.encode(MouseInput.Button(MouseButton.Left, true), bootMode = true).single(),
        )
        assertArrayEquals(byteArrayOf(0, 0, 0), reports.reset(bootMode = true))
        assertArrayEquals(byteArrayOf(0, 0, 0, 0, 0, 0), reports.neutral())
    }

    @Test
    fun bootModeScrollDoesNotEmitAnEmptyMotionReport() {
        assertTrue(reports.encode(MouseInput.Scroll(100f), bootMode = true).isEmpty())
    }

    @Test
    fun changingReportModeDoesNotReuseOrTruncateEarlierPackets() {
        val bootPacket = reports.encode(MouseInput.Move(-1f, 1f), bootMode = true).single()
        val standardPacket = reports.encode(MouseInput.Move(1f, -1f)).single()

        assertArrayEquals(byteArrayOf(0, -1, 1), bootPacket)
        assertArrayEquals(byteArrayOf(0, 1, 0, -1, -1, 0), standardPacket)
    }
}
