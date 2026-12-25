package com.namecraft.ui.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.FontHinting
import androidx.compose.ui.text.FontRasterizationSettings
import androidx.compose.ui.text.PlatformParagraphStyle
import androidx.compose.ui.text.PlatformTextStyle

/** The default rounds every letter to whole pixels, which spaces small text unevenly on ordinary screens. */
@OptIn(ExperimentalTextApi::class)
internal actual val textRendering: PlatformTextStyle? = FontRasterizationSettings.PlatformDefault.let {
    PlatformTextStyle(
        spanStyle = null,
        paragraphStyle = PlatformParagraphStyle(
            FontRasterizationSettings(it.smoothing, FontHinting.None, subpixelPositioning = true, autoHintingForced = false),
        ),
    )
}
