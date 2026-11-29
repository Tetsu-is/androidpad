package io.github.androidpad

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

private val raisedDark = Shadow(10.dp, Color(0xFF141519), offset = DpOffset(5.dp, 5.dp))
private val raisedLight = Shadow(9.dp, Color(0xFF343740), offset = DpOffset((-4).dp, (-4).dp))
private val recessedDark = Shadow(12.dp, Color(0xFF14151A), offset = DpOffset(6.dp, 6.dp))
private val recessedLight = Shadow(11.dp, Color(0xFF2C2F38), offset = DpOffset((-5).dp, (-5).dp))

internal fun Modifier.raisedSurface(shape: Shape): Modifier =
    dropShadow(shape, raisedDark).dropShadow(shape, raisedLight)

internal fun Modifier.recessedSurface(shape: Shape): Modifier =
    innerShadow(shape, recessedDark).innerShadow(shape, recessedLight)
