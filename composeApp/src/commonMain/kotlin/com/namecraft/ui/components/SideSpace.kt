package com.namecraft.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.ui.theme.LocalUi
import com.namecraft.ui.theme.Motion
import com.namecraft.ui.theme.rememberLast

/** How much the side takes of a pane this wide; null where it covers the list instead. */
fun sideWidth(pane: Dp): Dp? = if (pane >= 600.dp) (pane * 0.4f).coerceIn(320.dp, 400.dp) else null

private val slideIn: EnterTransition
    get() = slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { it }
private val slideOut: ExitTransition get() = slideOutHorizontally(tween(180)) { it }

/**
 * The [list], and the one place on the right for everything that opens beside it: a file, the
 * settings, the appearance, the log. It pushes in and narrows the list and the buttons [below] it,
 * so that all of it can be used together. Without the room for two it covers the list, but not the buttons.
 */
@Composable
internal fun <T : Any> WithSide(
    /** What to show there; null closes it. */
    side: T?,
    modifier: Modifier,
    content: @Composable (T) -> Unit,
    below: @Composable () -> Unit,
    list: @Composable () -> Unit,
) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val beside = sideWidth(maxWidth)
    val width = beside ?: maxWidth
    // What was open last stays drawn while it slides out.
    val shown = rememberLast(side)
    val card: @Composable () -> Unit = {
        SideCard(Modifier.width(width).fillMaxHeight()) { if (shown != null) AnimatedContent(shown, Modifier.fillMaxSize(), { Motion.swap() }) { content(it) } }
    }
    val push = spring<IntSize>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                list()
                // Inside a column and a row, each of which has an animation of its own.
                androidx.compose.animation.AnimatedVisibility(side != null && beside == null, enter = slideIn, exit = slideOut) { card() }
            }
            below()
        }
        AnimatedVisibility(
            visible = side != null && beside != null,
            enter = expandHorizontally(push, expandFrom = Alignment.Start) + fadeIn(),
            exit = shrinkHorizontally(push, shrinkTowards = Alignment.Start) + fadeOut(),
        ) {
            Box(Modifier.padding(start = LocalUi.current.gap, bottom = LocalUi.current.edge)) { card() }
        }
    }
}

/** The same on a phone, for what has nothing to do with the list: over the whole page. */
@Composable
internal fun <T : Any> SidePage(side: T?, content: @Composable (T) -> Unit) {
    val shown = rememberLast(side)
    AnimatedVisibility(side != null, enter = slideIn, exit = slideOut) {
        val ui = LocalUi.current
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer).padding(ui.edge)) {
            SideCard(Modifier.fillMaxSize()) { if (shown != null) content(shown) }
        }
    }
}

@Composable
private fun SideCard(modifier: Modifier, content: @Composable () -> Unit) = CompositionLocalProvider(LocalInContainer provides true) {
    Box(
        modifier
            .clip(LocalUi.current.shapes.panel)
            .background(MaterialTheme.colorScheme.surfaceBright)
            // Clicks must not get through to what it covers.
            .pointerInput(Unit) {},
    ) { content() }
}

/** The top of everything that opens on the side, with the button that closes it. */
@Composable
internal fun SideHeader(
    title: String,
    onClose: () -> Unit,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    actions: @Composable () -> Unit = {},
) = Row(
    modifier = Modifier.fillMaxWidth().padding(start = LocalUi.current.inset, end = 6.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(title, Modifier.weight(1f).padding(end = 6.dp), style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
    actions()
    IconAction(Icons.Rounded.Close, LocalAppStrings.current.close, onClose)
}
