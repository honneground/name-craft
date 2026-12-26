package com.namecraft.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private val Flower = PathParser().parsePathString(
    "M37.87 7.7 C40.38 -1.92 59.62 -1.92 62.13 7.7 Q63.1 9.68 65.05 8.65" +
        "C72.73 2.34 88.3 13.65 84.67 22.91 Q84.3 25.08 86.48 25.4" +
        "C96.4 24.81 102.35 43.11 93.97 48.46 Q92.4 50 93.97 51.54" +
        "C102.35 56.89 96.4 75.19 86.48 74.6 Q84.3 74.92 84.67 77.09" +
        "C88.3 86.35 72.73 97.66 65.05 91.35 Q63.1 90.32 62.13 92.3" +
        "C59.62 101.92 40.38 101.92 37.87 92.3 Q36.9 90.32 34.95 91.35" +
        "C27.27 97.66 11.7 86.35 15.33 77.09 Q15.7 74.92 13.52 74.6" +
        "C3.6 75.19 -2.35 56.89 6.03 51.54 Q7.6 50 6.03 48.46 C-2.35 43.11 3.6 24.81 13.52 25.4" +
        "Q15.7 25.08 15.33 22.91 C11.7 13.65 27.27 2.34 34.95 8.65 Q36.9 9.68 37.87 7.7Z"
).toPath()

private val Cursor = PathParser().parsePathString(
    "M29 22C36 22 41 24 45 28C49 24 54 22 61 22A6.5 6.5 0 0 1 61 35Q52 35 52 44V56Q52 65 61 65" +
        "A6.5 6.5 0 0 1 61 78C54 78 49 76 45 72C41 76 36 78 29 78A6.5 6.5 0 0 1 29 65Q38 65 38 56" +
        "V44Q38 35 29 35A6.5 6.5 0 0 1 29 22Z"
).toPath()

private val Spark = PathParser().parsePathString(
    "M70 38Q71 36 72 38Q74 47 83 49Q85 50 83 51Q74 53 72 62Q71 64 70 62Q68 53 59 51Q57 50 59 49" +
        "Q68 47 70 38Z"
).toPath()

/** The in-app mark uses a flower behind the launcher icon's cursor and spark. */
@Composable
fun BrandMark(modifier: Modifier = Modifier.size(24.dp)) {
    Canvas(modifier) {
        scale(size.minDimension / 100f, pivot = Offset.Zero) {
            drawPath(Flower, Color(0xFF5645B5))
            drawPath(Cursor, Color(0xFFF9F5FF))
            drawPath(Spark, Color(0xFFDBF993))
        }
    }
}
