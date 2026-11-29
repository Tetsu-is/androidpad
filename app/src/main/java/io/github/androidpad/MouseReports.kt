package io.github.androidpad

import kotlin.math.round

internal class MouseReports {
    private var buttons = 0
    private var pendingX = 0f
    private var pendingY = 0f
    private var pendingWheel = 0f

    fun encode(input: MouseInput, bootMode: Boolean = false): List<ByteArray> = when (input) {
        is MouseInput.Button -> {
            val mask = when (input.button) {
                MouseButton.Left -> 1
                MouseButton.Right -> 2
            }
            buttons = if (input.pressed) buttons or mask else buttons and mask.inv()
            listOf(current(bootMode))
        }
        is MouseInput.Move -> {
            pendingX += input.dx
            pendingY += input.dy
            val x = pendingX.toInt()
            val y = pendingY.toInt()
            pendingX -= x
            pendingY -= y
            pack(x, y, 0, bootMode)
        }
        is MouseInput.Scroll -> if (bootMode) {
            emptyList()
        } else {
            pendingWheel -= input.delta / PIXELS_PER_WHEEL_TICK
            val wheel = round(pendingWheel).toInt()
            pendingWheel -= wheel
            pack(0, 0, wheel, bootMode)
        }
        is MouseInput.Shortcut -> emptyList()
    }

    fun current(bootMode: Boolean = false): ByteArray =
        neutral(bootMode).also { it[0] = buttons.toByte() }

    fun neutral(bootMode: Boolean = false): ByteArray =
        ByteArray(if (bootMode) 3 else 6)

    fun reset(bootMode: Boolean = false): ByteArray {
        buttons = 0
        pendingX = 0f
        pendingY = 0f
        pendingWheel = 0f
        return neutral(bootMode)
    }

    private fun pack(dx: Int, dy: Int, wheel: Int, bootMode: Boolean): List<ByteArray> = buildList {
        val limit = if (bootMode) BOOT_MOTION_LIMIT else REPORT_MOTION_LIMIT
        var remainingX = dx
        var remainingY = dy
        var remainingWheel = wheel
        while (remainingX != 0 || remainingY != 0 || remainingWheel != 0) {
            val x = remainingX.coerceIn(-limit, limit)
            val y = remainingY.coerceIn(-limit, limit)
            val scroll = remainingWheel.coerceIn(-127, 127)
            add(if (bootMode) {
                byteArrayOf(buttons.toByte(), x.toByte(), y.toByte())
            } else {
                byteArrayOf(
                    buttons.toByte(),
                    x.toByte(), (x shr 8).toByte(),
                    y.toByte(), (y shr 8).toByte(),
                    scroll.toByte(),
                )
            })
            remainingX -= x
            remainingY -= y
            remainingWheel -= scroll
        }
    }

    companion object {
        const val REPORT_ID = 1
        const val BOOT_REPORT_ID = 2
        private const val BOOT_MOTION_LIMIT = 127
        private const val REPORT_MOTION_LIMIT = 32767
        private const val PIXELS_PER_WHEEL_TICK = 24f

        val descriptor = byteArrayOf(
            0x05, 0x01, 0x09, 0x02, 0xA1.toByte(), 0x01, 0x85.toByte(), REPORT_ID.toByte(),
            0x09, 0x01, 0xA1.toByte(), 0x00,
            0x05, 0x09, 0x19, 0x01, 0x29, 0x02, 0x15, 0x00, 0x25, 0x01,
            0x75, 0x01, 0x95.toByte(), 0x02, 0x81.toByte(), 0x02,
            0x75, 0x06, 0x95.toByte(), 0x01, 0x81.toByte(), 0x03,
            0x05, 0x01, 0x09, 0x30, 0x09, 0x31,
            0x16, 0x01, 0x80.toByte(), 0x26, 0xFF.toByte(), 0x7F,
            0x75, 0x10, 0x95.toByte(), 0x02, 0x81.toByte(), 0x06,
            0x09, 0x38, 0x15, 0x81.toByte(), 0x25, 0x7F,
            0x75, 0x08, 0x95.toByte(), 0x01, 0x81.toByte(), 0x06,
            0xC0.toByte(), 0xC0.toByte(),
        )
    }
}
