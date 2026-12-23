package com.edde746.plezy.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.input.PlayerCommand
import com.edde746.plezy.presentation.browse.PlaceholderKind
import com.edde746.plezy.presentation.player.PlayerUiState
import com.edde746.plezy.presentation.player.TimelineState
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ArtworkPlaceholder
import com.edde746.plezy.ui.components.sectionTitleStyle
import com.edde746.plezy.ui.adaptive.PLEBZ_TV_MARGIN
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalPlebzSignalAccent
import com.edde746.plezy.ui.theme.PlezyColors
import dev.edde746.focus.focusRing
import kotlinx.coroutines.flow.StateFlow

/**
 * Plebz: the chapters and the queue on a TV's islands ([com.edde746.plezy.input.PlayerMenu.CONTENT_STRIP], Down from the
 * button row), as Plebz 2.x's `ContentStrip(rowLook: true)`: a row of the start page in place of the buttons, no pane,
 * at the page's margin and running on off the end. Its heading names the page on show, the other one dimmed beside it
 * where there are both (Down leads from the chapters to the queue, Up back); 16:9 pictures with the posters' ring, the
 * one playing marked "Läuft gerade" with its progress, its name and facts under it. OK seeks to a chapter or plays an
 * entry; Up from the first page closes it, back to the buttons; it hides with the controls, each key in it keeping them up. Harness names `player.strip.row`,
 * `player.strip.chapter.<index>`, `player.strip.queue.<index>`.
 */
@Composable
internal fun PlebzContentStrip(
    state: PlayerUiState,
    timeline: StateFlow<TimelineState>,
    onCommand: (PlayerCommand) -> Unit,
    onActivity: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chapters = state.chapters
    val queue = state.queue
    if (chapters.isEmpty() && queue.isEmpty()) return
    var queuePage by remember { mutableStateOf(chapters.isEmpty()) }
    val onQueue = queuePage && queue.isNotEmpty() || chapters.isEmpty()
    val both = chapters.isNotEmpty() && queue.isNotEmpty()
    val heading = sectionTitleStyle().copy(color = Color.White)
    Column(
        modifier
            .fillMaxWidth()
            .layoutProbe("player.strip.row", reportsFocus = false)
            // The ends of the row hold the cursor: past them it would fall through to the player beneath.
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup()
            .onPreviewKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // Every key in the row is activity for the controls' timer, which the row hides by.
                onActivity()
                when (it.key) {
                    Key.DirectionUp -> {
                        if (onQueue && chapters.isNotEmpty()) queuePage = false else onCommand(PlayerCommand.CloseMenu)
                        true
                    }
                    Key.DirectionDown -> {
                        if (!onQueue && queue.isNotEmpty()) queuePage = true
                        true
                    }
                    else -> false
                }
            }
            .padding(bottom = 12.dp),
    ) {
        Icon(
            PlezyIcons.KeyboardArrowUp,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.7f),
            modifier = Modifier.align(Alignment.CenterHorizontally).size(24.dp),
        )
        Row(Modifier.padding(start = PLEBZ_TV_MARGIN, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val shown = if (onQueue) T.videoControls.queue else T.videoControls.chapters
            Text(shown, style = heading)
            if (both) Text(if (onQueue) T.videoControls.chapters else T.videoControls.queue, style = heading.copy(color = Color.White.copy(alpha = 0.38f)))
        }
        val progress by timeline.collectAsState()
        // A page of its own each: its cursor starts on the entry playing, wherever the other page's was.
        key(onQueue) {
            if (onQueue) {
                val current = queue.indexOfFirst { it.current }.coerceAtLeast(0)
                StripRow(queue.size, current) { index, tileModifier ->
                    val item = queue[index]
                    StripTile(
                        imageUrl = item.imageUrl,
                        kind = PlaceholderKind.EPISODE,
                        title = item.title,
                        facts = item.subtitle,
                        current = item.current,
                        progress = if (item.current) progress.progress else null,
                        blurred = item.spoiler,
                        onClick = { onCommand(PlayerCommand.PlayQueueItem(item.key)) },
                        modifier = tileModifier.layoutProbe("player.strip.queue.$index"),
                    )
                }
            } else {
                val current = chapters.indexOfFirst { it.current }.coerceAtLeast(0)
                StripRow(chapters.size, current) { index, tileModifier ->
                    val chapter = chapters[index]
                    StripTile(
                        imageUrl = chapter.imageUrl,
                        kind = PlaceholderKind.MOVIE,
                        title = chapter.title,
                        facts = chapter.start,
                        current = chapter.current,
                        progress = if (chapter.current) chapterShare(progress, index) else null,
                        blurred = false,
                        onClick = { chapter.command?.let(onCommand) },
                        modifier = tileModifier.layoutProbe("player.strip.chapter.$index"),
                    )
                }
            }
        }
    }
}

/** How far the playhead is into chapter [index], from the timeline's chapter starts; null where they don't say. */
private fun chapterShare(timeline: TimelineState, index: Int): Float? {
    val starts = timeline.chapters
    val start = starts.getOrNull(index) ?: return null
    val end = starts.getOrNull(index + 1) ?: 1f
    if (end <= start) return null
    return ((timeline.progress - start) / (end - start)).coerceIn(0f, 1f)
}

/** The row's tiles, its cursor on [current] as it opens (the claim retries until the row has laid the tile out). */
@Composable
private fun StripRow(count: Int, current: Int, tile: @Composable (Int, Modifier) -> Unit) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (current - 1).coerceAtLeast(0))
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(20) {
            withFrameNanos { }
            if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }
    LazyRow(
        state = list,
        // Room above and below for the ring of a focused tile.
        contentPadding = PaddingValues(start = PLEBZ_TV_MARGIN, end = PLEBZ_TV_MARGIN, top = STRIP_RING_ROOM, bottom = STRIP_RING_ROOM),
        horizontalArrangement = Arrangement.spacedBy(STRIP_GAP),
    ) {
        itemsIndexed(List(count) { it }) { index, _ ->
            tile(index, if (index == current) Modifier.focusRequester(first) else Modifier)
        }
    }
}

@Composable
private fun StripTile(
    imageUrl: String?,
    kind: PlaceholderKind,
    title: String,
    facts: String?,
    current: Boolean,
    progress: Float?,
    blurred: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    // The posters' corner, as the start page's tiles.
    val shape = androidx.compose.material3.MaterialTheme.shapes.medium
    Column(modifier.width(STRIP_TILE_WIDTH)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(STRIP_TILE_WIDTH * 9 / 16)
                .focusRing(shape)
                .clip(shape)
                .background(PlezyColors.SurfaceHigh)
                .clickable(role = Role.Button, onClick = onClick),
        ) {
            RemoteImage(
                imageUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                blank = PlezyColors.SurfaceHigh,
                blurred = blurred,
                error = { ArtworkPlaceholder(kind) },
            )
            if (current) {
                // Monochrom: the mark is the pill opposite the dark ground, never a colour.
                Text(
                    T.plebzPlayer.nowPlaying,
                    style = TextStyle(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = Color(0xFF111317),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                progress?.let { share ->
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.3f)),
                    ) {
                        Box(Modifier.fillMaxWidth(share).height(3.dp).background(LocalPlebzSignalAccent.current))
                    }
                }
            }
        }
        Text(
            title,
            Modifier.padding(top = 6.dp),
            style = TextStyle(fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        facts?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
                color = Color.White.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Plebz 2.x's 336 × 189 at 1920, the start page's wide tiles, and the 24 between them, halved. */
private val STRIP_TILE_WIDTH: Dp = 168.dp
private val STRIP_GAP: Dp = 12.dp
private val STRIP_RING_ROOM: Dp = 8.dp
