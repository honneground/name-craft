package com.namecraft.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * How things move, in one place. What travels or grows has a little spring in it, as in Material 3
 * Expressive. What makes room for something else does not, or the whole page would wobble.
 */
object Motion {
    fun <T> lively(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.7f, stiffness = 500f)
    fun <T> calm(): FiniteAnimationSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 700f)

    /** Pages that lie side by side: the new one comes from its side. */
    fun sideways(forward: Boolean): ContentTransform {
        val side = if (forward) 1 else -1
        return ContentTransform(
            targetContentEnter = slideInHorizontally(calm()) { side * it / 8 } + fadeIn(tween(170)),
            initialContentExit = slideOutHorizontally(calm()) { -side * it / 8 } + fadeOut(tween(130)),
            sizeTransform = SizeTransform(clip = false),
        )
    }

    /** One thing in the place of another. */
    fun swap() = ContentTransform(
        targetContentEnter = fadeIn(tween(160)) + scaleIn(calm(), initialScale = 0.96f),
        initialContentExit = fadeOut(tween(120)),
        sizeTransform = SizeTransform(clip = false) { _, _ -> calm() },
    )

    val popIn: EnterTransition get() = fadeIn(tween(120)) + scaleIn(lively(), initialScale = 0.6f)
    val popOut: ExitTransition get() = fadeOut(tween(100)) + scaleOut(calm(), targetScale = 0.6f)
    val unfold: EnterTransition get() = expandVertically(calm()) + fadeIn(tween(200))
    val fold: ExitTransition get() = shrinkVertically(calm()) + fadeOut(tween(120))
}

/** The last [value] that was there, so that something stays drawn while it goes away. */
@Composable
fun <T : Any> rememberLast(value: T?): T? {
    var last by remember { mutableStateOf(value) }
    SideEffect { if (value != null) last = value }
    return value ?: last
}
