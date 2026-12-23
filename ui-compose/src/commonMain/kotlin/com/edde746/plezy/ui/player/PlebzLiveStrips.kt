package com.edde746.plezy.ui.player

import androidx.compose.runtime.CompositionLocalProvider
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.presentation.theme.Palette
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.PlezyColorSet
import com.edde746.plezy.ui.theme.plebzIsland
import com.edde746.plezy.ui.theme.PlebzIslandRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.edde746.plezy.format.clockTime
import com.edde746.plezy.input.PlayerCommand
import com.edde746.plezy.livetv.playback.LiveStripChannel
import com.edde746.plezy.presentation.player.PlayerUiState
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.use24HourClock
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalPlebzSignalAccent
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import com.edde746.plezy.presentation.livetv.LiveTvGroupOption
import com.edde746.plezy.ui.livetv.PlebzGroupColumnEntry
import com.edde746.plezy.ui.livetv.buildPlebzGroupColumnEntries
import com.edde746.plezy.ui.livetv.splitGroupQualityTag
import kotlin.time.Clock

/**
 * Plebz: the live player's channel strip, as Plebz 2.x's `LiveChannelStrip` (Left with the controls down), on Monochrom's
 * island (the user's call 2026-12-18: the strip over a shade looked out of place): one island docked at the foot, 12 dp
 * clear of the edges, holding what is on the channel the cursor rests on (not the one playing: walking the strip is how
 * one finds out what else is on) — the channel, the programme, its slot and how far it has run on the start half, what
 * follows and three lines of its summary on the other — a hairline, and the channels as logo tiles side by side. Left
 * and Right walk it, OK tunes, Up and Back close it. Harness names `player.liveStrip`, `player.liveStrip.<index>`.
 */
@Composable
internal fun PlebzLiveChannelStrip(state: PlayerUiState, onCommand: (PlayerCommand) -> Unit, modifier: Modifier = Modifier) {
    val channels = state.liveChannels
    if (channels.isEmpty()) return
    val start = state.liveChannelIndex.coerceIn(0, channels.lastIndex)
    var focused by remember { mutableIntStateOf(start) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (start - 2).coerceAtLeast(0))
    val first = remember { FocusRequester() }
    // The tile under the cursor is built only once the row has laid it out: the claim retries across frames.
    LaunchedEffect(Unit) {
        repeat(20) {
            withFrameNanos { }
            if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }
    // Monochrom's island in its dark tones: the player stays dark.
    val island = remember { PlezyColorSet(Palette.MONO_DARK) }
    CompositionLocalProvider(LocalPlezyColors provides island) {
        Column(
            modifier
                .fillMaxWidth()
                .padding(STRIP_INSET)
                .plebzIsland(island)
                .layoutProbe("player.liveStrip", reportsFocus = false)
                // The ends of the row hold the cursor: past them it would fall through to the player beneath.
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .onPreviewKeyEvent {
                    if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (it.key) {
                        Key.DirectionUp -> {
                            onCommand(PlayerCommand.CloseMenu)
                            true
                        }
                        Key.DirectionDown -> true
                        else -> false
                    }
                }
                .padding(top = 18.dp, bottom = 14.dp),
        ) {
            StripInfo(channels[focused.coerceIn(0, channels.lastIndex)], island, Modifier.padding(horizontal = 24.dp))
            Box(Modifier.padding(horizontal = 24.dp, vertical = 12.dp).fillMaxWidth().height(1.dp).background(island.divider))
            LazyRow(
                state = list,
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(channels, key = { _, channel -> channel.key }) { index, channel ->
                    StripTile(
                        channel,
                        island,
                        playing = index == state.liveChannelIndex,
                        onFocused = { focused = index },
                        onClick = { onCommand(PlayerCommand.TuneLiveChannel(index)) },
                        modifier = (if (index == start) Modifier.focusRequester(first) else Modifier).layoutProbe("player.liveStrip.$index"),
                    )
                }
            }
        }
    }
}

/**
 * The strip's info block for [channel] (Plebz 2.x's `_buildFocusedInfo`), in two halves: the channel over the programme,
 * its slot with the time left and the progress; what follows over the summary.
 */
@Composable
private fun StripInfo(channel: LiveStripChannel, island: PlezyColorSet, modifier: Modifier = Modifier) {
    val use24 = use24HourClock()
    val nowSeconds = Clock.System.now().epochSeconds
    // The guide is read every ten minutes: an airing that has ended since gives way to the one after it.
    val ended = channel.now?.endsAt?.let { it <= nowSeconds } == true
    val now = if (ended) channel.next ?: channel.now else channel.now
    val following = if (ended) null else channel.next
    val small = stripText(12.sp)
    Row(modifier.fillMaxWidth().heightIn(min = 74.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(channel.number, channel.name).joinToString("  ·  "),
                style = small.copy(fontWeight = FontWeight.Medium),
                color = island.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                now?.title ?: channel.name,
                Modifier.padding(top = 3.dp),
                style = stripText(18.sp).copy(fontWeight = FontWeight.SemiBold),
                color = island.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val begins = now?.beginsAt
            val ends = now?.endsAt
            if (begins != null && ends != null) {
                val running = ends > begins && nowSeconds in begins..ends
                val slot = "${clockTime(begins, use24)} – ${clockTime(ends, use24)}"
                val left = if (running) T.liveTv.minutesLeft(((ends - nowSeconds) / 60).toInt().toString()) else null
                Text(
                    listOfNotNull(slot, left).joinToString("  ·  "),
                    Modifier.padding(top = 4.dp),
                    style = small,
                    color = island.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (running) {
                    val elapsed = ((nowSeconds - begins).toFloat() / (ends - begins)).coerceIn(0f, 1f)
                    Box(Modifier.padding(top = 8.dp).fillMaxWidth(0.6f).height(3.dp).clip(CircleShape).background(island.text.copy(alpha = 0.16f))) {
                        Box(Modifier.fillMaxWidth(elapsed).height(3.dp).clip(CircleShape).background(LocalPlebzSignalAccent.current))
                    }
                }
            }
        }
        Column(Modifier.weight(1f)) {
            following?.let { next ->
                val at = next.beginsAt?.let { clockTime(it, use24) }
                Text(
                    if (at != null) T.liveTv.upNextAt(at, next.title) else next.title,
                    style = small.copy(fontWeight = FontWeight.Medium),
                    color = island.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            now?.summary?.let { summary ->
                Text(
                    summary,
                    Modifier.padding(top = if (following != null) 5.dp else 0.dp),
                    style = small,
                    color = island.textMuted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun stripText(size: TextUnit) = TextStyle(fontSize = size, lineHeight = size * 1.3f)

/**
 * A channel's tile: its logo fitted inside (its name set in the tile where it has none), its number a small mark in the
 * corner, a faint plate of the island's ink at rest; focus brightens the plate and draws a white edge round it (never a
 * white fill: logos are mostly white, the user's call 2026-12-18); the channel playing has an accent bar along its foot.
 */
@Composable
private fun StripTile(
    channel: LiveStripChannel,
    island: PlezyColorSet,
    playing: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(TILE_CORNER)
    Box(
        modifier
            .size(width = TILE_WIDTH, height = TILE_HEIGHT)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .clip(shape)
            .background(island.text.copy(alpha = if (focused) 0.2f else 0.07f))
            .then(if (focused) Modifier.border(2.dp, island.text, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .focusable(interactionSource = interaction),
    ) {
        val logo = channel.logoUrl
        if (logo != null) {
            AsyncImage(
                model = logo,
                contentDescription = channel.name,
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
                contentScale = ContentScale.Fit,
            )
        } else {
            Text(
                channel.name,
                Modifier.align(Alignment.Center).padding(horizontal = 10.dp),
                style = stripText(12.sp).copy(fontWeight = FontWeight.Medium),
                color = if (focused) island.text else island.textMuted,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        channel.number?.let {
            Text(
                it,
                Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 5.dp),
                style = stripText(10.sp).copy(fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Medium),
                color = island.text.copy(alpha = if (playing || focused) 0.75f else 0.4f),
            )
        }
        if (playing) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(LocalPlebzSignalAccent.current))
    }
}

/**
 * Plebz: the live player's group list, as Plebz 2.x's `LiveGroupStrip` (Right with the controls down), on Monochrom's
 * island docked at the right edge at full height, 12 dp clear of the edges (the user's call 2026-12-18), its rows the
 * guide's group column's ([buildPlebzGroupColumnEntries]): "All channels" over a hairline, then each country as a
 * heading over its groups without the country's mark, the provider's "RAW" left out where names stay distinct, the
 * group in use in the place fill with a check. A pick narrows the zap list and the channel strip to it (null: all) and
 * closes; Left and Back close. Harness names `player.liveGroups`, `player.liveGroups.<index>` (the first is "All
 * channels", then the groups in their order).
 */
@Composable
internal fun PlebzLiveGroupStrip(state: PlayerUiState, onCommand: (PlayerCommand) -> Unit, modifier: Modifier = Modifier) {
    val groups = state.liveGroups
    if (groups.isEmpty()) return
    val total = if (state.liveGroup == null) state.liveChannels.size else groups.sumOf { it.count }
    val entries = remember(groups, total) {
        val options = listOf(LiveTvGroupOption(null, T.liveTv.allChannels, total)) + groups.map { LiveTvGroupOption(it.name, it.name, it.count) }
        buildPlebzGroupColumnEntries(options, hideCountryPrefix = true)
    }
    // The harness index of each group row: "All channels" 0, the groups from 1 in their order.
    val order = remember(groups) { groups.withIndex().associate { (index, group) -> group.name to index + 1 } }
    val startEntry = entries.indexOfFirst { it is PlebzGroupColumnEntry.Group && it.option.key == state.liveGroup }.coerceAtLeast(0)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (startEntry - 3).coerceAtLeast(0))
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(20) {
            withFrameNanos { }
            if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }
    val island = remember { PlezyColorSet(Palette.MONO_DARK) }
    Box(modifier.fillMaxSize().padding(STRIP_INSET), contentAlignment = Alignment.CenterEnd) {
        CompositionLocalProvider(LocalPlezyColors provides island) {
            Column(
                Modifier
                    .width(GROUPS_WIDTH)
                    .fillMaxHeight()
                    .plebzIsland(island)
                    .layoutProbe("player.liveGroups", reportsFocus = false)
                    // The first and last rows hold the cursor: past them it would fall through to the player beneath.
                    .focusProperties { onExit = { cancelFocusChange() } }
                    .focusGroup()
                    .onPreviewKeyEvent {
                        if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (it.key) {
                            Key.DirectionLeft -> {
                                onCommand(PlayerCommand.CloseMenu)
                                true
                            }
                            Key.DirectionRight -> true
                            else -> false
                        }
                    },
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 18.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        T.liveTv.channelGroups,
                        Modifier.weight(1f),
                        style = stripText(15.sp).copy(fontWeight = FontWeight.Bold),
                        color = island.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${groups.size}",
                        Modifier.clip(CircleShape).background(island.text.copy(alpha = 0.08f)).padding(horizontal = 8.dp, vertical = 2.dp),
                        style = stripText(11.sp).copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                        color = island.textMuted,
                    )
                }
                LazyColumn(
                    state = list,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    itemsIndexed(entries) { index, entry ->
                        when (entry) {
                            is PlebzGroupColumnEntry.Heading -> Text(
                                entry.title,
                                Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
                                style = stripText(11.sp).copy(fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
                                color = island.text.copy(alpha = 0.44f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            is PlebzGroupColumnEntry.Group -> Column(Modifier.fillMaxWidth()) {
                                val key = entry.option.key
                                PlebzIslandRow(
                                    if (key == null) entry.label else splitGroupQualityTag(entry.label).first,
                                    selected = key == state.liveGroup,
                                    onClick = { onCommand(PlayerCommand.SelectLiveGroup(key)) },
                                    modifier = (if (index == startEntry) Modifier.focusRequester(first) else Modifier)
                                        .layoutProbe("player.liveGroups.${key?.let { order[it] } ?: 0}"),
                                    icon = if (key == null) PlezyIcons.LiveTv else null,
                                    height = 36.dp,
                                    textSize = 14.sp,
                                ) { ink, _ ->
                                    Text(
                                        "${entry.option.count}",
                                        style = stripText(11.sp).copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                                        color = ink.copy(alpha = 0.7f),
                                        maxLines = 1,
                                    )
                                }
                                if (entry.ruledBelow) {
                                    Box(Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(island.divider))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** How far the player's islands stand clear of the screen's edges (Monochrom's docked panels). */
private val STRIP_INSET = 12.dp
private val TILE_WIDTH = 132.dp
private val TILE_HEIGHT = 76.dp
private val TILE_CORNER = 14.dp
private val GROUPS_WIDTH = 320.dp
