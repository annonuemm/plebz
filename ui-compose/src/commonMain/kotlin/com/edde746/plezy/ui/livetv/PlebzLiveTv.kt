package com.edde746.plezy.ui.livetv

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Density
import com.edde746.plezy.ui.player.PlebzPlaneFront
import com.edde746.plezy.ui.player.LocalVideoPlaneSlot
import com.edde746.plezy.ui.image.reducedEffects
import com.edde746.plezy.ui.image.glideMillis
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.DisposableEffect
import com.edde746.plezy.ui.theme.PlebzIslandColors
import androidx.compose.foundation.border
import com.edde746.plezy.ui.theme.PLEBZ_ISLAND_CORNER
import com.edde746.plezy.ui.theme.plebzIsland
import com.edde746.plezy.ui.theme.PlebzIslandRow
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.navigation.PlaceTop
import com.edde746.plezy.ui.navigation.PlebzPageActions
import com.edde746.plezy.ui.navigation.PlebzPageAction
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.livetv.liveTvCountryHeading
import com.edde746.plezy.livetv.liveTvGroupCountrySplit
import com.edde746.plezy.livetv.liveTvGroupLabel
import com.edde746.plezy.livetv.liveTvWithoutRawMark
import com.edde746.plezy.presentation.livetv.LiveTvAction
import com.edde746.plezy.presentation.livetv.LiveTvGroupOption
import com.edde746.plezy.presentation.livetv.LiveTvTab
import com.edde746.plezy.presentation.livetv.LiveTvUiState
import com.edde746.plezy.presentation.navigation.TopLevelDestination
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ItemMenu
import com.edde746.plezy.ui.components.ItemMenuEntry
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.components.menuGestures
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.navigation.PlebzHidePlace
import com.edde746.plezy.ui.navigation.PlebzPlaceShown
import com.edde746.plezy.ui.navigation.PlebzRailEntry
import com.edde746.plezy.ui.navigation.PlebzRailSubmenu
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalPlezyColors

/*
 * Plebz: Live TV in Clean Material 3 Expressive TV arrangement.
 * - Top left carries only the `‹ Live-TV` place capsule (hidden while the groups island is open).
 * - Views (when >1 tab) and All channels / Favourites are Live TV's card in the navigation island ([PlebzRailSubmenu]);
 *   the commands (Search, Manage, Reorder, Reload) are glyph buttons at the page's top right ([PlebzPageActions]).
 * - When channels span multiple groups (IPTV M3U `group-title` / Xtream categories), pressing Left from the guide
 *   slides open [PlebzLiveTvGroupColumn], Monochrom's island on the left (header with the total, the group on show in
 *   the place fill with a check, outlined HD/4K tags, counts at the row's end);
 *   Left/Back again opens the main side rail, Right returns to the guide, and OK switches group.
 */

@Composable
internal fun PlebzLiveTvScaffold(
    ui: LiveTvUiState,
    groupsOpen: Boolean,
    hideCountryPrefix: Boolean,
    onSelectTab: (LiveTvTab) -> Unit,
    onAction: (LiveTvAction) -> Unit,
    onSelectGroup: (String?) -> Unit,
    onCloseGroups: () -> Unit,
    onLeaveGroupsToNav: () -> Unit,
    onRenameGroup: (String, String, Boolean) -> Unit = { _, _, _ -> },
    onRestoreGroupName: (String) -> Unit = {},
    onHideGroup: (String) -> Unit = {},
    onManageChannels: () -> Unit = {},
    actionsFocus: FocusRequester? = null,
    onActionsDown: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    PlebzPlaceShown(TopLevelDestination.LIVE_TV)
    PlebzHidePlace(groupsOpen)

    // Plebz: Live TV's card in the navigation island holds its views (when >1) and All channels / Favourites; its
    // commands (Search, Manage, Reload, …) stand at the page's top right (Monochrom, design audit 2026-12-17).
    val railEntries = remember(ui.tabs, ui.selectedTab, ui.actions) { plebzLiveTvCard(ui, onSelectTab, onAction) }
    PlebzRailSubmenu(TopLevelDestination.LIVE_TV, railEntries)
    // Plebz: the place names the group on show, as its column names it (the user's report 2026-12-17: it kept
    // "All channels").
    val groupDetail = remember(ui.groups, ui.selectedGroup, hideCountryPrefix) {
        ui.selectedGroup?.let { key ->
            buildPlebzGroupColumnEntries(ui.groups, hideCountryPrefix)
                .filterIsInstance<PlebzGroupColumnEntry.Group>()
                .firstOrNull { it.option.key == key }
                ?.let { splitGroupQualityTag(it.label).first }
        }
    }
    com.edde746.plezy.ui.navigation.PlebzPlaceDetail(TopLevelDestination.LIVE_TV, groupDetail)
    val pageActions = remember(ui.actions) {
        ui.actions.filter { it.action != LiveTvAction.FAVORITES_FILTER }.map { action ->
            PlebzPageAction(action.action.name.lowercase(), plebzLiveTvActionIcon(action.action), action.label) { onAction(action.action) }
        }
    }

    // Plebz: on the reduced tier (a box) the column lies over the guide instead of pushing it across: pushed, the guide
    // was laid out anew on every frame of the glide, some 0.3 s a frame on the box.
    val overlay = reducedEffects
    val groupColumn = @Composable {
        PlebzIslandColors {
            PlebzLiveTvGroupColumn(
                options = ui.groups,
                selectedGroup = ui.selectedGroup,
                open = groupsOpen,
                hideCountryPrefix = hideCountryPrefix,
                onSelect = { key ->
                    onSelectGroup(key)
                    onCloseGroups()
                },
                onClose = onCloseGroups,
                onLeaveToNav = onLeaveGroupsToNav,
                onRenameGroup = onRenameGroup,
                onRestoreGroupName = onRestoreGroupName,
                onHideGroup = onHideGroup,
                onManageChannels = onManageChannels,
                overlay = overlay,
            )
        }
    }
    Box(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize().testTag("plebz.liveTv.scaffold")) {
        // Plebz: an island, in the islands' colours (Light's under its dark ground).
        if (ui.hasGroups && !overlay) groupColumn()
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(top = LIVE_TV_CONTENT_TOP),
        ) {
            content()
        }
    }
    if (ui.hasGroups && overlay) groupColumn()
    if (!groupsOpen) {
        PlebzPageActions(
            pageActions,
            Modifier.align(Alignment.TopEnd).padding(end = LocalPlezyDimens.current.screenPadding, top = PlaceTop),
            focusRequester = actionsFocus,
            onDown = onActionsDown,
        )
    }
    }
}

/** Plebz: Live TV's card rows: its views where there are several, then All channels and Favourites where it filters. */
internal fun plebzLiveTvCard(ui: LiveTvUiState, onSelectTab: (LiveTvTab) -> Unit, onAction: (LiveTvAction) -> Unit): List<PlebzRailEntry> = buildList {
    if (ui.tabs.size > 1) {
        for (tab in ui.tabs) {
            add(PlebzRailEntry("liveTv:tab:${tab.tab.name}", tab.label, tab.tab == ui.selectedTab, group = T.plebzNav.views) { onSelectTab(tab.tab) })
        }
    }
    val favourites = ui.actions.firstOrNull { it.action == LiveTvAction.FAVORITES_FILTER }
    if (favourites != null) {
        val group = T.plebzNav.channels.takeIf { ui.tabs.size > 1 }
        add(
            PlebzRailEntry("liveTv:all", T.liveTv.allChannels, !favourites.active, group = group, icon = PlezyIcons.LiveTv) {
                if (favourites.active) onAction(LiveTvAction.FAVORITES_FILTER)
            },
        )
        add(
            PlebzRailEntry("liveTv:favorites", T.liveTv.favorites, favourites.active, group = group, icon = PlezyIcons.StarBorder) {
                if (!favourites.active) onAction(LiveTvAction.FAVORITES_FILTER)
            },
        )
    }
}

/** Plebz: a Live TV command's glyph on the page. */
internal fun plebzLiveTvActionIcon(action: LiveTvAction) = when (action) {
    LiveTvAction.SEARCH -> PlezyIcons.Search
    LiveTvAction.MANAGE_CHANNELS -> PlezyIcons.Tune
    LiveTvAction.FAVORITES_FILTER -> PlezyIcons.StarBorder
    LiveTvAction.REORDER_FAVORITES -> PlezyIcons.SwapVert
    LiveTvAction.PROCESS_RULES -> PlezyIcons.FlashOn
    LiveTvAction.REFRESH -> PlezyIcons.Refresh
}

/** One entry in the M3E group column: either a non-focusable country heading or a selectable group row. */
internal sealed interface PlebzGroupColumnEntry {
    data class Heading(val title: String) : PlebzGroupColumnEntry
    data class Group(val option: LiveTvGroupOption, val label: String, val ruledBelow: Boolean) : PlebzGroupColumnEntry
}

/**
 * Formats [options] for the group column, matching Plebz 2.x's `_groupColumnEntries`:
 * "All channels" first with a hairline divider below it, then country headings (`Deutschland`, `Österreich`, …) over
 * their groups without repeating the country prefix, and trailing `"RAW"` stripped whenever names stay distinct.
 */
internal fun buildPlebzGroupColumnEntries(
    options: List<LiveTvGroupOption>,
    hideCountryPrefix: Boolean,
): List<PlebzGroupColumnEntry> {
    val allOption = options.firstOrNull { it.key == null }
    val groups = options.filter { it.key != null }
    val splits = groups.map { option ->
        val raw = option.key ?: option.label
        val displayed = liveTvGroupLabel(raw, stripCountryPrefix = false)
        liveTvGroupCountrySplit(displayed)
    }
    val names = liveTvWithoutRawMark(splits.map { it.rest })
    return buildList {
        if (allOption != null) {
            add(PlebzGroupColumnEntry.Group(allOption, allOption.label, ruledBelow = groups.isNotEmpty()))
        }
        var currentCountry: String? = null
        groups.forEachIndexed { index, option ->
            val code = splits[index].country
            if (code != null && code != currentCountry) {
                add(PlebzGroupColumnEntry.Heading(liveTvCountryHeading(code)))
            }
            currentCountry = code ?: currentCountry
            val label = when {
                option.isRenamed -> option.label
                code != null -> names[index]
                hideCountryPrefix -> liveTvGroupLabel(option.label, stripCountryPrefix = true)
                else -> option.label
            }
            add(PlebzGroupColumnEntry.Group(option, label, ruledBelow = false))
        }
    }
}

/**
 * Splits trailing provider quality suffixes (`• HD`, `• FHD`, `• 4K`, `• UHD`) from a group label into a dedicated
 * compact micro-tag so rows read cleanly without repetitive `• HD` text clutter.
 */
internal fun splitGroupQualityTag(label: String): Pair<String, String?> {
    val match = QUALITY_SUFFIX_REGEX.find(label) ?: return label to null
    val base = label.substring(0, match.range.first).trim()
    if (base.isEmpty()) return label to null
    return base to match.groupValues[1].uppercase()
}

private val QUALITY_SUFFIX_REGEX = Regex("\\s*[•·]\\s*(4K|UHD|FHD|HD)\\s*$", RegexOption.IGNORE_CASE)

/** Where the group column stands at [shown]: shut, beyond the window's edge; it glides the last 24 dp in as it fades in. */
private fun Density.groupColumnAway(shown: Float, size: Size, rtl: Boolean): Float {
    val away = if (shown > 0f) GROUP_GLIDE.toPx() * (1f - shown) else size.width * 2
    return if (rtl) away else -away
}

/** Returns with the first frame that came in time after the ones under way, or after [CALM_FRAMES_MOST]. */
private suspend fun awaitCalmFrame() {
    var last = withFrameNanos { it }
    repeat(CALM_FRAMES_MOST) {
        val now = withFrameNanos { it }
        if (now - last < CALM_FRAME_NANOS) return
        last = now
    }
}

private const val CALM_FRAMES_MOST = 4

/** One and a half frames at 60 Hz. */
private const val CALM_FRAME_NANOS = 25_000_000L

@Composable
private fun PlebzLiveTvGroupColumn(
    options: List<LiveTvGroupOption>,
    selectedGroup: String?,
    open: Boolean,
    hideCountryPrefix: Boolean,
    onSelect: (String?) -> Unit,
    onClose: () -> Unit,
    onLeaveToNav: () -> Unit,
    onRenameGroup: (String, String, Boolean) -> Unit,
    onRestoreGroupName: (String) -> Unit,
    onHideGroup: (String) -> Unit,
    onManageChannels: () -> Unit,
    overlay: Boolean = false,
) {
    val colors = LocalPlezyColors.current
    val animatedWidth by animateDpAsState(
        targetValue = if (open && !overlay) GROUP_COLUMN_WIDTH else 0.dp,
        animationSpec = tween(durationMillis = 180),
        label = "plebzGroupColumnWidth",
    )
    // Plebz: laid over the guide, it stays composed while shut and only glides in (drawn, never laid out again). The
    // glide starts once the frames that move the cursor or fill the guide with another group are through: started with
    // them, those frames ate a third of it on the box (audit 2026-12-23).
    val shown = remember { Animatable(if (open) 1f else 0f) }
    val glide = glideMillis(180)
    LaunchedEffect(open) {
        val target = if (open) 1f else 0f
        if (shown.value == target) return@LaunchedEffect
        awaitCalmFrame()
        shown.animateTo(target, tween(glide))
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // The guide's preview picture punches through what is drawn before it, this column too: the video plane draws the
    // column once more over the picture, which plays on under it ([VideoPlaneSlot.front]).
    val planeSlot = LocalVideoPlaneSlot.current.takeIf { overlay }
    val columnLayer = rememberGraphicsLayer()
    val frontLayer = rememberGraphicsLayer()
    val front = remember(rtl) { PlebzPlaneFront(columnLayer, frontLayer) { size -> groupColumnAway(shown.value, size, rtl) to shown.value } }
    if (planeSlot != null) {
        DisposableEffect(planeSlot, front) {
            planeSlot.front = front
            onDispose { if (planeSlot.front === front) planeSlot.front = null }
        }
    }
    // Read as the cursor moves, not while composing: the rows stay as they are when the column opens or shuts.
    val openNow by rememberUpdatedState(open)
    val entries = remember(options, hideCountryPrefix) {
        buildPlebzGroupColumnEntries(options, hideCountryPrefix)
    }
    val totalCount = remember(options) {
        options.firstOrNull { it.key == null }?.count ?: options.sumOf { it.count }
    }
    val selectableIndices = remember(entries) {
        entries.mapIndexedNotNull { index, entry -> index.takeIf { entry is PlebzGroupColumnEntry.Group } }
    }
    val requesters = remember(selectableIndices.size) { List(selectableIndices.size) { FocusRequester() } }
    val listState = rememberLazyListState()
    var focusedSelectableIndex by remember { mutableStateOf(0) }
    var menuGroup by remember { mutableStateOf<PlebzGroupColumnEntry.Group?>(null) }

    LaunchedEffect(open, selectedGroup, entries) {
        if (!open || selectableIndices.isEmpty()) return@LaunchedEffect
        val targetSelectable = selectableIndices.indexOfFirst { idx ->
            (entries[idx] as? PlebzGroupColumnEntry.Group)?.option?.key == selectedGroup
        }.coerceAtLeast(0)
        focusedSelectableIndex = targetSelectable
        val targetEntryIndex = selectableIndices[targetSelectable]
        listState.scrollToItem((targetEntryIndex - 2).coerceAtLeast(0))
        withFrameNanos { }
        withFrameNanos { }
        runCatching { requesters[targetSelectable].requestFocus() }
    }

    if (!overlay && animatedWidth <= 0.dp && !open) return

    // Plebz: Back as the guide takes it: the system's back (Android 13 on: a remote's release arrives as it, before its
    // key-up) and else the key's release, one press acting once ([LocalBackPress]). Taken on the key's press, as before,
    // the release that followed went on to the navigation's own Back, which then left Live TV for Home.
    val backPress = com.edde746.plezy.ui.components.LocalBackPress.current
    val leaveToNav by androidx.compose.runtime.rememberUpdatedState(onLeaveToNav)
    if (open) com.edde746.plezy.ui.components.SystemBackHandler { leaveToNav() }

    val islandShape = RoundedCornerShape(GROUP_ISLAND_CORNER)

    Box(
        Modifier
            .width(if (overlay) GROUP_COLUMN_WIDTH else animatedWidth)
            .fillMaxHeight()
            .then(
                if (overlay) {
                    Modifier
                        .onPlaced { front.coordinates = it }
                        .graphicsLayer {
                            translationX = groupColumnAway(shown.value, size, rtl)
                            alpha = shown.value
                        }
                        .drawWithContent {
                            columnLayer.record { this@drawWithContent.drawContent() }
                            drawLayer(columnLayer)
                        }
                } else {
                    Modifier.clipToBounds()
                },
            )
            .testTag("plebz.liveTv.groupColumn"),
    ) {
        Column(
            Modifier
                .requiredWidth(GROUP_COLUMN_WIDTH)
                .fillMaxHeight()
                .padding(start = GROUP_ISLAND_INSET, top = GROUP_ISLAND_INSET, bottom = GROUP_ISLAND_INSET)
                .plebzIsland(colors, islandShape)
                .focusProperties { canFocus = openNow }
                .focusGroup()
                .onPreviewKeyEvent { event ->
                    if (open && (event.key == Key.Back || event.key == Key.Escape)) return@onPreviewKeyEvent backPress.handle(event) { leaveToNav() }
                    if (!open || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> {
                            onLeaveToNav()
                            true
                        }
                        Key.DirectionRight -> {
                            onClose()
                            true
                        }
                        Key.DirectionDown -> {
                            val next = (focusedSelectableIndex + 1).coerceAtMost(selectableIndices.lastIndex)
                            if (next != focusedSelectableIndex && next in requesters.indices) {
                                focusedSelectableIndex = next
                                runCatching { requesters[next].requestFocus() }
                            }
                            true
                        }
                        Key.DirectionUp -> {
                            val prev = (focusedSelectableIndex - 1).coerceAtLeast(0)
                            if (prev != focusedSelectableIndex && prev in requesters.indices) {
                                focusedSelectableIndex = prev
                                runCatching { requesters[prev].requestFocus() }
                            }
                            true
                        }
                        else -> false
                    }
                }
                .layoutProbe("liveTv.groups", reportsFocus = false),
        ) {
            // Fixed header so the top of the drawer never clips against the display edge.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    T.liveTv.channelGroups,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.1).sp,
                    ),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (totalCount > 0) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(colors.track)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            totalCount.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = colors.textMuted,
                            maxLines = 1,
                        )
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(
                    entries,
                    key = { index, entry ->
                        when (entry) {
                            is PlebzGroupColumnEntry.Heading -> "heading:${entry.title}:$index"
                            is PlebzGroupColumnEntry.Group -> "group:${entry.option.key ?: "__all__"}"
                        }
                    },
                ) { index, entry ->
                    when (entry) {
                        is PlebzGroupColumnEntry.Heading -> {
                            Text(
                                entry.title,
                                Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 4.dp),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.6.sp,
                                ),
                                color = colors.text.copy(alpha = 0.44f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        is PlebzGroupColumnEntry.Group -> {
                            val selectableIndex = selectableIndices.indexOf(index)
                            val requester = requesters.getOrNull(selectableIndex)
                            val isAll = entry.option.key == null
                            val selected = entry.option.key == selectedGroup
                            // Plebz: the provider's "• HD" suffix is left out, without a tag (the user's call 2026-12-17:
                            // every channel is HD, the tag said nothing).
                            val displayLabel = remember(entry.label, isAll) {
                                if (isAll) entry.label else splitGroupQualityTag(entry.label).first
                            }
                            val groupKey = entry.option.key
                            val openGroupMenu = if (groupKey != null) ({ menuGroup = entry }) else null
                            Column(Modifier.fillMaxWidth()) {
                                // Plebz: Monochrom's island row: the group on show in the place fill with a check.
                                PlebzIslandRow(
                                    displayLabel,
                                    selected,
                                    onClick = { onSelect(groupKey) },
                                    onLongClick = openGroupMenu,
                                    onLongClickLabel = if (groupKey != null) T.liveTv.manageChannels else null,
                                    icon = if (isAll) PlezyIcons.LiveTv else null,
                                    height = GROUP_ROW_HEIGHT,
                                    modifier = Modifier
                                        .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
                                        .focusProperties { canFocus = openNow }
                                        .then(if (openGroupMenu != null) Modifier.menuGestures(openGroupMenu) else Modifier)
                                        .onFocusChanged {
                                            if (it.isFocused && selectableIndex >= 0) {
                                                focusedSelectableIndex = selectableIndex
                                            }
                                        }
                                        .layoutProbe("liveTv.group.${groupKey ?: "all"}"),
                                ) { ink, _ ->
                                    Text(
                                        entry.option.count.toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                                        color = ink.copy(alpha = 0.7f),
                                        maxLines = 1,
                                    )
                                }
                                if (entry.ruledBelow) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                            .height(1.dp)
                                            .background(colors.divider),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val activeMenu = menuGroup
    val activeMenuKey = activeMenu?.option?.key
    ItemMenu(
        expanded = activeMenuKey != null,
        onDismiss = { menuGroup = null },
        entries = if (activeMenuKey != null) {
            listOfNotNull(
                ItemMenuEntry(T.liveTv.renameGroup, icon = PlezyIcons.Edit) {
                    menuGroup = null
                    onRenameGroup(activeMenuKey, activeMenu.label, activeMenu.option.isRenamed)
                },
                if (activeMenu.option.isRenamed) {
                    ItemMenuEntry(T.liveTv.restoreOriginalName, icon = PlezyIcons.Refresh) {
                        menuGroup = null
                        onRestoreGroupName(activeMenuKey)
                    }
                } else {
                    null
                },
                ItemMenuEntry(T.liveTv.hideGroup, icon = PlezyIcons.VisibilityOff) {
                    menuGroup = null
                    onHideGroup(activeMenuKey)
                },
                ItemMenuEntry(T.liveTv.manageChannels, icon = PlezyIcons.Tune) {
                    menuGroup = null
                    onManageChannels()
                },
            )
        } else {
            emptyList()
        },
        probe = "liveTv.groupMenu",
        title = activeMenu?.label,
        contentTitle = true,
    )
}

private val GROUP_COLUMN_WIDTH = 248.dp

/** Plebz: how far the column laid over the guide glides as it fades in (as the TV island). */
private val GROUP_GLIDE = 24.dp
private val GROUP_ISLAND_CORNER = PLEBZ_ISLAND_CORNER
private val GROUP_ROW_HEIGHT = 32.dp
private val GROUP_ISLAND_INSET = 12.dp
private val GROUP_ROW_CORNER = 13.dp
private val LIVE_TV_CONTENT_TOP = 38.dp
