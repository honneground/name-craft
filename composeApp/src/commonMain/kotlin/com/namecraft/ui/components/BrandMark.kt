package com.namecraft.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private val Letter = PathParser().parsePathString(
    "M84 96H150L303 301V346H292A43 43 0 0 0 264.3 356.1L150 203V416H84Z"
).toPath()

private val Cursor = PathParser().parsePathString(
    "M292 96H406A27 27 0 0 1 406 150H379V362H406A27 27 0 0 1 406 416H292A27 27 0 0 1 292 362H319V150H292A27 27 0 0 1 292 96Z"
).toPath()

/** An N whose right stem is the text cursor of a rename field. Same drawing as `icon.svg`. */
@Composable
fun BrandMark(modifier: Modifier = Modifier.size(24.dp)) {
    Canvas(modifier) {
        val unit = size.minDimension / 512f
        drawRoundRect(Color(0xFF315FDA), cornerRadius = CornerRadius(116f * unit))
        scale(unit, pivot = Offset.Zero) {
            drawPath(Letter, Color.White)
            drawPath(Cursor, Color(0xFFFEC762))
        }
    }
}
