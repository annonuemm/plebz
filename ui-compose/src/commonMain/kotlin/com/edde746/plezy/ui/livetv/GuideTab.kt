package com.edde746.plezy.ui.livetv


import com.edde746.plezy.ui.components.PlebzLoader // Plebz: its loader in place of Material's spinners
import com.edde746.plezy.ui.theme.LocalPlebzSignalAccent
import com.edde746.plezy.ui.player.plebzPreviewBox
import com.edde746.plezy.ui.components.ArtworkPlaceholder
import com.edde746.plezy.presentation.browse.PlaceholderKind
import androidx.compose.animation.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.unit.sp
import com.edde746.plezy.format.clockTime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.input.InputKey
import com.edde746.plezy.livetv.LiveTvChannel
import com.edde746.plezy.livetv.LiveTvProgram
import com.edde746.plezy.livetv.scopeKey
import com.edde746.plezy.model.FormFactor
import com.edde746.plezy.presentation.livetv.guide.GuideCellTone
import com.edde746.plezy.presentation.livetv.guide.GuideChannelPlace
import com.edde746.plezy.presentation.livetv.guide.GuideColumn
import com.edde746.plezy.presentation.livetv.guide.GuideHorizontalScroll
import com.edde746.plezy.presentation.livetv.guide.GuideLayout
import com.edde746.plezy.presentation.livetv.guide.GuideMenu
import com.edde746.plezy.presentation.livetv.guide.GuideProgramCell
import com.edde746.plezy.presentation.livetv.guide.GuideRow
import com.edde746.plezy.presentation.livetv.guide.GuideStore
import com.edde746.plezy.presentation.livetv.guide.GuideTiming
import com.edde746.plezy.presentation.livetv.guide.GuideTimeMark
import com.edde746.plezy.presentation.livetv.guide.GuideTimeNavItem
import com.edde746.plezy.presentation.livetv.guide.GuideUiState
import com.edde746.plezy.presentation.livetv.guide.GuideZone
import com.edde746.plezy.presentation.livetv.guide.guideBlockTextInset
import com.edde746.plezy.presentation.livetv.guide.guideBlockVisible
import com.edde746.plezy.presentation.livetv.guide.guideProgramScrollOffset
import com.edde746.plezy.presentation.livetv.guide.guideRowScrollOffset
import com.edde746.plezy.presentation.livetv.guide.guideScrollToNowOffset
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.adaptive.LocalWindowLayout
import com.edde746.plezy.ui.adaptive.WidthClass
import com.edde746.plezy.ui.components.ErrorState
import com.edde746.plezy.ui.components.LoadingState
import com.edde746.plezy.ui.components.LocalBackPress
import com.edde746.plezy.ui.components.PlezyChip
import com.edde746.plezy.ui.components.ItemMenu
import com.edde746.plezy.ui.components.ItemMenuEntry
import com.edde746.plezy.ui.components.PlezyIconButton
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.components.SystemBackHandler
import com.edde746.plezy.ui.components.isContextMenuKey
import com.edde746.plezy.ui.components.menuGestures
import dev.edde746.focus.overlayOpener
import com.edde746.plezy.ui.icons.PlebzGlyphs
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.image.LogoRecolour
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.image.effectMillis
import com.edde746.plezy.ui.player.toInputKey
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.plebzIsland
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.theme.PlezyColors
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * How the guide is laid out, by the window: for a remote ([TV], the focused airing's details over the channels); for
 * touch or a pointer on tablets and the desktop ([WIDE]); for a phone's narrow window ([PHONE]: the channel column its
 * logos alone). [channelWidth] is the channel column's width. The time axis is [GuideLayout]'s on every form, a dp a
 * point: half an hour holds a title of a few words on a phone too.
 */
private enum class GuideForm(val channelWidth: Dp) {
    TV(176.dp),
    WIDE(176.dp),
    PHONE(64.dp),
}

/**
 * The Guide tab: the time choices (◀, the day chip with the window's start time, ▶) unless the screen's header row holds
 * them ([timeChoicesBeside]), on TV the focused airing's details, then the time ruler over the channels, each a row of
 * its airings laid out on the window's time, the one on air a step lighter. A line at now runs through the ruler, behind
 * its times, and over the rows' airings, unbroken from row to row. The guide is one focus target:
 * its D-pad focus lives in [GuideStore], which takes the keys (Select held, the context-menu key and Back included) and
 * says what is drawn focused (the focus fill); taps, long presses and secondary clicks go to its pointer methods. The
 * airings scroll sideways under the ruler (a drag, Shift with the wheel, a trackpad's sideways swipe), the rows up and
 * down beside their channels. Only the airings near the view are composed ([guideBlockVisible]), and the D-pad's target.
 * Harness names `guide`, `guide.earlier`, `guide.day`, `guide.later`, `guide.dayMenu.<i>`, `guide.slotMenu.<i>`,
 * `guide.details`, `guide.grid`, `guide.row.<i>`, `guide.channel.<i>`, `guide.error` (the airings couldn't load: the
 * message with Retry in the guide's place).
 *
 * @param logo a channel's logo; null without one (its name shows).
 * @param thumb an airing's picture for the details; null without one (its channel's logo shows).
 * @param timeChoicesBeside where the header row holds the time choices ([GuideTimeChoices]) between the tab chips and the
 *   actions: Left from ◀ and Right from ▶ leave the guide to them (`left` true for the chips); null where the guide
 *   shows them in a row of its own above the channels.
 */
@Composable
internal fun GuideTab(
    guide: GuideStore,
    logo: (LiveTvChannel) -> Artwork?,
    thumb: (LiveTvProgram) -> Artwork?,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() },
    timeChoicesBeside: ((left: Boolean) -> Unit)? = null,
    // Plebz: TV arrangement look (OckerGuidePanel details band, ruler-embedded time pill + accent now pill, logo-first channel cells).
    plebzTv: Boolean = false,
    brightenDarkLogos: Boolean = false,
    showChannelNames: Boolean = false,
    use24HourClock: Boolean = true,
    // Plebz: optional channel edit hooks (rename / restore / hide) appended to the channel context menu.
    isChannelRenamed: (LiveTvChannel) -> Boolean = { false },
    onRenameChannel: ((LiveTvChannel) -> Unit)? = null,
    onRestoreChannelName: ((LiveTvChannel) -> Unit)? = null,
    onHideChannel: ((LiveTvChannel) -> Unit)? = null,
    // Plebz: a channel can be moved from its menu, among all shown (the favourites) or within its group; null: not at all.
    movesAcrossGroups: Boolean? = null,
    // Plebz: a phone's or a tablet's preview band over the guide, given what a channel (its scope key) airs now.
    band: (@Composable (airing: (String) -> LiveTvProgram?) -> Unit)? = null,
    // Plebz: what stands at the end of the time choices' row (a phone's group chip, in reach of the thumb).
    timeTrailing: (@Composable () -> Unit)? = null,
) {
    val state = guide.state.collectAsState()
    // The store asks for the platform's focus (a search jump, a closed menu, the first load): taken in keyboard or D-pad
    // mode only. Remembered while the spinner shows, so a request the first load answers still reaches the grid.
    var handledRequest by rememberSaveable { mutableIntStateOf(state.value.focusRequest) }
    // Each part reads the state it shows (derivedStateOf): a D-pad move recomposes what it changed, not the guide.
    val showsFullSpinner by remember(state) { derivedStateOf { state.value.showsFullSpinner } }
    if (showsFullSpinner) {
        LoadingState(modifier)
        return
    }
    val errorText by remember(state) { derivedStateOf { state.value.errorText } }
    errorText?.let {
        // The time choices stay, so another window can be picked from the error.
        Column(modifier.fillMaxSize()) {
            if (timeChoicesBeside == null) {
                TimeChoices(state, guide, Modifier.fillMaxWidth().padding(start = LocalPlezyDimens.current.screenPadding, end = LocalPlezyDimens.current.screenPadding, bottom = 8.dp))
            }
            ErrorState(it, Modifier.weight(1f).focusRequester(focusRequester).layoutProbe("guide.error"), onRetry = guide::retry)
        }
        return
    }
    val layout = LocalWindowLayout.current
    val form = when {
        layout.formFactor == FormFactor.TV -> GuideForm.TV
        layout.widthClass == WidthClass.COMPACT -> GuideForm.PHONE
        else -> GuideForm.WIDE
    }
    val inputMode = LocalInputModeManager.current
    val backPress = LocalBackPress.current
    val downKeys = remember { HashMap<Key, InputKey>() }
    val back: () -> Unit = {
        guide.onKeyDown(InputKey.BACK)
        guide.onKeyUp(InputKey.BACK)
    }
    val focusRequest by remember(state) { derivedStateOf { state.value.focusRequest } }
    LaunchedEffect(focusRequest) {
        if (focusRequest == handledRequest) return@LaunchedEffect
        handledRequest = focusRequest
        if (inputMode.inputMode != InputMode.Touch) focusRequester.requestFocus()
    }
    // Android 13's predictive back reaches the newest back handler before the key's release.
    val backEnabled by remember(state) { derivedStateOf { state.value.hasFocus && state.value.menu == null } }
    SystemBackHandler(enabled = backEnabled) { back() }

    fun onKey(event: KeyEvent): Boolean {
        if (timeChoicesBeside != null && event.type == KeyEventType.KeyDown && leavesTimeChoices(event.key, state.value, timeChoicesBeside)) return true
        val key = when (event.type) {
            KeyEventType.KeyDown -> event.guideKey()
            KeyEventType.KeyUp -> downKeys.remove(event.key) ?: event.guideKey()
            else -> null
        } ?: return false
        if (key == InputKey.BACK || key == InputKey.ESCAPE) return backPress.handle(event, back)
        return when (event.type) {
            KeyEventType.KeyDown -> guide.onKeyDown(key, repeat = downKeys.put(event.key, key) != null)
            else -> guide.onKeyUp(key)
        }
    }

    val scroll = remember { GuideScrollState() }
    val list = rememberLazyListState()
    // Plebz: the list from its top as the cursor goes to the first channel; not when a later move took the cursor on.
    var handledTop by rememberSaveable { mutableIntStateOf(state.value.topRequest) }
    val topRequest by remember(state) { derivedStateOf { state.value.topRequest } }
    LaunchedEffect(topRequest) {
        if (topRequest == handledTop) return@LaunchedEffect
        handledTop = topRequest
        if (state.value.focus.channelIndex == 0) list.scrollToItem(0)
    }
    Box(
        modifier
            .fillMaxSize()
            .layoutProbe("guide")
            .focusRequester(focusRequester)
            .onFocusChanged {
                // A key held as focus left (Select held to open a channel's menu) is let go elsewhere: its next press
                // here is a new one, not a repeat.
                if (!it.isFocused) downKeys.clear()
                guide.setFocused(it.isFocused)
            }
            .onKeyEvent(::onKey)
            .overlayOpener()
            .focusable(),
    ) {
        Column(Modifier.fillMaxSize()) {
            band?.invoke { key -> state.value.rows.firstNotNullOfOrNull { row -> (row as? GuideRow.Channel)?.takeIf { it.channel.scopeKey == key }?.airing } }
            if (timeChoicesBeside == null && !plebzTv) {
                TimeChoices(state, guide, Modifier.fillMaxWidth().padding(start = LocalPlezyDimens.current.screenPadding, end = LocalPlezyDimens.current.screenPadding, bottom = 8.dp), timeTrailing)
            }
            if (form == GuideForm.TV) {
                if (plebzTv) {
                    PlebzGuideDetails(state, scroll, thumb, use24HourClock)
                } else {
                    Details(state, scroll, logo, thumb)
                }
            }
            GuideGrid(
                state = state,
                guide = guide,
                form = form,
                scroll = scroll,
                list = list,
                logo = logo,
                plebzTv = plebzTv,
                brightenDarkLogos = brightenDarkLogos,
                showChannelNames = showChannelNames,
                use24HourClock = use24HourClock,
                isChannelRenamed = isChannelRenamed,
                onRenameChannel = onRenameChannel,
                onRestoreChannelName = onRestoreChannelName,
                onHideChannel = onHideChannel,
                movesAcrossGroups = movesAcrossGroups,
                modifier = Modifier.weight(1f),
            )
        }
        val moving by remember(state) { derivedStateOf { state.value.lifted != null } }
        // Over the details' foot, not over the rows: the channel on the move can be any of them.
        if (moving) {
            Box(Modifier.align(Alignment.TopEnd).height(PLEBZ_DETAILS_TOP + PLEBZ_DETAILS_HEIGHT).padding(end = LocalPlezyDimens.current.screenPadding), contentAlignment = Alignment.BottomEnd) {
                MoveHint(Modifier)
            }
        }
        val reloading by remember(state) { derivedStateOf { state.value.showsReloadOverlay } }
        if (reloading) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = GuideLayout.RELOAD_SCRIM_ALPHA.toFloat())), contentAlignment = Alignment.Center) {
                PlebzLoader(Modifier.size(GuideLayout.RELOAD_SPINNER_SIZE.dp))
            }
        }
    }
}

/** The key the guide takes [this] as: the context-menu key and Shift+F10 are its Menu. */
private fun KeyEvent.guideKey(): InputKey? =
    if (isContextMenuKey || (key == Key.F10 && isShiftPressed)) InputKey.MENU else toInputKey()

/**
 * Left from ◀ or Right from ▶ while the header row holds the time choices: focus leaves the guide for the tab chips
 * ([leave] `true`) or the actions ([leave] `false`); true when it did.
 */
private fun leavesTimeChoices(key: Key, state: GuideUiState, leave: (left: Boolean) -> Unit): Boolean {
    if (!state.hasFocus || state.focus.zone != GuideZone.TIME_NAV) return false
    val left = when {
        key == Key.DirectionLeft && state.focus.timeNavItem == GuideTimeNavItem.EARLIER -> true
        key == Key.DirectionRight && state.focus.timeNavItem == GuideTimeNavItem.LATER -> false
        else -> return false
    }
    leave(left)
    return true
}

/**
 * The airings' sideways scroll in [GuideLayout] points, 0…[max] over a [viewport] as many points wide; [pxPerPoint] px
 * a point (a dp). The ruler, the airings and the now line read it while laying out and drawing.
 */
@Stable
private class GuideScrollState {
    var offset by mutableFloatStateOf(0f)
    var max by mutableFloatStateOf(0f)
    var viewport by mutableFloatStateOf(0f)
    var pxPerPoint = 1f

    val scrollable = ScrollableState { delta ->
        val before = offset
        offset = (offset + delta / pxPerPoint).coerceIn(0f, max)
        (offset - before) * pxPerPoint
    }
}

/** What the time choices show: the rest of the guide's state leaves them alone. */
private data class TimeChoicesUi(val dayLabel: String, val timeLabel: String?, val menu: GuideMenu?, val focused: GuideTimeNavItem?)

/** [guide]'s time choices for the screen's header row ([GuideTab]'s `timeChoicesBeside`). */
@Composable
internal fun GuideTimeChoices(guide: GuideStore, modifier: Modifier = Modifier) {
    TimeChoices(guide.state.collectAsState(), guide, modifier)
}

/**
 * Plebz: compact bare time-navigation cluster (`‹  Jetzt ⌄  ›`) for the TV arrangement's single-line header,
 * aligned on the place capsule's 28 dp band with Glas focus capsules.
 */
@Composable
internal fun PlebzGuideTimeChoices(guide: GuideStore, modifier: Modifier = Modifier) {
    val state = guide.state.collectAsState()
    val ui by remember(state) {
        derivedStateOf {
            val s = state.value
            TimeChoicesUi(s.dayLabel, s.timeLabel, s.menu, GuideTimeNavItem.entries.firstOrNull(s::isFocused))
        }
    }
    val unfocusable = Modifier.focusProperties { canFocus = false }
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlebzTimeShiftGlyph(
            icon = PlebzGlyphs.ChevronLeft,
            label = "−" + T.liveTv.durationHours(n = GuideLayout.SHIFT_HOURS.toString()),
            drawnFocused = ui.focused == GuideTimeNavItem.EARLIER,
            onClick = { guide.selectTimeNav(GuideTimeNavItem.EARLIER) },
            modifier = unfocusable.layoutProbe("guide.earlier", reportsFocus = false),
        )
        Box {
            PlezySurface(
                onClick = { guide.selectTimeNav(GuideTimeNavItem.DAY) },
                modifier = unfocusable
                    .height(28.dp)
                    .layoutProbe("guide.day", reportsFocus = false),
                shape = CircleShape,
                color = Color.Transparent,
                contentColor = PlezyColors.Text.copy(alpha = 0.88f),
                drawnFocused = ui.focused == GuideTimeNavItem.DAY,
                contentAlignment = Alignment.Center,
                grows = false,
            ) {
                Row(
                    Modifier.padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        ui.dayLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        softWrap = false,
                    )
                    Icon(PlebzGlyphs.ChevronDown, contentDescription = null, Modifier.size(12.dp))
                }
            }
            DayMenu(ui.menu, guide)
        }
        PlebzTimeShiftGlyph(
            icon = PlebzGlyphs.ChevronRight,
            label = "+" + T.liveTv.durationHours(n = GuideLayout.SHIFT_HOURS.toString()),
            drawnFocused = ui.focused == GuideTimeNavItem.LATER,
            onClick = { guide.selectTimeNav(GuideTimeNavItem.LATER) },
            modifier = unfocusable.layoutProbe("guide.later", reportsFocus = false),
        )
        ui.timeLabel?.let {
            Text(
                it,
                Modifier.padding(start = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                color = PlezyColors.TextMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PlebzTimeShiftGlyph(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    drawnFocused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    PlezySurface(
        onClick = onClick,
        modifier = modifier
            .size(28.dp)
            .semantics { contentDescription = label },
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = PlezyColors.Text.copy(alpha = 0.82f),
        drawnFocused = drawnFocused,
        contentAlignment = Alignment.Center,
        grows = false,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(14.dp))
    }
}

/**
 * The choices row for the store's time navigation: ◀ (two hours back), the day chip (the day picker) with the
 * window's start time beside it, ▶ (two hours on). They never take the platform's focus (the guide holds it): the
 * store's D-pad focus fills them.
 */
@Composable
private fun TimeChoices(state: State<GuideUiState>, guide: GuideStore, modifier: Modifier, trailing: (@Composable () -> Unit)? = null) {
    val ui by remember(state) {
        derivedStateOf {
            val s = state.value
            TimeChoicesUi(s.dayLabel, s.timeLabel, s.menu, GuideTimeNavItem.entries.firstOrNull(s::isFocused))
        }
    }
    val unfocusable = Modifier.focusProperties { canFocus = false }
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShiftButton(ui.focused, guide, GuideTimeNavItem.EARLIER, PlezyIcons.ChevronLeft, "−", unfocusable.layoutProbe("guide.earlier", reportsFocus = false))
        Box {
            PlezyChip(
                ui.dayLabel,
                selected = false,
                drawnFocused = ui.focused == GuideTimeNavItem.DAY,
                onClick = { guide.selectTimeNav(GuideTimeNavItem.DAY) },
                modifier = unfocusable.layoutProbe("guide.day", reportsFocus = false),
                dropdown = true,
            )
            DayMenu(ui.menu, guide)
        }
        ShiftButton(ui.focused, guide, GuideTimeNavItem.LATER, PlezyIcons.ChevronRight, "+", unfocusable.layoutProbe("guide.later", reportsFocus = false))
        ui.timeLabel?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = PlezyColors.TextMuted, maxLines = 1) }
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            trailing()
        }
    }
}

/** ◀ or ▶ as a round button of a chip's height, filled while the store's focus is on it. */
@Composable
private fun ShiftButton(focused: GuideTimeNavItem?, guide: GuideStore, item: GuideTimeNavItem, icon: androidx.compose.ui.graphics.vector.ImageVector, sign: String, modifier: Modifier) {
    PlezyIconButton(
        icon,
        sign + T.liveTv.durationHours(n = GuideLayout.SHIFT_HOURS.toString()),
        { guide.selectTimeNav(item) },
        modifier,
        drawnFocused = focused == item,
        size = LocalPlezyDimens.current.chipHeight,
        focusInset = true,
    )
}

/**
 * The day picker: "Now" and the days, then the picked day's time slots under a back entry; the store turns its pages.
 * Harness names `guide.dayMenu.<i>`, `guide.dayMenu.back`, `guide.dayMenu.slot.<i>`.
 */
@Composable
private fun DayMenu(menu: GuideMenu?, guide: GuideStore) {
    val entries = when (menu) {
        // A day applies at once and opens its slots in the menu's place.
        is GuideMenu.Days -> menu.choices.map { choice ->
            ItemMenuEntry(choice.label, selected = choice.selected, keepsOpen = choice.epochDay != null) { guide.pickDay(choice) }
        }
        is GuideMenu.Slots -> listOf(ItemMenuEntry(menu.header, probe = "back", icon = PlezyIcons.ChevronLeft, keepsOpen = true, onClick = guide::backToDays)) +
            menu.slots.mapIndexed { index, slot -> ItemMenuEntry(slot.label, probe = "slot.$index") { guide.pickSlot(slot) } }
        null -> emptyList()
    }
    ItemMenu(menu != null, onDismiss = guide::dismissMenu, entries = entries, probe = "guide.dayMenu", title = (menu as? GuideMenu.Slots)?.header)
}

/**
 * The airing the store's D-pad focus is on; else, with focus on a channel or the time choices, the focused channel's
 * airing in view ([viewStart] to [viewEnd] across the grid): the one on air when it is in view, else the first. The
 * channel alone without one in view. It stays on the last one while focus is elsewhere on the screen.
 */
private fun GuideUiState.shown(viewStart: Float, viewEnd: Float): Pair<GuideRow.Channel, GuideProgramCell?>? {
    val row = rows.firstOrNull { it is GuideRow.Channel && it.channelIndex == focus.channelIndex } as? GuideRow.Channel ?: return null
    if (focus.zone == GuideZone.GRID && focus.column == GuideColumn.PROGRAM) return row to row.programs.firstOrNull { it.program == focus.program }
    // Before the grid's first layout every airing counts as in view.
    val inView = if (viewEnd > viewStart) row.programs.filter { it.left + it.width > viewStart && it.left < viewEnd } else row.programs
    return row to (inView.firstOrNull { it.timing == GuideTiming.AIRING } ?: inView.firstOrNull())
}

/**
 * The shown airing's details beside its picture (TV): its time and channel, the title with its recording dot and NEW
 * pill, the episode line, [SYNOPSIS_LINES] of summary. As tall as those lines at the app's text size, whichever airing
 * they show; [scroll] says which airings are in view.
 */
@Composable
private fun Details(state: State<GuideUiState>, scroll: GuideScrollState, logo: (LiveTvChannel) -> Artwork?, thumb: (LiveTvProgram) -> Artwork?) {
    val type = MaterialTheme.typography
    val height = with(LocalDensity.current) {
        type.labelLarge.lineHeight.toDp() + type.titleLarge.lineHeight.toDp() + type.bodyMedium.lineHeight.toDp() * (1 + SYNOPSIS_LINES) + DETAILS_LINE_GAP * 3
    }
    // Read while scrolling: only a change of airing recomposes the details.
    val shown by remember(state) { derivedStateOf { state.value.shown(scroll.offset, scroll.offset + scroll.viewport) } }
    val colors = LocalPlezyColors.current
    val shape = MaterialTheme.shapes.medium
    Row(
        Modifier.fillMaxWidth().height(height).padding(horizontal = LocalPlezyDimens.current.screenPadding).layoutProbe("guide.details", reportsFocus = false),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val (row, cell) = shown ?: return@Row
        val picture = cell?.program?.let(thumb)
        RemoteImage(
            picture ?: logo(row.channel),
            contentDescription = null,
            modifier = Modifier
                .fillMaxHeight()
                .aspectRatio(16f / 9f)
                .clip(shape),
            contentScale = if (picture != null) ContentScale.Crop else ContentScale.Fit,
            blank = PlezyColors.SurfaceHigh,
            error = { ArtworkPlaceholder(PlaceholderKind.CHANNEL) },
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DETAILS_LINE_GAP)) {
            val muted = PlezyColors.TextMuted
            val headline = listOfNotNull(cell?.timeText, row.channel.displayName).joinToString(" · ")
            Text(headline, style = type.labelLarge, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cell?.isRecordingScheduled == true) RecordingDot()
                if (cell?.isReminded == true) ReminderBell(muted, 18.dp)
                Text(cell?.title ?: row.channel.displayName, Modifier.weight(1f, fill = false), style = type.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (cell?.isPremiere == true) StatusPill(T.liveTv.premiereBadge, MaterialTheme.colorScheme.primary)
            }
            if (cell == null) {
                Text(T.liveTv.noPrograms, style = type.bodyMedium, color = muted)
                return@Column
            }
            cell.subtitle?.let { Text(it, style = type.bodyMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            cell.program.summary?.let { Text(it, style = type.bodyMedium, maxLines = SYNOPSIS_LINES, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/**
 * Plebz: Live-TV hero details band ported from Plebz 2.x's `OckerGuidePanel` — 16:9 dark preview/art box on the left,
 * uppercase `SOURCE · CHANNEL` eyebrow, large bold title, single schedule line (`HH:mm – HH:mm · X Min`, progress bar +
 * remaining minutes while airing, `Danach HH:mm · next`), and 2-line summary.
 */
@Composable
private fun PlebzGuideDetails(
    state: State<GuideUiState>,
    scroll: GuideScrollState,
    thumb: (LiveTvProgram) -> Artwork?,
    use24HourClock: Boolean,
) {
    val shown by remember(state) { derivedStateOf { state.value.shown(scroll.offset, scroll.offset + scroll.viewport) } }
    val nowSeconds by remember(state) { derivedStateOf { state.value.now } }
    val colors = LocalPlezyColors.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            // Plebz 2.x's measures (1920 x 1080 frame, halved): 30 under the header, 280 tall, 62 to the text.
            .padding(start = LocalPlezyDimens.current.screenPadding, end = LocalPlezyDimens.current.screenPadding, top = PLEBZ_DETAILS_TOP, bottom = 8.dp)
            .height(PLEBZ_DETAILS_HEIGHT)
            .layoutProbe("guide.details", reportsFocus = false),
        horizontalArrangement = Arrangement.spacedBy(31.dp),
        verticalAlignment = Alignment.Top,
    ) {
        val (row, cell) = shown ?: return@Row
        val picture = cell?.program?.let(thumb)
        Box(
            Modifier
                .fillMaxHeight()
                .aspectRatio(16f / 9f)
                // Plebz: the live preview's picture plays here, on the video plane (PlebzVideoPlane).
                .plebzPreviewBox()
                .clip(shape)
                // Plebz: a tonal box, no frame (package C, audit B5).
                .background(colors.surface),
            contentAlignment = Alignment.Center,
        ) {
            if (picture != null) {
                RemoteImage(
                    picture,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    blank = Color(0xFF04060A),
                    error = {
                        Icon(
                            PlezyIcons.LiveTv,
                            contentDescription = null,
                            Modifier.size(34.dp),
                            tint = colors.text.copy(alpha = 0.24f),
                        )
                    },
                )
            } else {
                Icon(
                    PlezyIcons.LiveTv,
                    contentDescription = null,
                    Modifier.size(34.dp),
                    tint = colors.text.copy(alpha = 0.24f),
                )
            }
        }
        Column(
            Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.Top,
        ) {
            val eyebrow = listOfNotNull(
                (row.channel.liveTvSourceTitle?.takeIf(String::isNotBlank) ?: row.channel.serverName?.takeIf(String::isNotBlank))?.let(::plebzSourceLabel),
                row.channel.displayName.takeIf(String::isNotBlank),
            ).joinToString(" · ").uppercase()
            if (eyebrow.isNotEmpty()) {
                Text(
                    eyebrow,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        lineHeight = 11.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = colors.text.copy(alpha = 0.50f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cell?.isRecordingScheduled == true) RecordingDot()
                Text(
                    cell?.title ?: row.channel.displayName,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = 24.sp,
                        lineHeight = 26.sp,
                        letterSpacing = (-0.4).sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (cell?.isPremiere == true) StatusPill(T.liveTv.premiereBadge, com.edde746.plezy.ui.theme.LocalPlebzSignalAccent.current)
            }
            if (cell == null) {
                Spacer(Modifier.height(6.dp))
                Text(T.liveTv.noPrograms, style = MaterialTheme.typography.bodyMedium, color = colors.text.copy(alpha = 0.65f))
                return@Column
            }
            val program = cell.program
            val startSec = program.beginsAt
            val endSec = program.endsAt
            val nextCell = remember(row.programs, endSec) {
                if (endSec == null) {
                    null
                } else {
                    row.programs.firstOrNull { candidate ->
                        val nextStart = candidate.program.beginsAt
                        nextStart != null && nextStart >= endSec && candidate.program != program
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val windowText = buildList {
                    if (startSec != null && endSec != null) {
                        add("${clockTime(startSec, use24HourClock)} – ${clockTime(endSec, use24HourClock)}")
                    }
                    if (program.durationMinutes > 0) {
                        add("${program.durationMinutes} Min")
                    }
                }.joinToString(" · ")
                if (windowText.isNotEmpty()) {
                    Text(
                        windowText,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = colors.text.copy(alpha = 0.90f),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                if (cell.timing == GuideTiming.AIRING && startSec != null && endSec != null && endSec > startSec) {
                    val progress = ((nowSeconds - startSec).toFloat() / (endSec - startSec).toFloat()).coerceIn(0f, 1f)
                    val minutesLeft = ((endSec - nowSeconds) / 60L).coerceAtLeast(0L).toInt()
                    Box(
                        Modifier
                            .width(105.dp)
                            .height(1.5.dp)
                            .background(colors.text.copy(alpha = 0.20f), CircleShape),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(progress)
                                .fillMaxHeight()
                                // Plebz: progress in the signal accent, as the cells' (the text's ink without M1b).
                                .background(LocalPlebzSignalAccent.current, CircleShape),
                        )
                    }
                    Text(
                        T.liveTv.minutesLeft(minutesLeft.toString()),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.5.sp),
                        color = colors.text.copy(alpha = 0.72f),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                if (nextCell != null) {
                    val nextStart = nextCell.program.beginsAt
                    val afterText = if (nextStart != null) {
                        T.liveTv.upNextAt(clockTime(nextStart, use24HourClock), nextCell.title)
                    } else {
                        nextCell.title
                    }
                    Text(
                        afterText,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.5.sp),
                        color = colors.text.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val summary = program.summary?.trim()?.takeIf { it.isNotEmpty() }
            if (summary != null) {
                Spacer(Modifier.height(9.dp))
                Text(
                    summary,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                    color = colors.text.copy(alpha = 0.76f),
                    maxLines = PLEBZ_SYNOPSIS_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Plebz: a source named by its address shows as 2.x's does, by its host's name ("http://meintv.example.com:8080" → "meintv"). */
internal fun plebzSourceLabel(name: String): String {
    if ("://" !in name) return name
    val host = name.substringAfter("://").substringBefore('/').substringBefore(':').removePrefix("www.")
    return host.substringBefore('.').ifBlank { name }
}

@Composable
private fun GuideGrid(
    state: State<GuideUiState>,
    guide: GuideStore,
    form: GuideForm,
    scroll: GuideScrollState,
    list: LazyListState,
    logo: (LiveTvChannel) -> Artwork?,
    plebzTv: Boolean,
    brightenDarkLogos: Boolean,
    showChannelNames: Boolean,
    use24HourClock: Boolean,
    isChannelRenamed: (LiveTvChannel) -> Boolean,
    onRenameChannel: ((LiveTvChannel) -> Unit)?,
    onRestoreChannelName: ((LiveTvChannel) -> Unit)?,
    onHideChannel: ((LiveTvChannel) -> Unit)?,
    movesAcrossGroups: Boolean?,
    modifier: Modifier,
) {
    val dimens = LocalPlezyDimens.current
    val density = LocalDensity.current
    val channelWidth = if (plebzTv && form == GuideForm.TV) PLEBZ_CHANNEL_WIDTH else form.channelWidth
    scroll.pxPerPoint = with(density) { 1.dp.toPx() }
    val rows by remember(state) { derivedStateOf { state.value.rows } }
    val marks by remember(state) { derivedStateOf { state.value.timeMarks } }
    val nowOffset by remember(state) { derivedStateOf { state.value.nowOffset } }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            // Plebz: the schedule runs to the screen's right edge, as Plebz 2.x's.
            .padding(start = dimens.screenPadding, end = if (plebzTv && form == GuideForm.TV) 0.dp else dimens.screenPadding)
            .clipToBounds()
            .scrollable(scroll.scrollable, Orientation.Horizontal, reverseDirection = true)
            .layoutProbe("guide.grid", reportsFocus = false),
    ) {
        val viewport = (maxWidth - channelWidth).value.coerceAtLeast(0f)
        scroll.viewport = viewport
        scroll.max = (GuideLayout.GRID_WIDTH.toFloat() - viewport).coerceAtLeast(0f)
        if (scroll.offset > scroll.max) scroll.offset = scroll.max
        // Plebz: match Plebz 2.x's 8-visible-channel TV EPG density (dividing the available grid height by 8).
        val plebzCompact = plebzTv && form == GuideForm.TV
        val rulerHeight = if (plebzTv) PLEBZ_RULER_HEIGHT else RULER_HEIGHT
        val availableGridHeight = (maxHeight - rulerHeight - if (plebzCompact) 6.dp else 0.dp).coerceAtLeast(0.dp)
        // Plebz: 2.x's 80-pixel rows (1920 x 1080), whatever the height left.
        val rowHeight = if (plebzCompact && availableGridHeight > 0.dp) {
            PLEBZ_ROW_HEIGHT
        } else {
            GuideLayout.ROW_HEIGHT.dp
        }
        val sourceHeaderHeight = if (plebzCompact) PLEBZ_SOURCE_HEADER_HEIGHT else GuideLayout.SOURCE_HEADER_ROW_HEIGHT.dp
        PerformScroll(state, scroll, list, rowHeight, sourceHeaderHeight)
        // The store names what is in view (the day pill and the time beside it); after the scroll asked for, so the
        // window's opening scroll is what it hears first.
        LaunchedEffect(guide) {
            snapshotFlow { scroll.offset to scroll.viewport }.collect { (start, width) -> if (width > 0f) guide.setView(start.toDouble(), width.toDouble()) }
        }
        Column(Modifier.fillMaxSize()) {
            if (plebzTv) {
                PlebzRuler(state, guide, marks, nowOffset, channelWidth, scroll, use24HourClock)
            } else {
                Ruler(marks, nowOffset, channelWidth, scroll)
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                contentPadding = PaddingValues(bottom = if (plebzCompact) 6.dp else dimens.sectionSpacing),
            ) {
                itemsIndexed(rows, key = { index, row -> rowKey(index, row) }) { _, row ->
                    when (row) {
                        is GuideRow.SourceHeader -> SourceHeaderRow(row.label, sourceHeaderHeight)
                        is GuideRow.Channel -> ChannelRow(state, row, guide, form, channelWidth, rowHeight, scroll, logo, plebzTv, brightenDarkLogos, showChannelNames, isChannelRenamed, onRenameChannel, onRestoreChannelName, onHideChannel, movesAcrossGroups)
                    }
                }
            }
        }
    }
}

private fun rowKey(index: Int, row: GuideRow): String = when (row) {
    is GuideRow.SourceHeader -> "header:$index"
    is GuideRow.Channel -> "channel:${row.channelIndex}"
}

/** Performs each scroll the store asks for once: the row into view (animated), the window sideways (at once). */
@Composable
private fun PerformScroll(
    state: State<GuideUiState>,
    scroll: GuideScrollState,
    list: LazyListState,
    rowHeight: Dp,
    sourceHeaderHeight: Dp,
) {
    val request = remember(state) { derivedStateOf { state.value.scroll } }.value ?: return
    val density = LocalDensity.current
    val ready = scroll.viewport > 0f
    LaunchedEffect(request.id, ready) {
        if (!ready) return@LaunchedEffect
        when (val horizontal = request.horizontal) {
            is GuideHorizontalScroll.ToNow -> scroll.offset = guideScrollToNowOffset(horizontal.nowOffset, scroll.viewport.toDouble(), scroll.max.toDouble()).toFloat()
            is GuideHorizontalScroll.ToProgram ->
                guideProgramScrollOffset(horizontal.left, scroll.offset.toDouble(), scroll.viewport.toDouble(), scroll.max.toDouble())?.let { scroll.offset = it.toFloat() }
            null -> Unit
        }
        val logicalRowTop = request.rowTop ?: return@LaunchedEffect
        val rows = state.value.rows
        val info = list.layoutInfo
        val viewportHeight = with(density) { info.viewportSize.height.toDp().value.toDouble() }
        val renderedChannelHeight = rowHeight.value.toDouble()
        val renderedHeaderHeight = sourceHeaderHeight.value.toDouble()
        fun renderedHeight(row: GuideRow): Double = when (row) {
            is GuideRow.SourceHeader -> renderedHeaderHeight
            is GuideRow.Channel -> renderedChannelHeight
        }
        // Remap GuideStore's logical rowTop (based on GuideLayout.ROW_HEIGHT) onto the rendered row height.
        var logicalCursor = 0.0
        var renderedTargetTop = 0.0
        var matched = false
        for (row in rows) {
            if (kotlin.math.abs(logicalCursor - logicalRowTop) < 0.5) {
                matched = true
                break
            }
            logicalCursor += row.height
            renderedTargetTop += renderedHeight(row)
        }
        val targetRowTop = if (matched) renderedTargetTop else logicalRowTop * (renderedChannelHeight / GuideLayout.ROW_HEIGHT)
        val renderedContentHeight = rows.sumOf(::renderedHeight)
        val top = rows.take(list.firstVisibleItemIndex).sumOf(::renderedHeight) + with(density) { list.firstVisibleItemScrollOffset.toDp().value.toDouble() }
        val maxScroll = (renderedContentHeight - viewportHeight).coerceAtLeast(0.0)
        val target = when {
            targetRowTop < top -> targetRowTop
            targetRowTop + renderedChannelHeight > top + viewportHeight -> targetRowTop + renderedChannelHeight - viewportHeight
            else -> return@LaunchedEffect
        }.coerceIn(0.0, maxScroll)
        val by = with(density) { (target - top).toFloat().dp.toPx() }
        list.animateScrollBy(by, tween(GuideLayout.VERTICAL_SCROLL_MILLIS, easing = EaseOut))
    }
}

/**
 * The half hours' times over the airings, moving with them, the line at now behind them. A time whose mark has scrolled
 * past the start stays whole at the start until the next time comes too close, then gives the start up to it: no time is
 * ever drawn cut.
 */
@Composable
private fun Ruler(marks: List<GuideTimeMark>, nowOffset: Double?, channelWidth: Dp, scroll: GuideScrollState) {
    val nowColor = PlezyColors.Live
    val nowWidth = NOW_LINE
    Row(Modifier.fillMaxWidth().height(RULER_HEIGHT)) {
        Spacer(Modifier.width(channelWidth))
        Layout(
            content = {
                marks.forEach { mark ->
                    Text(mark.label, style = MaterialTheme.typography.labelMedium, color = PlezyColors.TextMuted, maxLines = 1)
                }
            },
            modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds().drawBehind { drawNowLine(nowOffset, scroll, 0f, nowColor, nowWidth) },
        ) { measurables, constraints ->
            val placeables = measurables.map { it.measure(Constraints()) }
            val gap = RULER_GAP.roundToPx()
            layout(constraints.maxWidth, constraints.maxHeight) {
                val start = scroll.offset
                fun at(i: Int) = ((marks[i].left - start) * scroll.pxPerPoint).toFloat()
                placeables.forEachIndexed { i, placeable ->
                    val x = rulerLabelX(at(i), if (i < marks.lastIndex) at(i + 1) else Float.MAX_VALUE, placeable.width, gap) ?: return@forEachIndexed
                    if (x < constraints.maxWidth) placeable.place(x.roundToInt(), (constraints.maxHeight - placeable.height) / 2)
                }
            }
        }
    }
}

/**
 * Plebz: Time ruler matching Plebz 2.x — compact `< Heute ab 15:00 >` time-navigation pill over the channel column,
 * muted half-hour marks across the timeline, and an accent `[16:13]` pill riding directly above the vertical now-line.
 */
@Composable
private fun PlebzRuler(
    state: State<GuideUiState>,
    guide: GuideStore,
    marks: List<GuideTimeMark>,
    nowOffset: Double?,
    channelWidth: Dp,
    scroll: GuideScrollState,
    use24HourClock: Boolean,
) {
    val colors = LocalPlezyColors.current
    val nowSeconds by remember(state) { derivedStateOf { state.value.now } }
    val nowLabel = remember(nowSeconds, use24HourClock) {
        if (nowSeconds > 0L) clockTime(nowSeconds, use24HourClock) else null
    }
    val timeUi by remember(state) {
        derivedStateOf {
            val s = state.value
            TimeChoicesUi(s.dayLabel, s.timeLabel, s.menu, GuideTimeNavItem.entries.firstOrNull(s::isFocused))
        }
    }
    // Plebz: Monochrom: the now line is a time, not live: the text colour, the coloured symbols' accent with M1b.
    val nowColor = LocalPlebzSignalAccent.current
    val nowWidth = PLEBZ_NOW_LINE
    val timeFocused = timeUi.focused != null
    val pillFill = if (timeFocused) colors.surfaceHighest else colors.surfaceHigh

    Row(
        Modifier.fillMaxWidth().height(PLEBZ_RULER_HEIGHT).padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: `< Heute ab 15:00 >` pill over the channel column.
        Box(
            Modifier.width(channelWidth).fillMaxHeight().padding(end = PLEBZ_CELL_GAP),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box {
                val unfocusable = Modifier.focusProperties { canFocus = false }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(20.dp)
                        .clip(CircleShape)
                        // Plebz: a tonal pill, no frame (package C).
                        .background(pillFill, CircleShape)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PlezySurface(
                        onClick = { guide.selectTimeNav(GuideTimeNavItem.EARLIER) },
                        modifier = unfocusable.size(20.dp).layoutProbe("guide.earlier", reportsFocus = false),
                        shape = CircleShape,
                        color = Color.Transparent,
                        contentColor = colors.text.copy(alpha = if (timeUi.focused == GuideTimeNavItem.EARLIER) 1f else 0.72f),
                        drawnFocused = timeUi.focused == GuideTimeNavItem.EARLIER,
                        contentAlignment = Alignment.Center,
                        grows = false,
                    ) {
                        Icon(PlebzGlyphs.ChevronLeft, contentDescription = null, Modifier.size(11.dp))
                    }
                    PlezySurface(
                        onClick = { guide.selectTimeNav(GuideTimeNavItem.DAY) },
                        modifier = unfocusable
                            .weight(1f)
                            .fillMaxHeight()
                            .layoutProbe("guide.day", reportsFocus = false),
                        shape = CircleShape,
                        color = Color.Transparent,
                        contentColor = colors.text.copy(alpha = if (timeUi.focused == GuideTimeNavItem.DAY) 1f else 0.88f),
                        drawnFocused = timeUi.focused == GuideTimeNavItem.DAY,
                        contentAlignment = Alignment.Center,
                        grows = false,
                    ) {
                        val label = listOfNotNull(timeUi.dayLabel, timeUi.timeLabel).joinToString(" ")
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.5.sp,
                                fontWeight = if (timeFocused) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    PlezySurface(
                        onClick = { guide.selectTimeNav(GuideTimeNavItem.LATER) },
                        modifier = unfocusable.size(20.dp).layoutProbe("guide.later", reportsFocus = false),
                        shape = CircleShape,
                        color = Color.Transparent,
                        contentColor = colors.text.copy(alpha = if (timeUi.focused == GuideTimeNavItem.LATER) 1f else 0.72f),
                        drawnFocused = timeUi.focused == GuideTimeNavItem.LATER,
                        contentAlignment = Alignment.Center,
                        grows = false,
                    ) {
                        Icon(PlebzGlyphs.ChevronRight, contentDescription = null, Modifier.size(11.dp))
                    }
                }
                DayMenu(timeUi.menu, guide)
            }
        }
        // Right: half-hour marks + accent now-time pill above the now-line.
        Layout(
            content = {
                marks.forEach { mark ->
                    Text(
                        mark.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                        color = colors.text.copy(alpha = 0.50f),
                        maxLines = 1,
                    )
                }
                if (nowLabel != null && nowOffset != null) {
                    Box(
                        Modifier
                            .layoutId(NOW_PILL_ID)
                            .background(nowColor, CircleShape)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            nowLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = colors.background,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            },
            // Plebz: the time pill alone in the ruler, no line through it (the user's call 2026-12-17); the grid keeps its line.
            modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds(),
        ) { measurables, constraints ->
            val markMeasurables = measurables.filter { it.layoutId != NOW_PILL_ID }
            val nowPillMeasurable = measurables.firstOrNull { it.layoutId == NOW_PILL_ID }
            val markPlaceables = markMeasurables.map { it.measure(Constraints()) }
            val nowPill = nowPillMeasurable?.measure(Constraints())
            val gap = RULER_GAP.roundToPx()
            layout(constraints.maxWidth, constraints.maxHeight) {
                val start = scroll.offset
                val nowX = nowOffset?.let { ((it - start) * scroll.pxPerPoint).toFloat() }
                val nowHalf = (nowPill?.width ?: 0) / 2f
                fun at(i: Int) = ((marks[i].left - start) * scroll.pxPerPoint).toFloat()
                markPlaceables.forEachIndexed { i, placeable ->
                    val x = rulerLabelX(at(i), if (i < marks.lastIndex) at(i + 1) else Float.MAX_VALUE, placeable.width, gap) ?: return@forEachIndexed
                    // Hide any half-hour label that would collide with the accent now-time pill.
                    val overlapsNow = nowX != null && nowPill != null &&
                        x + placeable.width > nowX - nowHalf - 4f && x < nowX + nowHalf + 4f
                    if (!overlapsNow && x < constraints.maxWidth) {
                        placeable.place(x.roundToInt(), (constraints.maxHeight - placeable.height) / 2)
                    }
                }
                if (nowPill != null && nowX != null && nowX in 0f..constraints.maxWidth.toFloat()) {
                    val pillX = (nowX - nowPill.width / 2f).roundToInt().coerceIn(0, (constraints.maxWidth - nowPill.width).coerceAtLeast(0))
                    nowPill.place(pillX, (constraints.maxHeight - nowPill.height) / 2)
                }
            }
        }
    }
}

/**
 * Where a ruler time [width] px wide is drawn, its mark at [mark] px from the ruler's start and the next time's at [next]:
 * at its mark, or, once the mark has scrolled past the start, whole at the start while the next time is more than [gap]
 * away from it; null after, when it would be cut.
 */
internal fun rulerLabelX(mark: Float, next: Float, width: Int, gap: Int): Float? = when {
    mark >= 0f -> mark
    next - width - gap >= 0f -> 0f
    else -> null
}

/** A source's header: its server and lineup across the row. */
@Composable
private fun SourceHeaderRow(label: String, height: Dp = GuideLayout.SOURCE_HEADER_ROW_HEIGHT.dp) {
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.CenterStart) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = PlezyColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** What of the guide's state one channel's row draws: a change elsewhere leaves the row alone. */
private data class RowState(
    val channelFocused: Boolean,
    val menuOpen: Boolean,
    val focusedProgram: LiveTvProgram?,
    val nowOffset: Double?,
    // Plebz: picked up to be moved (true), beside the one that is (false); null while none is.
    val lifted: Boolean?,
)

/**
 * A channel: its cell (logo and name, on a phone its logo alone, its name while the logo is missing; a star for a
 * favourite), then its airings near the view placed on the time shown, or one cell saying there are none, under the line
 * at now (drawn through the row's gap too, so it runs on unbroken). A tap on the channel tunes it, a long press (a
 * secondary click) opens its menu ([ChannelCell]).
 */
@Composable
private fun ChannelRow(
    state: State<GuideUiState>,
    row: GuideRow.Channel,
    guide: GuideStore,
    form: GuideForm,
    channelWidth: Dp,
    rowHeight: Dp,
    scroll: GuideScrollState,
    logo: (LiveTvChannel) -> Artwork?,
    plebzTv: Boolean,
    brightenDarkLogos: Boolean,
    showChannelNames: Boolean,
    isChannelRenamed: (LiveTvChannel) -> Boolean,
    onRenameChannel: ((LiveTvChannel) -> Unit)?,
    onRestoreChannelName: ((LiveTvChannel) -> Unit)?,
    onHideChannel: ((LiveTvChannel) -> Unit)?,
    movesAcrossGroups: Boolean?,
) {
    val index = row.channelIndex
    val shows by remember(state, index) {
        derivedStateOf {
            val s = state.value
            val programFocused = s.hasFocus && s.focus.zone == GuideZone.GRID && s.focus.column == GuideColumn.PROGRAM && s.focus.channelIndex == index
            RowState(s.isFocused(row), s.channelMenu == index, s.focus.program.takeIf { programFocused }, s.nowOffset, s.lifted?.let { it == index })
        }
    }
    val nowOffset = shows.nowOffset
    val lifted = shows.lifted
    val ground = LocalPlezyColors.current.background
    val nowColor = if (plebzTv) LocalPlebzSignalAccent.current else PlezyColors.Live
    val nowWidth = if (plebzTv) PLEBZ_NOW_LINE else NOW_LINE
    val verticalGap = if (plebzTv && form == GuideForm.TV) PLEBZ_CELL_GAP else CELL_GAP
    Row(
        Modifier
            .fillMaxWidth()
            .height(rowHeight)
            .drawWithContent {
                drawContent()
                drawNowLine(nowOffset, scroll, channelWidth.toPx(), nowColor, nowWidth)
                // Plebz: while a channel is picked up the others step back.
                if (lifted == false) drawRect(ground.copy(alpha = PLEBZ_ASIDE))
            }
            .padding(vertical = verticalGap / 2)
            .then(if (lifted == true) Modifier.background(ground.copy(alpha = 1f), PLEBZ_TILE_SHAPE).border(2.dp, LocalPlezyColors.current.text, PLEBZ_TILE_SHAPE) else Modifier)
            .layoutProbe("guide.row.$index", reportsFocus = false),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelCell(row, shows.channelFocused, shows.menuOpen, logo(row.channel), form, channelWidth, guide, plebzTv, brightenDarkLogos, showChannelNames, isChannelRenamed, onRenameChannel, onRestoreChannelName, onHideChannel, movesAcrossGroups)
        if (row.programs.isEmpty()) {
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(MaterialTheme.shapes.small).background(PlezyColors.SurfaceHigh).padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(T.liveTv.noPrograms, style = MaterialTheme.typography.bodyMedium, color = PlezyColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            return@Row
        }
        // Only the airings near the view (a slot of overscan each side), plus the D-pad's target; a scroll composes the
        // row again only as an airing comes in or leaves, the one coming in taking the leaving one's slot, and focus
        // moving on another channel leaves this row untouched.
        val focusedProgram = shows.focusedProgram
        val slots = remember(row) { ProgramSlots() }
        val shown = remember(row, focusedProgram) {
            derivedStateOf {
                slots.assign(
                    row.programs.filter { cell ->
                        cell.program == focusedProgram ||
                            guideBlockVisible(cell.left, cell.width, scroll.offset.toDouble(), scroll.viewport.toDouble())
                    },
                )
            }
        }
        // Each cell carries its airing ([ProgramCell]'s layout id), so the layout measures and places the cells composed,
        // whatever was scrolled or resized since; it reads the offset only while placing, so a scroll that changes no
        // airing only places the cells again.
        val placeCells = remember(scroll) {
            MeasurePolicy { measurables, constraints ->
                val gap = (if (plebzTv && form == GuideForm.TV) PLEBZ_CELL_GAP else CELL_GAP).roundToPx()
                val placeables = measurables.map { measurable ->
                    val width = ((measurable.layoutId as GuideProgramCell).width * scroll.pxPerPoint).roundToInt() - gap
                    measurable.measure(Constraints.fixed(width.coerceAtLeast(gap), constraints.maxHeight))
                }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val start = scroll.offset
                    placeables.forEachIndexed { n, placeable ->
                        placeable.place((((measurables[n].layoutId as GuideProgramCell).left - start) * scroll.pxPerPoint).roundToInt(), 0)
                    }
                }
            }
        }
        Layout(
            content = {
                for ((slot, cell) in shown.value) {
                    key(slot) { ProgramCell(row, cell, if (cell.program == focusedProgram) GuideCellTone.FOCUSED else cell.timing.tone, guide, form, scroll, nowOffset, plebzTv, compact = plebzTv && form == GuideForm.TV && rowHeight < 52.dp) }
                }
            },
            modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds(),
            measurePolicy = placeCells,
        )
    }
}

/**
 * The line at now in the live red across the whole height, [start] px from the left where the airings' view begins;
 * none while now is out of view, so it never crosses the channel column.
 */
private fun DrawScope.drawNowLine(nowOffset: Double?, scroll: GuideScrollState, start: Float, color: Color = PlezyColors.LiveOnVideo, width: Dp = NOW_LINE) {
    val x = ((nowOffset ?: return) - scroll.offset).toFloat() * scroll.pxPerPoint
    if (x in 0f..scroll.viewport * scroll.pxPerPoint) drawLine(color, Offset(start + x, 0f), Offset(start + x, size.height), strokeWidth = width.toPx())
}

/**
 * The slots of a row's airings in view: an airing keeps its slot while it stays in view, and one coming in takes a slot
 * one leaving gave up in the same move, so a sideways scroll updates that cell in place instead of disposing it and
 * composing a new one.
 */
private class ProgramSlots {
    private val slots = HashMap<LiveTvProgram, Int>()
    private var next = 0

    /** [shown] with their slots, by slot. */
    fun assign(shown: List<GuideProgramCell>): List<Pair<Int, GuideProgramCell>> {
        val staying = shown.mapTo(HashSet()) { it.program }
        val free = ArrayDeque<Int>()
        slots.entries.removeAll { (program, slot) -> (program !in staying).also { left -> if (left) free += slot } }
        return shown.map { cell -> slots.getOrPut(cell.program) { free.removeFirstOrNull() ?: next++ } to cell }.sortedBy { it.first }
    }
}

/**
 * A channel's cell: a click tunes to it; a long press, a right click, the Menu key and (TV) holding Select open its
 * menu ([GuideUiState.channelMenu]): Watch Channel, Favorite (checked while it is one) and, while something airs on
 * it, View details, where it can be recorded (harness names `guide.channelMenu.<0|1|2>`). On TV the menu is a side
 * panel titled with the channel.
 */
@Composable
private fun ChannelCell(
    row: GuideRow.Channel,
    focused: Boolean,
    menuOpen: Boolean,
    logo: Artwork?,
    form: GuideForm,
    channelWidth: Dp,
    guide: GuideStore,
    plebzTv: Boolean,
    brightenDarkLogos: Boolean,
    showChannelNames: Boolean,
    isChannelRenamed: (LiveTvChannel) -> Boolean,
    onRenameChannel: ((LiveTvChannel) -> Unit)?,
    onRestoreChannelName: ((LiveTvChannel) -> Unit)?,
    onHideChannel: ((LiveTvChannel) -> Unit)?,
    movesAcrossGroups: Boolean?,
) {
    val index = row.channelIndex
    val channel = row.channel
    val colors = LocalPlezyColors.current
    val tileShape = if (plebzTv) PLEBZ_TILE_SHAPE else MaterialTheme.shapes.small
    val restFill = Color.Transparent
    Box(Modifier.width(channelWidth).fillMaxHeight().padding(end = if (form == GuideForm.PHONE) 6.dp else if (plebzTv) PLEBZ_CELL_GAP else 10.dp)) {
        PlezySurface(
            onClick = { guide.tapChannel(index) },
            modifier = Modifier
                .fillMaxSize()
                // Plebz: focused, the on-air airings' wash behind the logo, no ring (the user's call 2026-12-18), and
                // never the solid focus fill: a logo in the text's own colour vanished on it (2026-12-17).
                .focusProperties { canFocus = false }
                .menuGestures { guide.openChannelMenu(index) }
                .semantics { contentDescription = channel.displayName }
                .layoutProbe("guide.channel.$index", reportsFocus = false),
            shape = tileShape,
            color = if (plebzTv && focused) colors.text.copy(alpha = PLEBZ_WASH_NOW) else restFill,
            selected = focused,
            drawnFocused = focused && !plebzTv,
            onLongClick = { guide.openChannelMenu(index) },
            contentAlignment = if (plebzTv) Alignment.Center else Alignment.CenterStart,
            grows = false,
        ) {
            // Plebz: "Dunkle Senderlogos aufhellen" is about dark themes; on a light one a light logo always turns dark.
            val recolour = if (brightenDarkLogos) LogoRecolour.BRIGHT_CELL else LogoRecolour.CELL
            // Plebz: a channel's logo keeps its colour when the artwork turns grey.
            if (plebzTv) androidx.compose.runtime.CompositionLocalProvider(com.edde746.plezy.ui.image.LocalPlebzArtworkGreys provides false) {
                if (showChannelNames) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(Modifier.weight(1f).widthIn(max = PLEBZ_LOGO_WIDTH), contentAlignment = Alignment.Center) {
                            RemoteImage(logo, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit, logo = recolour) {
                                Text(
                                    channel.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            channel.displayName,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 11.sp),
                            color = colors.text.copy(alpha = if (focused) 0.92f else 0.72f),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    RemoteImage(
                        logo,
                        contentDescription = null,
                        modifier = Modifier.size(PLEBZ_LOGO_WIDTH, PLEBZ_LOGO_HEIGHT),
                        contentScale = ContentScale.Fit,
                        logo = recolour,
                    ) {
                        Text(
                            channel.displayName,
                            Modifier.fillMaxSize().wrapContentHeight().padding(horizontal = 6.dp),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else if (form == GuideForm.PHONE) {
                RemoteImage(logo, contentDescription = null, modifier = Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit, logo = recolour) {
                    Text(
                        channel.displayName, Modifier.fillMaxSize().wrapContentHeight(), style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChannelLogo(logo, Modifier.size(LOGO_SIZE.dp))
                    Column(Modifier.weight(1f)) {
                        channel.number?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = PlezyColors.MutedContent, maxLines = 1) }
                        Text(channel.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (row.isFavorite) {
                Icon(
                    if (plebzTv) PlebzGlyphs.StarFill else PlezyIcons.Star,
                    contentDescription = null,
                    Modifier.align(Alignment.TopEnd).padding(5.dp).size(if (plebzTv) 13.dp else 12.dp),
                    tint = if (plebzTv) colors.text else if (focused) LocalContentColor.current else MaterialTheme.colorScheme.primary,
                )
            }
            // Plebz: a quiet archive mark opposite the favourite star (Plebz 2.x): the channel's past can be watched.
            if (channel.catchupDays != null) {
                Icon(
                    PlezyIcons.History,
                    contentDescription = T.plebzLiveTv.archive,
                    Modifier.align(Alignment.BottomStart).padding(5.dp).size(12.dp).layoutProbe("guide.archive.${row.channelIndex}", reportsFocus = false),
                    tint = (if (focused) LocalContentColor.current else PlezyColors.MutedContent).copy(alpha = 0.7f),
                )
            }
        }
        val airing = row.airing
        // Plebz: where the channel can go, asked for as its menu opens and kept while that closes.
        val place = remember { arrayOfNulls<GuideChannelPlace>(1) }
        if (menuOpen) place[0] = remember(row, movesAcrossGroups) { movesAcrossGroups?.let { guide.channelPlace(index, it) } }
        ItemMenu(
            menuOpen,
            onDismiss = guide::dismissChannelMenu,
            entries = listOfNotNull(
                ItemMenuEntry(T.liveTv.watchChannel, icon = PlezyIcons.PlayArrow) { guide.tapChannel(index) },
                ItemMenuEntry(T.liveTv.favorite, selected = row.isFavorite, icon = PlezyIcons.StarBorder) { guide.toggleFavorite(index) },
                airing?.let { ItemMenuEntry(T.mediaMenu.viewDetails, icon = PlezyIcons.Info) { guide.longPressProgram(index, it) } },
                *moveEntries(guide, index, place[0], movesAcrossGroups ?: false, lifts = form == GuideForm.TV).toTypedArray(),
                onRenameChannel?.let { rename ->
                    ItemMenuEntry(T.liveTv.renameChannel, icon = PlezyIcons.Edit) {
                        guide.dismissChannelMenu()
                        rename(channel)
                    }
                },
                if (onRestoreChannelName != null && isChannelRenamed(channel)) {
                    ItemMenuEntry(T.liveTv.restoreOriginalName, icon = PlezyIcons.Refresh) {
                        guide.dismissChannelMenu()
                        onRestoreChannelName(channel)
                    }
                } else {
                    null
                },
                onHideChannel?.let { hide ->
                    ItemMenuEntry(T.liveTv.hideChannel, icon = PlezyIcons.VisibilityOff) {
                        guide.dismissChannelMenu()
                        hide(channel)
                    }
                },
            ),
            probe = "guide.channelMenu",
            title = channel.displayName,
            contentTitle = true,
        )
    }
}

/**
 * Plebz: the entries that move a channel standing at [place]: with a remote it is picked up ([lifts]), by touch it goes
 * step by step; the top in one go. Only those that do something.
 */
private fun moveEntries(guide: GuideStore, index: Int, place: GuideChannelPlace?, acrossGroups: Boolean, lifts: Boolean): List<ItemMenuEntry> {
    val (position, count) = place ?: return emptyList()
    if (count < 2) return emptyList()
    fun to(target: Int): () -> Unit = { guide.moveChannelTo(index, target, acrossGroups) }
    return listOfNotNull(
        ItemMenuEntry(T.liveTv.moveChannel, icon = PlezyIcons.SwapVert) { guide.liftChannel(index, acrossGroups) }.takeIf { lifts },
        ItemMenuEntry(T.liveTv.moveUp, icon = PlezyIcons.ArrowUpward, onClick = to(position - 1)).takeIf { !lifts && position > 0 },
        ItemMenuEntry(T.liveTv.moveDown, icon = PlezyIcons.ArrowDownward, onClick = to(position + 1)).takeIf { !lifts && position < count - 1 },
        ItemMenuEntry(T.liveTv.moveToTop, icon = PlezyIcons.VerticalAlignTop, onClick = to(0)).takeIf { position > 0 },
    )
}

/** Plebz: what the remote's keys do while a channel is picked up. */
@Composable
private fun MoveHint(modifier: Modifier) {
    Row(
        modifier.plebzIsland(LocalPlezyColors.current).padding(horizontal = 16.dp, vertical = 10.dp).layoutProbe("guide.moveHint", reportsFocus = false),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(PlezyIcons.SwapVert, contentDescription = null, Modifier.size(16.dp), tint = LocalPlezyColors.current.text)
        Text(T.liveTv.moveHint, style = MaterialTheme.typography.labelMedium, color = LocalPlezyColors.current.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * An airing, drawn by its [tone]: a plain fill, the one on air a step lighter, a past one's title as muted as its times;
 * focused, the focus fill whatever its time. Its text starts where the view does when the airing began before it, so
 * its title stays in view; an airing with too little room left for its text shows none, not a cut word
 * ([guideBlockTextInset]). Its times are "{start} · {length}", or the start alone where the room can't hold them whole.
 * The airing on air marks how far it has run with a bar near its foot, in its text's colour, inside its fill (so on a
 * focused airing's light fill it reads against the fill, not as a notch into the dark under it), under the line at now.
 * A red dot marks a scheduled recording, a
 * NEW pill a premiere. A tap tunes an airing on now on TV and opens the details elsewhere; a long press (a secondary
 * click) opens the details. Harness name `guide.onNow.<channel index>` on the airing on now.
 */
@Composable
private fun ProgramCell(
    row: GuideRow.Channel,
    cell: GuideProgramCell,
    tone: GuideCellTone,
    guide: GuideStore,
    form: GuideForm,
    scroll: GuideScrollState,
    nowOffset: Double?,
    plebzTv: Boolean,
    compact: Boolean = false,
) {
    val index = row.channelIndex
    val program = cell.program
    val label = remember(cell.title, cell.subtitle, cell.timeText) { listOfNotNull(cell.title, cell.subtitle, cell.timeText).joinToString(", ") }
    val focused = tone == GuideCellTone.FOCUSED
    val onTap = remember(guide, index, program) { { guide.tapProgram(index, program) } }
    val onMenu = remember(guide, index, program) { { guide.longPressProgram(index, program) } }
    // Not a PlezySurface: its content reads LocalContentColor while composing, so its colour animation recomposes the
    // cell every frame. Here the fill and the text's colour change in the draw phase, so a focus move recomposes no cell
    // per frame; a cell gets its animations once it is first focused, hovered or pressed, so the cells a scroll brings in
    // allocate none.
    val interactions = if (form != GuideForm.TV) remember { MutableInteractionSource() } else null
    val hovered = interactions?.collectIsHoveredAsState()?.value == true
    val pressed = interactions?.collectIsPressedAsState()?.value == true
    val colors = LocalPlezyColors.current
    val tv = LocalPlezyDimens.current.focusGrows
    // Plebz: aired but kept in the channel's archive: the aired ones' wash, its words a step clearer (it still plays).
    val archived = cell.timing == GuideTiming.ARCHIVED && !focused
    // Plebz: "Ruhig" (the user's pick 2026-12-18): no frames, washes of
    // ink in three plain steps as Plebz 2.x's guide — what has aired barely there, what is to come light, what is on now
    // plainly the strongest — and the words stepping with them; focus the fill opposite the ground.
    val targetFill = when {
        focused -> colors.focusFill(tv)
        plebzTv && (hovered || pressed) -> colors.text.copy(alpha = PLEBZ_WASH_NOW + 0.04f)
        plebzTv && tone == GuideCellTone.AIRING -> colors.text.copy(alpha = PLEBZ_WASH_NOW)
        plebzTv && (tone == GuideCellTone.PAST || archived) -> colors.text.copy(alpha = PLEBZ_WASH_PAST)
        plebzTv -> colors.text.copy(alpha = PLEBZ_WASH_FUTURE)
        hovered || pressed || tone == GuideCellTone.AIRING -> colors.surfaceHighest
        else -> colors.surfaceHigh
    }
    val targetContent = when {
        focused -> colors.onFocusFill(tv)
        plebzTv && tone == GuideCellTone.AIRING -> colors.text
        plebzTv && tone == GuideCellTone.PAST -> colors.text.copy(alpha = 0.42f)
        plebzTv && archived -> colors.text.copy(alpha = 0.56f)
        plebzTv -> colors.text.copy(alpha = 0.72f)
        else -> MaterialTheme.colorScheme.onSurface
    }
    var animated by remember { mutableStateOf(false) }
    if (focused || hovered || pressed) animated = true
    val fill: State<Color>?
    val content: State<Color>?
    if (animated) {
        val duration = effectMillis(120)
        var shownProgram by remember { mutableStateOf(program) }
        val fillAnimation = remember { Animatable(targetFill) }
        val contentAnimation = remember { Animatable(targetContent) }
        LaunchedEffect(program, targetFill, targetContent, duration) {
            // A slot handed to another airing takes its colours at once.
            if (shownProgram != program || duration == 0) {
                shownProgram = program
                fillAnimation.snapTo(targetFill)
                contentAnimation.snapTo(targetContent)
            } else {
                launch { fillAnimation.animateTo(targetFill, tween(duration)) }
                launch { contentAnimation.animateTo(targetContent, tween(duration)) }
            }
        }
        fill = fillAnimation.asState()
        content = contentAnimation.asState()
    } else {
        fill = null
        content = null
    }
    val contentColor = { content?.value ?: targetContent }
    val plebzMuted = when {
        focused -> null
        plebzTv && tone == GuideCellTone.AIRING -> colors.text.copy(alpha = 0.58f)
        plebzTv && tone == GuideCellTone.PAST -> colors.text.copy(alpha = 0.3f)
        plebzTv && archived -> colors.text.copy(alpha = 0.4f)
        plebzTv -> colors.text.copy(alpha = 0.5f)
        else -> null
    }
    val mutedColor = { plebzMuted ?: colors.muted(contentColor()) }
    val shape = if (plebzTv) PLEBZ_TILE_SHAPE else MaterialTheme.shapes.small
    Box(
        // The row lays the cell out by its airing (ChannelRow).
        Modifier
            .layoutId(cell)
            .focusProperties { canFocus = false }
            .menuGestures(onMenu)
            .semantics {
                contentDescription = label
                selected = focused
            }
            .then(if (cell.timing == GuideTiming.AIRING) Modifier.layoutProbe("guide.onNow.$index", reportsFocus = false) else Modifier)
            .combinedClickable(interactionSource = interactions, indication = null, role = Role.Button, onLongClick = onMenu, onClick = onTap)
            .clip(shape)
            .drawWithCache {
                val outline = shape.createOutline(size, layoutDirection, this)
                onDrawBehind {
                    drawOutline(outline, fill?.value ?: targetFill)
                }
            },
    ) {
        val signal = LocalPlebzSignalAccent.current
        Column(
            Modifier
                .fillMaxHeight()
                .drawBehind {
                    if (cell.timing != GuideTiming.AIRING) return@drawBehind
                    val run = (((nowOffset ?: return@drawBehind) - cell.left) * scroll.pxPerPoint).toFloat().coerceIn(0f, size.width)
                    val bar = (if (plebzTv) PLEBZ_PROGRESS else NOW_LINE).toPx()
                    val barColor = if (plebzTv && !focused) signal else contentColor()
                    // Plebz: on the block's foot, cut by its corners.
                    drawRect(barColor, Offset(0f, size.height - (if (plebzTv) 1 else 2) * bar), Size(run, bar))
                }
                .layout { measurable, constraints ->
                    val inset = guideBlockTextInset(cell.left, cell.width, scroll.offset.toDouble(), CELL_GAP.value.toDouble())
                        ?: return@layout layout(constraints.maxWidth, constraints.minHeight) {}
                    val start = (inset * scroll.pxPerPoint).roundToInt()
                    val room = constraints.maxWidth - start - (GuideLayout.TEXT_PADDING * scroll.pxPerPoint).roundToInt()
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = room.coerceAtLeast(0)))
                    layout(constraints.maxWidth, placeable.height) { placeable.place(start, 0) }
                },
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (cell.isRecordingScheduled) RecordingDot()
                if (cell.isReminded) ReminderBell(contentColor(), if (compact) 11.dp else 13.dp)
                if (cell.isPremiere) StatusPill(T.liveTv.premiereBadge, contentColor(), dense = true)
                BasicText(
                    cell.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = if (compact) 11.sp else MaterialTheme.typography.bodyMedium.fontSize,
                        lineHeight = if (compact) 13.5.sp else MaterialTheme.typography.bodyMedium.lineHeight,
                        fontWeight = when {
                            plebzTv && (tone == GuideCellTone.AIRING || focused) -> FontWeight.SemiBold
                            plebzTv -> FontWeight.Medium
                            else -> FontWeight.Normal
                        },
                    ),
                    color = if (tone == GuideCellTone.PAST && !plebzTv) mutedColor else contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!compact) {
                cell.subtitle?.let { BasicText(it, style = MaterialTheme.typography.labelSmall, color = mutedColor, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            val times = cell.timeText
            val start = cell.startText
            if (times != null && start != null) Times(times, start, mutedColor, compact = compact)
        }
    }
}

/** An airing's [times] on one line, or its [start] alone where the room can't hold [times] whole. */
@Composable
private fun Times(times: String, start: String, color: ColorProducer, compact: Boolean = false) {
    val style = if (compact) {
        // Plebz: 9 sp, the smallest type the app sets (package C: 8 sp was an outlier).
        MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 11.sp)
    } else {
        MaterialTheme.typography.labelSmall
    }
    Layout(
        content = {
            BasicText(times, style = style, color = color, maxLines = 1, softWrap = false)
            BasicText(start, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
    ) { measurables, constraints ->
        val whole = measurables[0].measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        val shown = if (whole.width <= constraints.maxWidth) whole else measurables[1].measure(constraints.copy(minWidth = 0))
        layout(shown.width, shown.height) { shown.place(0, 0) }
    }
}

/** Plebz: a reminder is set (Plebz 2.x's bell beside the recording dot), named for screen readers. */
@Composable
private fun ReminderBell(tint: Color, size: androidx.compose.ui.unit.Dp) {
    Icon(PlezyIcons.NotificationsActive, contentDescription = T.plebzLiveTv.reminderSet, Modifier.size(size), tint = tint)
}

/** A scheduled recording's red dot, named for screen readers. */
@Composable
private fun RecordingDot() {
    val name = T.liveTv.recordingScheduled
    Box(Modifier.size(8.dp).background(PlezyColors.Live, CircleShape).semantics { contentDescription = name })
}

/** A tinted status pill (NEW, LIVE, Recording now): [color] text on its 15 % tint; [dense] fits a line of body text. */
@Composable
internal fun StatusPill(label: String, color: Color, modifier: Modifier = Modifier, dense: Boolean = false) {
    Text(
        label,
        modifier
            .background(color.copy(alpha = 0.15f), CircleShape)
            .padding(horizontal = if (dense) 5.dp else 8.dp, vertical = if (dense) 1.dp else 4.dp),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = color,
        maxLines = 1,
    )
}

private const val SYNOPSIS_LINES = 2
private val DETAILS_LINE_GAP: Dp = 2.dp
private val RULER_HEIGHT: Dp = 28.dp
private val PLEBZ_RULER_HEIGHT: Dp = 40.dp
// Plebz: Plebz 2.x's guide in its 1920 x 1080 frame, halved: a 280-pixel band (its picture 498 x 280), 80-pixel rows
// with a 3-pixel joint, tiles rounded by 10.
private val PLEBZ_DETAILS_TOP: Dp = 17.dp
private val PLEBZ_DETAILS_HEIGHT: Dp = 140.dp
private const val PLEBZ_SYNOPSIS_LINES = 3
private val PLEBZ_ROW_HEIGHT: Dp = 40.dp
private val PLEBZ_TILE_SHAPE = RoundedCornerShape(5.dp)
private val PLEBZ_CHANNEL_WIDTH: Dp = 105.dp
private val PLEBZ_SOURCE_HEADER_HEIGHT: Dp = 28.dp
private val PLEBZ_CELL_GAP: Dp = 1.5.dp
private const val NOW_PILL_ID = "plebzNowPill"
private val RULER_GAP: Dp = 8.dp
private val CELL_GAP: Dp = 4.dp
private val NOW_LINE: Dp = 2.dp
// Plebz: clean crisp hairline for the TV EPG now-line.
private val PLEBZ_NOW_LINE: Dp = 1.5.dp
// Plebz: "Ruhig" — the airings' washes of the text's ink (Plebz 2.x's v2 guide, aired a touch more than its 2 %), the
// progress line on an airing's foot, a channel's logo at most this big (they were 81 x 30).
private const val PLEBZ_WASH_PAST = 0.025f
private const val PLEBZ_WASH_FUTURE = 0.06f
private const val PLEBZ_WASH_NOW = 0.14f

/** Plebz: how far the other rows step back into the ground while a channel is picked up. */
private const val PLEBZ_ASIDE = 0.6f
private val PLEBZ_PROGRESS: Dp = 2.5.dp
private val PLEBZ_LOGO_WIDTH: Dp = 56.dp
private val PLEBZ_LOGO_HEIGHT: Dp = 20.dp
