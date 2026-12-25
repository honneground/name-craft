package com.namecraft.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset

private val Tile = Color(0xFF2457F0)
private val Cursor = Color(0xFFFFC24B)

/** An N whose right stem is the text cursor of a rename field. Same drawing as `icon.svg`. */
@Composable
fun BrandMark(modifier: Modifier = Modifier.size(24.dp)) {
    Canvas(modifier) {
        val unit = size.minDimension / 512f
        drawRoundRect(Tile, cornerRadius = CornerRadius(116f * unit))
        scale(unit, pivot = Offset.Zero) {
            val letter = Path().apply {
                moveTo(126f, 372f)
                lineTo(126f, 140f)
                lineTo(322f, 372f)
            }
            val cursor = Path().apply {
                moveTo(352f, 116f)
                lineTo(352f, 396f)
                moveTo(306f, 116f)
                lineTo(398f, 116f)
                moveTo(306f, 396f)
                lineTo(398f, 396f)
            }
            drawPath(letter, Color.White, style = Stroke(56f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(cursor, Tile, style = Stroke(70f, cap = StrokeCap.Round))
            drawPath(cursor, Cursor, style = Stroke(40f, cap = StrokeCap.Round))
        }
    }
}
