package com.namecraft.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private val Letter = PathParser().parsePathString(
    "M80 128A32 32 0 0 1 136.7 107.7L300.9 307.8Q306 314 306 321V338Q306 344 300 344H296A44 44 0 0 0 267 354.9Q261.8 361 257.4 355.6L144 217.4V384A32 32 0 0 1 80 384Z"
).toPath()

private val Cursor = PathParser().parsePathString(
    "M350 124V388M296 124H404M296 388H404"
).toPath()

/** An N whose right stem is the text cursor of a rename field, in one stroke weight. Same drawing as `icon.svg`. */
@Composable
fun BrandMark(modifier: Modifier = Modifier.size(24.dp)) {
    Canvas(modifier) {
        val unit = size.minDimension / 512f
        drawRoundRect(Color(0xFF2457F0), cornerRadius = CornerRadius(116f * unit))
        scale(unit, pivot = Offset.Zero) {
            drawPath(Letter, Color.White)
            drawPath(Cursor, Color(0xFFFFC24B), style = Stroke(56f, cap = StrokeCap.Round))
        }
    }
}
