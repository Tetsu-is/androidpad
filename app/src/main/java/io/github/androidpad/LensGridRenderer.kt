package io.github.androidpad

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.max

internal data class LensGridSpot(val position: Offset, val strength: Float)

internal fun DrawScope.drawTouchGrid(
    groups: List<List<LensGridSpot>>,
    highlights: List<LensGridSpot>,
    path: Path,
) {
    val spacing = 20.dp.toPx()
    val radius = 84.dp.toPx()
    val radiusSquared = radius * radius
    val step = spacing / 4f

    highlights.forEach { highlight ->
        val center = highlight.position
        val highlightRadius = radius
        val color = AndroidPadPalette.Accent.copy(alpha = highlight.strength * 0.09f)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(color, color.copy(alpha = 0f)),
                center = center,
                radius = highlightRadius,
            ),
            topLeft = Offset(center.x - highlightRadius, center.y - highlightRadius),
            size = Size(highlightRadius * 2f, highlightRadius * 2f),
        )
    }

    path.reset()
    for (orientation in 0..1) {
        val vertical = orientation == 0
        val across = if (vertical) size.width else size.height
        val along = if (vertical) size.height else size.width
        val start = across % spacing / 2f
        var line = start
        while (line <= across) {
            if (groups.isEmpty()) {
                if (vertical) {
                    path.moveTo(line, 0f)
                    path.lineTo(line, along)
                } else {
                    path.moveTo(0f, line)
                    path.lineTo(along, line)
                }
            } else {
                var distance = -spacing
                while (distance < along + 2f * spacing) {
                    val x = if (vertical) line else distance
                    val y = if (vertical) distance else line
                    var warpedX = x
                    var warpedY = y

                    groups.forEach { group ->
                        var displacementX = 0f
                        var displacementY = 0f
                        var weight = 0f
                        var peak = 0f
                        group.forEach { spot ->
                            val dx = x - spot.position.x
                            val dy = y - spot.position.y
                            val falloff = 1f - (dx * dx + dy * dy) / radiusSquared
                            if (falloff > 0f) {
                                val bulge = spot.strength * falloff * falloff
                                displacementX += dx * bulge
                                displacementY += dy * bulge
                                weight += bulge
                                peak = max(peak, bulge)
                            }
                        }
                        if (weight > 0f) {
                            warpedX += displacementX * peak / weight
                            warpedY += displacementY * peak / weight
                        }
                    }

                    if (distance == -spacing) path.moveTo(warpedX, warpedY)
                    else path.lineTo(warpedX, warpedY)
                    distance += step
                }
            }
            line += spacing
        }
    }

    drawPath(
        path = path,
        color = AndroidPadPalette.Accent.copy(alpha = 0.18f),
        style = Stroke(width = max(0.65f, density)),
    )
}
