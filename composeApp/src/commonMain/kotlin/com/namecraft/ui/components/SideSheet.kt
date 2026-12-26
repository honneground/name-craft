package com.namecraft.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.ui.theme.LocalUi

internal val SheetWidth = 420.dp

/**
 * Slides [content] in from the right over the page, for whatever [panel] is not null. The page
 * stays visible beside it, so a change of the settings shows at once; a click there closes the sheet.
 */
@Composable
fun <T : Any> SideSheet(panel: T?, floating: Boolean, onClose: () -> Unit, content: @Composable (T) -> Unit) {
    // What was open last stays drawn while it slides out.
    var last by remember { mutableStateOf(panel) }
    SideEffect { if (panel != null) last = panel }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(panel != null, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.12f))
                    .clickable(interactionSource = null, indication = null, onClick = onClose),
            )
        }
        AnimatedVisibility(
            visible = panel != null,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(spring<IntOffset>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { it },
            exit = slideOutHorizontally(tween(180)) { it },
        ) {
            Surface(
                modifier = if (floating) Modifier.padding(8.dp).width(SheetWidth).fillMaxHeight() else Modifier.fillMaxSize(),
                shape = if (floating) LocalUi.current.shapes.dialog else RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = if (floating) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                shadowElevation = if (floating) 10.dp else 0.dp,
            ) {
                (panel ?: last)?.let { content(it) }
            }
        }
    }
}

@Composable
fun SheetHeader(title: String, onClose: () -> Unit) {
    val ui = LocalUi.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = ui.edge + ui.inset, end = ui.edge, top = ui.edge),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        IconAction(Icons.Rounded.Close, LocalAppStrings.current.close, onClose)
    }
}
