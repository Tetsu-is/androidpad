package io.github.androidpad

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class KeyboardReportsTest {
    private val reports = KeyboardReports()

    @Test
    fun encodesModifierAndKeyUsageIntoEightByteReport() {
        assertArrayEquals(
            byteArrayOf(0x09, 0x00, 0x04, 0x00, 0x00, 0x00, 0x00, 0x00),
            reports.encode(KeyChord(GestureKey.A, modifierMask = 0x09)),
        )
    }

    @Test
    fun neutralReportReleasesAllKeysAndModifiers() {
        assertArrayEquals(ByteArray(8), reports.neutral())
    }
}
