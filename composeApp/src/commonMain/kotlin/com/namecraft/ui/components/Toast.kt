package com.namecraft.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.state.BannerKind
import com.namecraft.ui.theme.LocalDiffColors
import com.namecraft.ui.theme.LocalUi
import com.namecraft.ui.theme.Motion
import kotlinx.coroutines.delay

class ToastVisuals(
    override val message: String,
    override val actionLabel: String?,
    val kind: BannerKind,
) : SnackbarVisuals {
    override val withDismissAction = true
    override val duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
}

/** Shows one message after the other. They float up, and make way for the next one. */
@Composable
fun ToastHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    val current = state.currentSnackbarData
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(current) {
        val toast = current ?: return@LaunchedEffect
        val hasAction = toast.visuals.actionLabel != null
        val usual = if (hasAction) 10_000L else 4_000L
        // Some people have asked their system for more time to read.
        delay(accessibility?.calculateRecommendedTimeoutMillis(usual, containsIcons = true, containsText = true, containsControls = hasAction) ?: usual)
        toast.dismiss()
    }
    AnimatedContent(
        targetState = current,
        modifier = modifier,
        transitionSpec = {
            (slideInVertically(Motion.lively()) { it } + scaleIn(Motion.lively(), initialScale = 0.85f) + fadeIn(tween(140)))
                .togetherWith(slideOutVertically(Motion.calm()) { it / 2 } + scaleOut(Motion.calm(), targetScale = 0.92f) + fadeOut(tween(130)))
                .using(SizeTransform(clip = false))
        },
        contentAlignment = Alignment.BottomCenter,
    ) { toast -> if (toast != null) Toast(toast) }
}

/** Belongs to the page like its other containers, and is only as wide as its message. */
@Composable
private fun Toast(toast: SnackbarData) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    val diff = LocalDiffColors.current
    val (icon, background, foreground) = when ((toast.visuals as? ToastVisuals)?.kind ?: BannerKind.INFO) {
        BannerKind.DONE -> Triple(Icons.Rounded.Check, diff.addedBg, diff.addedFg)
        BannerKind.PROBLEM -> Triple(Icons.Rounded.PriorityHigh, colors.errorContainer, colors.onErrorContainer)
        BannerKind.INFO -> Triple(Icons.Rounded.Info, colors.primaryContainer, colors.onPrimaryContainer)
    }
    Surface(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp).widthIn(max = 560.dp).semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(ui.shapes.buttonRadius(56.dp)),
        color = colors.surfaceBright,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 52.dp).padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(32.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(18.dp), tint = foreground)
            }
            Text(
                text = toast.visuals.message,
                modifier = Modifier.weight(1f, fill = false).padding(end = 6.dp),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                toast.visuals.actionLabel?.let { AppButton(it, toast::performAction) }
                IconAction(Icons.Rounded.Close, LocalAppStrings.current.close, toast::dismiss)
            }
        }
    }
}
