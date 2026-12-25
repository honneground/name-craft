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
    "M110 104H184Q196 104 203.7 113.2L322 255.2V408H316L196 264V394Q196 408 182 408H110Q96 408 96 394V118Q96 104 110 104Z"
).toPath()

private val Cursor = PathParser().parsePathString(
    "M330 104H402Q416 104 416 118V394Q416 408 402 408H316V118Q316 104 330 104Z"
).toPath()

/** An N whose right stem is the text cursor of a rename field. Same drawing as `icon.svg`. */
@Composable
fun BrandMark(modifier: Modifier = Modifier.size(24.dp)) {
    Canvas(modifier) {
        val unit = size.minDimension / 512f
        drawRoundRect(Color(0xFF2457F0), cornerRadius = CornerRadius(116f * unit))
        scale(unit, pivot = Offset.Zero) {
            drawPath(Letter, Color.White)
            drawPath(Cursor, Color(0xFFFFC24B))
        }
    }
}
