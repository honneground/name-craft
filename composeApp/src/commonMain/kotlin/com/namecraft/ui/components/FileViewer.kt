package com.namecraft.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.namecraft.engine.DateFormatter
import com.namecraft.engine.SizeFormatter
import com.namecraft.i18n.BatchStrings
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.i18n.ViewerStrings
import com.namecraft.model.AppSettings
import com.namecraft.model.FileItem
import com.namecraft.model.with
import com.namecraft.ui.theme.LocalUi
import kotlinx.coroutines.delay

/** Shows what is in [item], so that nobody has to guess it from the old name. */
@Composable
internal fun FileViewer(
    item: FileItem,
    /** Null when the name stays. */
    newName: String?,
    settings: AppSettings,
    look: suspend (FileItem) -> Looked,
    onStep: (Int) -> Unit,
    onEdit: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    var looked by remember { mutableStateOf<Pair<FileItem, Looked>?>(null) }
    LaunchedEffect(item.id, item.sizeBytes, item.lastModifiedMillis) { looked = item to look(item) }
    // A file that just got its new name still looks the same.
    val current = looked?.takeIf { (seen, _) -> seen.id == item.id || seen.isSameFileAs(item) }?.second

    Column(modifier.clip(ui.shapes.panel).background(colors.surfaceBright)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = ui.inset, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.name,
                modifier = Modifier.weight(1f).padding(end = 6.dp),
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = ui.nameFont),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            IconAction(Icons.Rounded.KeyboardArrowUp, ViewerStrings.PREVIOUS, { onStep(-1) })
            IconAction(Icons.Rounded.KeyboardArrowDown, ViewerStrings.NEXT, { onStep(1) })
            IconAction(Icons.Rounded.Close, LocalAppStrings.current.close, onClose)
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = ui.edge)
                .clip(ui.shapes.card)
                .background(colors.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            // Each file starts at its own top.
            AnimatedContent(
                targetState = item to current?.contents,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(110)) },
                contentAlignment = Alignment.Center,
                contentKey = { (of, contents) -> of.id to contents },
            ) { (of, contents) -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Contents(of, contents) } }
        }
        Details(item, newName, settings, current, onEdit)
    }
}

private fun FileItem.isSameFileAs(other: FileItem) =
    sizeBytes > 0 && sizeBytes == other.sizeBytes && lastModifiedMillis == other.lastModifiedMillis && parentRef == other.parentRef

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Contents(item: FileItem, contents: FileContents?) {
    when (contents) {
        null -> {
            // Most files are there before anybody could read this.
            var isSlow by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                delay(400)
                isSlow = true
            }
            if (isSlow) LoadingIndicator(Modifier.size(64.dp).semantics { contentDescription = ViewerStrings.LOADING })
        }
        is FileContents.Image -> Image(
            bitmap = contents.picture.bitmap,
            contentDescription = ViewerStrings.picture(item.name),
            modifier = Modifier.fillMaxSize(),
            // Small pictures stay sharp.
            contentScale = ContentScale.Inside,
            filterQuality = FilterQuality.Medium,
        )
        is FileContents.Text -> SelectionContainer(Modifier.fillMaxSize()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = contents.text,
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
                if (contents.isCut) HintText(ViewerStrings.CUT)
            }
        }
        FileContents.Unknown -> Nothing(item, if (item.isDirectory) ViewerStrings.FOLDER else ViewerStrings.UNKNOWN)
        FileContents.Empty -> Nothing(item, ViewerStrings.EMPTY)
        FileContents.TooLarge -> Nothing(item, ViewerStrings.TOO_LARGE)
        FileContents.Unreadable -> Nothing(item, ViewerStrings.UNREADABLE)
        FileContents.Sample -> Nothing(item, ViewerStrings.SAMPLE)
    }
}

@Composable
private fun Nothing(item: FileItem, reason: String) = Column(
    modifier = Modifier.padding(20.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    ItemIcon(item, 72.dp)
    Text(
        text = reason,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun Details(item: FileItem, newName: String?, settings: AppSettings, looked: Looked?, onEdit: () -> Unit) {
    val ui = LocalUi.current
    val known = looked?.details?.let(item::with) ?: item
    val picture = (looked?.contents as? FileContents.Image)?.picture
    val width = picture?.width ?: known.imageWidth
    val height = picture?.height ?: known.imageHeight
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = ui.inset, end = 6.dp, top = 6.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Fact(ViewerStrings.NEW_NAME, newName ?: "–", Modifier.weight(1f), isName = true)
            IconAction(Icons.Rounded.Edit, BatchStrings.EDIT_NAME, onEdit)
        }
        if (item.relativeParentPath.isNotEmpty()) Fact(ViewerStrings.LOCATION, item.relativeParentPath)
        if (!item.isDirectory) Fact(ViewerStrings.SIZE, SizeFormatter.format(item.sizeBytes, settings.sizeFormat))
        if (item.lastModifiedMillis > 0) Fact(ViewerStrings.MODIFIED, DateFormatter.localDateTime(item.lastModifiedMillis, settings.dateStyle))
        known.exifDate?.let { Fact(ViewerStrings.TAKEN, it.take(16).replace('T', ' ')) }
        if (width != null && height != null) Fact(ViewerStrings.DIMENSIONS, "$width × $height")
        known.title?.let { Fact(ViewerStrings.TITLE, it) }
        known.artist?.let { Fact(ViewerStrings.ARTIST, it) }
        known.album?.let { Fact(ViewerStrings.ALBUM, it) }
    }
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier = Modifier, isName: Boolean = false) = Row(modifier) {
    val style = MaterialTheme.typography.bodySmall
    Text(label, Modifier.width(84.dp), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    Text(
        text = value,
        modifier = Modifier.weight(1f),
        style = if (isName) style.copy(fontFamily = LocalUi.current.nameFont) else style,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}
