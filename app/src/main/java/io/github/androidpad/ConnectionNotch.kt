package io.github.androidpad

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val notchHeight = 32.dp

@Composable
internal fun ConnectionNotch(
    host: String,
    width: Dp,
    toggleWidth: Dp,
    expanded: Boolean,
    onToggle: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Row(
        modifier = Modifier.width(width).height(notchHeight).clipToBounds()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent()
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(toggleWidth).fillMaxHeight()
                .semantics {
                    contentDescription = if (expanded) "Hide connection controls" else "Show connection controls"
                }
                .clickable(role = Role.Button, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(12.dp)) {
                val spacing = 4.dp.toPx()
                for (line in -1..1) {
                    val y = center.y + line * spacing
                    drawLine(
                        AndroidPadPalette.Muted,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        if (width >= toggleWidth + 70.dp) {
            Label(
                host,
                color = AndroidPadPalette.Muted,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                maxLines = 1,
            )
            Box(
                Modifier.widthIn(max = 86.dp).fillMaxHeight()
                    .clickable(enabled = expanded, role = Role.Button, onClick = onDisconnect)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Label("Disconnect", size = 13, color = AndroidPadPalette.Accent, bold = true, maxLines = 1)
            }
        }
    }
}

internal data class TouchPadShape(private val notchWidth: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        with(density) {
            val right = size.width
            val bottom = size.height
            val corner = minOf(20.dp.toPx(), right / 4, bottom / 4)
            val notchRight = notchWidth.toPx().coerceIn(0f, right - corner)
            val notchBottom = notchHeight.toPx().coerceAtMost(bottom / 2)
            val join = minOf(8.dp.toPx(), notchRight / 2, notchBottom / 2, right - corner - notchRight)
            Outline.Generic(Path().apply {
                moveTo(0f, notchBottom + join)
                quadraticTo(0f, notchBottom, join, notchBottom)
                lineTo(notchRight - join, notchBottom)
                quadraticTo(notchRight, notchBottom, notchRight, notchBottom - join)
                lineTo(notchRight, join)
                quadraticTo(notchRight, 0f, notchRight + join, 0f)
                lineTo(right - corner, 0f)
                quadraticTo(right, 0f, right, corner)
                lineTo(right, bottom - corner)
                quadraticTo(right, bottom, right - corner, bottom)
                lineTo(corner, bottom)
                quadraticTo(0f, bottom, 0f, bottom - corner)
                close()
            })
        }
}
