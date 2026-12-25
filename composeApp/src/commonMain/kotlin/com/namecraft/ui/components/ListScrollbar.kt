package com.namecraft.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Draggable scrollbar where a mouse is the norm; nothing on touch platforms. */
@Composable
expect fun ListScrollbar(state: LazyListState, modifier: Modifier = Modifier)
