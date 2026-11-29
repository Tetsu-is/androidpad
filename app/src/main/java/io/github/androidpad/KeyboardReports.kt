package io.github.androidpad

internal class KeyboardReports {
    fun encode(chord: KeyChord): ByteArray = byteArrayOf(
        chord.modifierMask.toByte(),
        0,
        chord.key.usage.toByte(),
        0,
        0,
        0,
        0,
        0,
    )

    fun neutral(): ByteArray = ByteArray(REPORT_SIZE)

    companion object {
        const val REPORT_ID = 3
        private const val REPORT_SIZE = 8

        val descriptor = byteArrayOf(
            0x05, 0x01, 0x09, 0x06, 0xA1.toByte(), 0x01,
            0x85.toByte(), REPORT_ID.toByte(),
            0x05, 0x07, 0x19, 0xE0.toByte(), 0x29, 0xE7.toByte(),
            0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95.toByte(), 0x08,
            0x81.toByte(), 0x02,
            0x95.toByte(), 0x01, 0x75, 0x08, 0x81.toByte(), 0x01,
            0x95.toByte(), 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65,
            0x19, 0x00, 0x29, 0x65, 0x81.toByte(), 0x00,
            0xC0.toByte(),
        )
    }
}
