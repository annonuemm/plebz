package com.edde746.plezy.presentation.livetv.guide

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.backend.localizedLoadErrorText
import com.edde746.plezy.input.InputKey
import com.edde746.plezy.livetv.LiveTvChannel
import com.edde746.plezy.livetv.LiveTvChannelGroup
import com.edde746.plezy.livetv.LiveTvProgram
import com.edde746.plezy.livetv.liveTvLayoutGroupKey
import com.edde746.plezy.livetv.liveTvChannelSourceKey
import com.edde746.plezy.livetv.liveTvDvr
import com.edde746.plezy.livetv.scopeKey
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.formatEpisodeLabel
import com.edde746.plezy.presentation.livetv.LiveTvGuideTab
import com.edde746.plezy.presentation.livetv.LiveTvRefreshGate
import com.edde746.plezy.presentation.livetv.LiveTvServers
import com.edde746.plezy.presentation.livetv.forEachLiveTvServer
import com.edde746.plezy.format.clockTime
import com.edde746.plezy.presentation.livetv.liveTvDuration
import com.edde746.plezy.presentation.livetv.localDay
import com.edde746.plezy.presentation.livetv.localUtcOffsetSeconds
import com.edde746.plezy.servers.childScope
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlin.math.round
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The Live TV guide's state ([GuideUiState]) and its D-pad model; the UIs map keys ([onKeyDown], [onKeyUp]) and
 * pointer gestures to it and render. What it asks of the Live TV screen comes out of [events].
 *
 * - Loading: every Live TV server once (the first of its entries) gives the window's airings and its recordings'
 *   keys. A load another one supersedes never lands; a server that fails is logged and the others show. When every
 *   server fails the guide says so ([GuideUiState.errorText]) and [retry] loads the window again.
 * - The window opens an hour before the current half hour ("now-anchored"). ◀ ▶ move it two hours, the day picker to a
 *   day (keeping its time of day) and then a time slot. Every minute the now line moves on, and a now-anchored window
 *   now has left is moved to now; a picked one never is. Coming back after half an hour or more scrolls back to now.
 * - Recording dots: a recording started or cancelled from the guide ([setRecordingOverride]) decides its airing's dot
 *   until the next load; else the grid's subscription tag; else the server's scheduled recordings and the rules' grabs
 *   that still record.
 * - On a TV ([isTv]) SELECT on an airing that is on now tunes its channel, anywhere else it opens the details; holding
 *   SELECT opens the details on an airing and the channel's menu ([GuideUiState.channelMenu]) on a channel, as the Menu
 *   key does.
 *
 * Main thread only; [close] with the Live TV screen.
 *
 * @param use24HourClock the platform's 24-hour setting ([setUse24HourClock] when it changes).
 * @param utcOffset the device time zone's offset from UTC at an instant (epoch milliseconds), in seconds.
 */
class GuideStore(
    private val servers: LiveTvServers,
    parentScope: CoroutineScope,
    appForeground: StateFlow<Boolean>,
    private val isTv: Boolean,
    private var use24HourClock: Boolean,
    private val now: () -> Instant = { Clock.System.now() },
    private val utcOffset: (Long) -> Int = ::localUtcOffsetSeconds,
) : LiveTvGuideTab {
    private val scope = parentScope.childScope()

    private var channels: List<LiveTvChannel> = emptyList()
    private var groups: List<LiveTvChannelGroup> = emptyList()
    private var favoriteKeys: Set<String> = emptySet()

    private var programs: List<LiveTvProgram> = emptyList()
    private var programsByScope: Map<String, List<LiveTvProgram>> = emptyMap()
    private var scheduledKeys: Set<String> = emptySet()
    private var recordingOverrides: Map<String, Boolean> = emptyMap()
    // Plebz: the programmes a reminder is set for ([com.edde746.plezy.livetv.reminders.programReminderKey]).
    private var remindedKeys: Set<String> = emptySet()

    // Plebz: a channel's cells, kept until something they show changes: the rows are built anew every minute and on each
    // change, for the whole lineup, while in most of them nothing began or ended.
    private class RowCells(val programs: List<LiveTvProgram>, val archiveDays: Int?, val from: Long, val until: Long, val cells: List<GuideProgramCell>)

    private val rowCells = HashMap<String, RowCells>()
    private var rowCellsOf: List<Any?>? = null

    private var isLoading = true
    private var hasLoadedOnce = false
    private var loadError: String? = null
    private var loadJob: Job? = null
    private var scheduledKeysJob: Job? = null

    private var windowStart: Long = guideNowWindowStart(nowSeconds(), utcOffset)
    private var nowWasInWindow = true

    // Whether the loaded window opens at now (the first load, Now): it scrolls to the now line. A window the user moved
    // to (±2 h, a day, a time slot) opens at its start, the time its label shows.
    private var opensAtNow = true
    private var hiddenSince: Long? = null

    /** Plebz: when the guide last looked at the clock ([followNow]). */
    private var checkedAt = nowSeconds()

    /** Plebz: when the viewer last did something in the guide: a key, or the view moved ([followPlayer]). */
    private var touchedAt = nowSeconds()

    // The part of the window the UI shows ([setView]), in points from its start; null until the UI says what it shows
    // of the window loaded last.
    private var viewStart: Double? = null
    private var viewWidth = 0.0

    private var focus = GuideFocus()
    private var hasFocus = false
    private var pendingFocus = false
    private var pendingJump: Pair<LiveTvChannel, LiveTvProgram?>? = null
    private var menu: GuideMenu? = null
    private var channelMenu: Int? = null
    private var scroll: GuideScroll? = null
    private var focusRequest = 0
    private var topRequest = 0

    // The SELECT hold: a press starts the timer; its end is a hold, a release before it a press.
    private var selectDown = false
    private var holdJob: Job? = null
    private var suppressSelectUntilUp = false

    /** The rows as last built; null when something they show changed. */
    private var rows: List<GuideRow>? = null
    /** The channels' indices in [rows]'s order; null when [rows] is. */
    private var displayOrder: List<Int>? = null
    /** The ruler's marks, with the window start, clock and language they were written for. */
    private var timeMarks: Pair<Triple<Long, Boolean, String>, List<GuideTimeMark>>? = null

    private val mutableState = MutableStateFlow(GuideUiState())
    val state: StateFlow<GuideUiState> = mutableState.asStateFlow()

    private val eventChannel = Channel<GuideEvent>(Channel.UNLIMITED)
    val events: Flow<GuideEvent> = eventChannel.receiveAsFlow()

    override val refresh: LiveTvRefreshGate = LiveTvRefreshGate(
        parentScope = scope,
        interval = 1.minutes,
        appForeground = appForeground,
        onTick = { tick() },
        onPaused = { hiddenSince = hiddenSince ?: nowSeconds() },
        onResumed = { resumed() },
        untilTick = { (60_000 - now().toEpochMilliseconds().mod(60_000L)).milliseconds },
    )

    init {
        load()
    }

    override fun setChannels(displayed: List<LiveTvChannel>, groups: List<LiveTvChannelGroup>, favoriteKeys: Set<String>) {
        val focusedKey = channels.getOrNull(focus.channelIndex)?.scopeKey
        move = null
        if (displayed != channels) programsByScope = indexGuidePrograms(programs, displayed)
        channels = displayed
        this.groups = groups
        this.favoriteKeys = favoriteKeys
        if (displayed.isNotEmpty()) refocusChannel(focusedKey)
        invalidateRows()
        publish()
    }

    /** The platform's 24-hour setting changed. */
    fun setUse24HourClock(use24HourClock: Boolean) {
        if (use24HourClock == this.use24HourClock) return
        this.use24HourClock = use24HourClock
        invalidateRows()
        publish()
    }

    /** The guide gained or lost the platform's focus. */
    fun setFocused(focused: Boolean) {
        if (focused == hasFocus) return
        if (!focused) {
            resetHold()
            // The held SELECT's release goes to whatever took the focus: the next press here is a new one.
            suppressSelectUntilUp = false
        }
        hasFocus = focused
        publish()
    }

    /**
     * The UI shows the window from [start] points across the grid, [width] wide (the airings' sideways scroll and its
     * viewport). The day pill and the time beside it name what is in view ([GuideUiState.dayLabel]).
     */
    fun setView(start: Double, width: Double) {
        if (start == viewStart && width == viewWidth) return
        touchedAt = nowSeconds()
        val before = labels(nowSeconds())
        viewStart = start
        viewWidth = width
        if (labels(nowSeconds()) != before) publish()
    }

    /**
     * Puts the D-pad focus on the first channel (the day picker without channels) and asks for the platform's focus;
     * while a window loads, once it has. The UI calls it in keyboard or D-pad mode as focus enters the guide.
     */
    fun focusContent() {
        if (isLoading) {
            pendingFocus = true
            return
        }
        pendingFocus = false
        focus = if (channels.isNotEmpty()) {
            // Plebz: in sight, too: another group kept the list where the last one was left, its first channel above the
            // view (the user, 2027-01-01). Apart from [scroll], whose way to now must not be lost to it.
            topRequest++
            GuideFocus(zone = GuideZone.GRID, channelIndex = 0, column = GuideColumn.CHANNEL)
        } else {
            GuideFocus(zone = GuideZone.TIME_NAV, timeNavItem = GuideTimeNavItem.DAY)
        }
        focusRequest++
        publish()
    }

    /**
     * Puts the D-pad focus on the time choices' [item] and asks for the platform's focus: where the time choices sit
     * beside the screen's tab chips and actions, Right from the last chip and Left from the first action come to them.
     */
    fun focusTimeNav(item: GuideTimeNavItem) {
        pendingFocus = false
        focus = focus.copy(zone = GuideZone.TIME_NAV, timeNavItem = item)
        focusRequest++
        publish()
    }

    override fun jumpToChannel(channel: LiveTvChannel) {
        if (isLoading) {
            pendingJump = channel to null
            return
        }
        val index = channelIndex(channel) ?: return
        focus = GuideFocus(zone = GuideZone.GRID, channelIndex = index, column = GuideColumn.CHANNEL)
        focusRequest++
        requestScroll(index, null)
        publish()
    }

    override fun followPlayer(channel: LiveTvChannel) {
        val index = channelIndex(channel) ?: return
        val now = nowSeconds()
        // After long watching the guide is back at now, wherever it was left; not on an airing over by then: that one
        // was played from the archive.
        val watchedLong = now - touchedAt >= REALIGN_AFTER_SECONDS && focus.program?.endsAt?.let { it <= touchedAt } != true
        val toNow = watchedLong && !isLoading
        val inWindow = opensAtNow && guideWindowContains(windowStart, now) && GuideLayout.GRID_WIDTH - guideOffsetAt(now, windowStart) >= viewWidth
        val airing = if (focus.column == GuideColumn.PROGRAM) {
            // The airing the cursor is on, when it is this row's; else what the row has on now.
            focus.program?.takeIf { focus.channelIndex == index && !toNow } ?: guideCurrentProgram(programsOf(index), now)
        } else {
            null
        }
        focus = GuideFocus(
            zone = GuideZone.GRID,
            channelIndex = index,
            column = if (airing != null) GuideColumn.PROGRAM else GuideColumn.CHANNEL,
            program = airing,
        )
        pendingFocus = false
        if (toNow) invalidateRows()
        requestScroll(index, if (toNow && inWindow) GuideHorizontalScroll.ToNow(guideOffsetAt(now, windowStart)) else null)
        publish()
        // Another day or time, or too little left of the window.
        if (toNow && !inWindow) jumpToNow()
    }

    /** Outside the window, the window moves to start one slot before the half hour [program] begins in, and loads first. */
    override fun jumpToProgram(channel: LiveTvChannel, program: LiveTvProgram) {
        if (isLoading) {
            pendingJump = channel to program
            return
        }
        val index = channelIndex(channel) ?: return
        val begin = program.beginsAt
        val end = program.endsAt ?: begin
        if (begin != null && !(end != null && begin < windowStart + GuideLayout.WINDOW_SECONDS && end > windowStart)) {
            pendingJump = channel to program
            setWindow(guideAiringWindowStart(begin, utcOffset))
            return
        }
        // The search's airings come from its own fetch: the block is the loaded airing with the same start.
        val target = programsOf(index).firstOrNull { it.beginsAt == program.beginsAt }
        focus = GuideFocus(
            zone = GuideZone.GRID,
            channelIndex = index,
            column = if (target != null) GuideColumn.PROGRAM else GuideColumn.CHANNEL,
            program = target,
        )
        focusRequest++
        requestScroll(index, target?.let { GuideHorizontalScroll.ToProgram(blockLeft(it)) })
        publish()
    }

    /**
     * A recording of [program] was started ([scheduled]) or cancelled from the guide: its dot follows until the next
     * load, whatever the server's lists say meanwhile. The scheduled recordings are asked for again.
     */
    /** Plebz: the reminders set ([com.edde746.plezy.livetv.reminders.ProgramReminders]): their programmes show a bell. */
    fun setReminded(keys: Set<String>) {
        if (keys == remindedKeys) return
        remindedKeys = keys
        invalidateRows()
        publish()
    }

    fun setRecordingOverride(program: LiveTvProgram, scheduled: Boolean) {
        val keys = guideRecordingKeys(program)
        if (keys.isNotEmpty()) {
            recordingOverrides = recordingOverrides + keys.associateWith { scheduled }
            invalidateRows()
            publish()
        }
        refreshScheduledKeys()
    }

    /** A key went down ([repeat]: the platform's auto-repeat). Returns whether the guide used it. */
    fun onKeyDown(key: InputKey, repeat: Boolean = false): Boolean = onKey(key, if (repeat) KeyPhase.REPEAT else KeyPhase.DOWN)

    /** A key came up. Platforms without key-ups (a tvOS press) send a key-down, then its key-up. */
    fun onKeyUp(key: InputKey): Boolean = onKey(key, KeyPhase.UP)

    /** A click or tap on the time navigation's [item]: ◀ ▶ move the window, the day pill opens the day picker. */
    fun selectTimeNav(item: GuideTimeNavItem) {
        when (item) {
            GuideTimeNavItem.EARLIER -> shiftWindow(-GuideLayout.SHIFT_HOURS)
            GuideTimeNavItem.DAY -> openDayMenu()
            GuideTimeNavItem.LATER -> shiftWindow(GuideLayout.SHIFT_HOURS)
        }
    }

    /** A click or tap on [channelIndex]'s channel cell tunes it. */
    fun tapChannel(channelIndex: Int) {
        channels.getOrNull(channelIndex)?.let { emit(GuideEvent.Tune(it)) }
    }

    /** A long press, a secondary click, a held SELECT (TV) or the Menu key on [channelIndex]'s channel cell opens its menu. */
    fun openChannelMenu(channelIndex: Int) {
        if (channels.getOrNull(channelIndex) == null) return
        channelMenu = channelIndex
        publish()
    }

    /** The channel's menu closed, picked from or not: the guide takes the focus back. */
    fun dismissChannelMenu() {
        if (channelMenu == null) return
        channelMenu = null
        focusRequest++
        publish()
    }

    // Plebz: a channel moved within its group (or, [acrossGroups], within the favourites shown) from its own menu, without
    // the management sheet (the user, 2027-01-01). Only among the channels of its source, as the rows stand by source.

    /**
     * A channel on the move: [slots] are the indices it can take, [sourceSlots] its source's, whose rows stand together;
     * [channels] and [groups] the guide's before it.
     */
    private class Move(val slots: List<Int>, val sourceKey: String, val sourceSlots: List<Int>, val channels: List<LiveTvChannel>, val groups: List<LiveTvChannelGroup>)

    private var move: Move? = null

    private fun moveOf(channelIndex: Int, acrossGroups: Boolean): Move? {
        val channel = channels.getOrNull(channelIndex) ?: return null
        val source = liveTvChannelSourceKey(channel)
        val group = liveTvLayoutGroupKey(channel)
        val sourceSlots = channels.indices.filter { liveTvChannelSourceKey(channels[it]) == source }
        val slots = if (acrossGroups) sourceSlots else sourceSlots.filter { liveTvLayoutGroupKey(channels[it]) == group }
        return Move(slots, source, sourceSlots, channels, groups)
    }

    /** Where [channelIndex]'s channel stands among those it can be moved among. */
    fun channelPlace(channelIndex: Int, acrossGroups: Boolean): GuideChannelPlace? =
        moveOf(channelIndex, acrossGroups)?.let { GuideChannelPlace(it.slots.indexOf(channelIndex), it.slots.size) }

    /** Picks [channelIndex]'s channel up: Up and Down move it, SELECT puts it down and keeps the order, Back undoes it. */
    fun liftChannel(channelIndex: Int, acrossGroups: Boolean) {
        val lifted = moveOf(channelIndex, acrossGroups) ?: return
        channelMenu = null
        focus = focus.copy(zone = GuideZone.GRID, column = GuideColumn.CHANNEL, channelIndex = channelIndex, program = null, anchorTime = null)
        move = lifted
        focusRequest++
        publish()
    }

    /** Moves [channelIndex]'s channel to [position] among its own at once (its menu's To the top, Up, Down). */
    fun moveChannelTo(channelIndex: Int, position: Int, acrossGroups: Boolean) {
        val moved = moveOf(channelIndex, acrossGroups) ?: return
        if (position !in moved.slots.indices) return
        channelMenu = null
        focus = focus.copy(zone = GuideZone.GRID, column = GuideColumn.CHANNEL, channelIndex = channelIndex, program = null, anchorTime = null)
        move = moved
        place(position)
        focusRequest++
        putDown()
    }

    /** The channel on the move, which has the focus, goes to [position]; those between close up. */
    private fun place(position: Int) {
        val moving = move ?: return
        val from = moving.slots.indexOf(focus.channelIndex)
        if (from < 0 || position == from || position !in moving.slots.indices) return
        val order = moving.slots.mapTo(ArrayList()) { channels[it] }
        order.add(position, order.removeAt(from))
        channels = channels.toMutableList().also { list -> moving.slots.forEachIndexed { at, slot -> list[slot] = order[at] } }
        groups = groups.map { if (it.key == moving.sourceKey) it.copy(channels = moving.sourceSlots.map(channels::get)) else it }
        focus = focus.copy(channelIndex = moving.slots[position])
        invalidateRows()
        requestScroll(focus.channelIndex, null)
    }

    private fun putDown() {
        val moved = move ?: return
        move = null
        if (channels != moved.channels) emit(GuideEvent.MoveChannel(channels[focus.channelIndex], moved.slots.map(channels::get)))
        publish()
    }

    private fun undoMove() {
        val moved = move ?: return
        val key = channels.getOrNull(focus.channelIndex)?.scopeKey
        move = null
        channels = moved.channels
        groups = moved.groups
        refocusChannel(key)
        invalidateRows()
        requestScroll(focus.channelIndex, null)
        publish()
    }

    /** The keys while a channel is picked up: every one is the guide's, none leaves it. */
    private fun moveKey(key: InputKey, phase: KeyPhase) {
        val moving = move ?: return
        when (key) {
            InputKey.UP, InputKey.DOWN -> if (phase != KeyPhase.UP) {
                place(moving.slots.indexOf(focus.channelIndex) + if (key == InputKey.UP) -1 else 1)
                publish()
            }
            InputKey.SELECT -> if (phase == KeyPhase.DOWN) {
                // Its release is no press on the channel.
                suppressSelectUntilUp = true
                putDown()
            }
            InputKey.BACK, InputKey.ESCAPE -> if (phase == KeyPhase.UP) undoMove()
            else -> Unit
        }
    }

    /** Adds [channelIndex]'s channel to the favourites or takes it off (its menu's Favorite, the F key). */
    fun toggleFavorite(channelIndex: Int) {
        channels.getOrNull(channelIndex)?.let { emit(GuideEvent.ToggleFavorite(it)) }
    }

    /** A click or tap on [program]'s block on [channelIndex]'s row: on a TV an airing on now tunes, else its details. */
    fun tapProgram(channelIndex: Int, program: LiveTvProgram) {
        channels.getOrNull(channelIndex)?.let { activate(it, program) }
    }

    /** A long press or secondary click on [program]'s block opens its details. */
    fun longPressProgram(channelIndex: Int, program: LiveTvProgram) {
        channels.getOrNull(channelIndex)?.let { emit(GuideEvent.ShowDetails(it, program)) }
    }

    /** Opens the day picker ([GuideMenu.Days]). */
    fun openDayMenu() {
        menu = GuideMenu.Days(dayChoices())
        publish()
    }

    /** The day picker's choices: "Now", then today and the days after it; selected, "Now" on the live window, else its day. */
    fun dayChoices(): List<GuideDayChoice> {
        val today = localDay(nowSeconds() * 1000, utcOffset)
        val windowDay = localDay(windowStart * 1000, utcOffset)
        // Plebz: the past days the deepest archive among the channels reaches (IPTV catch-up), as in Plebz 2.x.
        val back = channels.maxOfOrNull { it.catchupDays ?: 0 }?.coerceIn(0, GUIDE_PICKER_DAYS) ?: 0
        return listOf(GuideDayChoice(T.liveTv.now, null, opensAtNow)) +
            (today - back until today + GUIDE_PICKER_DAYS).map { GuideDayChoice(guideDayLabel(it, nowSeconds(), utcOffset), it, !opensAtNow && it == windowDay) }
    }

    /** A day picked: "Now" goes back to the live window; a day applies at once and offers its time slots. */
    fun pickDay(choice: GuideDayChoice) {
        val day = choice.epochDay
        if (day == null) {
            closeMenu()
            jumpToNow()
            return
        }
        setWindow(guideDayWindowStart(windowStart, day, utcOffset))
        menu = GuideMenu.Slots(day, choice.label.uppercase(), guideTimeSlots())
        publish()
    }

    /** A time slot picked on the slots menu: the window starts at its hour of that day. */
    fun pickSlot(slot: GuideTimeSlot) {
        val slots = menu as? GuideMenu.Slots ?: return
        pickSlot(slots.epochDay, slot)
    }

    /** A time slot of [epochDay] picked from its day's submenu (Apple TV): the window starts at its hour of that day. */
    fun pickSlot(epochDay: Long, slot: GuideTimeSlot) {
        closeMenu()
        setWindow(guideSlotWindowStart(epochDay, slot.hour, utcOffset))
    }

    /** The slots menu's back entry: the day picker again. */
    fun backToDays() = openDayMenu()

    /** The menu closed without a pick: a day picked before stays. */
    fun dismissMenu() = closeMenu()

    fun close() {
        scope.cancel()
        eventChannel.close()
    }

    private fun onKey(key: InputKey, phase: KeyPhase): Boolean {
        touchedAt = nowSeconds()
        if (key == InputKey.SELECT && suppressSelectUntilUp) {
            if (phase == KeyPhase.UP) {
                suppressSelectUntilUp = false
                resetHold()
            }
            return true
        }
        if (move != null) {
            moveKey(key, phase)
            return true
        }
        if (key == InputKey.BACK || key == InputKey.ESCAPE) {
            if (phase == KeyPhase.UP) {
                if (focus.zone == GuideZone.GRID && focus.column == GuideColumn.PROGRAM) {
                    // Plebz: from an airing to its row's channel first (the user's call, 2026-12-28).
                    focus = focus.copy(column = GuideColumn.CHANNEL, program = null, anchorTime = null)
                    publish()
                } else if (focus.zone == GuideZone.GRID) {
                    focus = focus.copy(zone = GuideZone.TIME_NAV, timeNavItem = GuideTimeNavItem.DAY)
                    publish()
                } else {
                    emit(GuideEvent.Back)
                }
            }
            return true
        }
        if (isTv && key == InputKey.SELECT) {
            programTarget()?.let { (channel, program) ->
                val owner = focus.channelIndex
                val identity = guideAiringIdentity(channel, program)
                return holdSelect(
                    phase,
                    isOwnerActive = { programTarget()?.let { guideAiringIdentity(it.first, it.second) } == identity && focus.channelIndex == owner },
                    onPress = { activate(channel, program) },
                    onHold = { emit(GuideEvent.ShowDetails(channel, program)) },
                )
            }
            channelTarget()?.let { channel ->
                val owner = focus.channelIndex
                return holdSelect(
                    phase,
                    isOwnerActive = { channelTarget() != null && focus.channelIndex == owner },
                    onPress = { emit(GuideEvent.Tune(channel)) },
                    onHold = { openChannelMenu(owner) },
                )
            }
        }
        if (key == InputKey.MENU) {
            programTarget()?.let { (channel, program) ->
                if (phase == KeyPhase.UP) return false
                resetHold()
                emit(GuideEvent.ShowDetails(channel, program))
                return true
            }
            // Once per press: a held key's repeats land on the menu that opened.
            channelTarget()?.let {
                if (phase == KeyPhase.DOWN) openChannelMenu(focus.channelIndex)
                return true
            }
        }
        if (phase == KeyPhase.UP) return false
        return if (focus.zone == GuideZone.TIME_NAV) timeNavKey(key) else gridKey(key)
    }

    private fun timeNavKey(key: InputKey): Boolean {
        direction(key)?.let {
            move(it)
            return true
        }
        if (key != InputKey.SELECT) return false
        // The day picker opens on this key-down: its menu must not take the same press's key-up as a pick.
        selectTimeNav(focus.timeNavItem)
        return true
    }

    private fun gridKey(key: InputKey): Boolean {
        direction(key)?.let {
            move(it)
            return true
        }
        when (key) {
            InputKey.SELECT -> {
                val channel = channels.getOrNull(focus.channelIndex) ?: return true
                val program = focus.program
                if (focus.column == GuideColumn.CHANNEL) {
                    emit(GuideEvent.Tune(channel))
                } else if (program != null) {
                    activate(channel, program)
                }
                return true
            }
            InputKey.F -> {
                if (focus.column != GuideColumn.CHANNEL) return false
                toggleFavorite(focus.channelIndex)
                return true
            }
            else -> return false
        }
    }

    private fun move(direction: GuideDirection) {
        val result = guideMove(focus, direction, grid())
        focus = result.focus
        result.exit?.let(::emit)
        if (result.scrollToRow || result.scrollToProgram != null) {
            requestScroll(
                focus.channelIndex.takeIf { result.scrollToRow },
                result.scrollToProgram?.let { GuideHorizontalScroll.ToProgram(blockLeft(it)) },
            )
        }
        publish()
    }

    private fun holdSelect(phase: KeyPhase, isOwnerActive: () -> Boolean, onPress: () -> Unit, onHold: () -> Unit): Boolean {
        when (phase) {
            KeyPhase.DOWN -> if (!selectDown) {
                // Some platforms repeat a held key as more key-downs: only the first one starts the hold.
                selectDown = true
                holdJob?.cancel()
                holdJob = scope.launch {
                    delay(SELECT_HOLD_MILLIS)
                    holdJob = null
                    if (!isOwnerActive() || !selectDown) return@launch
                    resetHold()
                    suppressSelectUntilUp = true
                    onHold()
                }
            }
            KeyPhase.REPEAT -> Unit
            KeyPhase.UP -> {
                val pressed = holdJob != null && selectDown
                resetHold()
                if (pressed) onPress()
            }
        }
        return true
    }

    private fun resetHold() {
        holdJob?.cancel()
        holdJob = null
        selectDown = false
    }

    private fun activate(channel: LiveTvChannel, program: LiveTvProgram) {
        emit(if (isTv && program.isAiringAt(nowSeconds())) GuideEvent.Tune(channel) else GuideEvent.ShowDetails(channel, program))
    }

    private fun programTarget(): Pair<LiveTvChannel, LiveTvProgram>? {
        if (focus.zone != GuideZone.GRID || focus.column != GuideColumn.PROGRAM) return null
        val program = focus.program ?: return null
        return channels.getOrNull(focus.channelIndex)?.let { it to program }
    }

    private fun channelTarget(): LiveTvChannel? {
        if (focus.zone != GuideZone.GRID || focus.column != GuideColumn.CHANNEL) return null
        return channels.getOrNull(focus.channelIndex)
    }

    private fun closeMenu() {
        menu = null
        focusRequest++
        publish()
    }

    private fun shiftWindow(hours: Int) = setWindow(windowStart + hours * 3600L)

    private fun jumpToNow() {
        windowStart = guideNowWindowStart(nowSeconds(), utcOffset)
        nowWasInWindow = true
        opensAtNow = true
        invalidateRows()
        load()
    }

    /** Moves the window to [start] and loads it. Now-anchored only when now falls in it. */
    private fun setWindow(start: Long) {
        windowStart = start
        nowWasInWindow = guideWindowContains(start, nowSeconds())
        opensAtNow = false
        invalidateRows()
        load()
    }

    /** Loads the window again after [GuideUiState.errorText]. */
    fun retry() {
        if (!isLoading) load()
    }

    private fun load() {
        loadJob?.cancel()
        isLoading = true
        loadError = null
        viewStart = null
        publish()
        val from = Instant.fromEpochSeconds(windowStart)
        val to = Instant.fromEpochSeconds(windowStart + GuideLayout.WINDOW_SECONDS)
        // Undispatched: the first server's request goes out now, so a load a later one supersedes was still asked for.
        // The job is in place before it runs, as a load answered at once may start the next one (a search jump).
        val job = SupervisorJob(scope.coroutineContext[Job])
        loadJob = job
        scope.launch(job, start = CoroutineStart.UNDISPATCHED) {
            val loaded = mutableListOf<LiveTvProgram>()
            val keys = HashSet<String>()
            var tried = 0
            var failures = 0
            var firstFailure: Exception? = null
            servers.forEachLiveTvServer(
                onError = { _, entry, error ->
                    Log.e(TAG, error) { "Failed to load programs from server ${entry.serverId.value}" }
                    failures++
                    if (firstFailure == null) firstFailure = error
                },
            ) { client, entry ->
                tried++
                loaded += client.liveTv.fetchSchedule(from, to)
                addScheduledKeys(client, entry.serverId.value, keys)
            }
            val failure = firstFailure
            if (failure != null && failures == tried) {
                isLoading = false
                loadError = localizedLoadErrorText(failure, T.liveTv.guide)
                publish()
            } else {
                commit(loaded, keys)
            }
        }
        job.complete()
    }

    private fun commit(loaded: List<LiveTvProgram>, keys: Set<String>) {
        programs = loaded
        programsByScope = indexGuidePrograms(loaded, channels)
        scheduledKeys = keys
        recordingOverrides = emptyMap()
        isLoading = false
        hasLoadedOnce = true
        invalidateRows()
        // A focused airing moves to the fresh list's copy of it, or, when the list lacks it, to what its row has on now.
        val focused = focus.program
        if (focus.zone == GuideZone.GRID && focus.column == GuideColumn.PROGRAM && focused != null) {
            val fresh = loaded.firstOrNull { it == focused }
            focus = if (fresh != null) {
                focus.copy(program = fresh)
            } else {
                val current = guideCurrentProgram(programsOf(focus.channelIndex), nowSeconds())
                focus.copy(column = if (current != null) GuideColumn.PROGRAM else GuideColumn.CHANNEL, program = current, anchorTime = null)
            }
        }
        // A search jump asked for during the load wins over the scroll to now and a focus request.
        val jump = pendingJump
        pendingJump = null
        if (jump != null) {
            pendingFocus = false
            publish()
            val (channel, program) = jump
            if (program != null) jumpToProgram(channel, program) else jumpToChannel(channel)
            return
        }
        if (opensAtNow) scrollToNow() else requestScroll(null, GuideHorizontalScroll.ToProgram(0.0))
        if (pendingFocus) focusContent() else publish()
    }

    private fun refreshScheduledKeys() {
        scheduledKeysJob?.cancel()
        scheduledKeysJob = scope.launch {
            val keys = HashSet<String>()
            servers.forEachLiveTvServer { client, entry -> addScheduledKeys(client, entry.serverId.value, keys) }
            scheduledKeys = keys
            invalidateRows()
            publish()
        }
    }

    /** [client]'s scheduled recordings and its rules' grabs that still record; either failing is logged and skipped. */
    private suspend fun addScheduledKeys(client: MediaBackend, serverId: String, keys: MutableSet<String>) {
        val dvr = client.liveTvDvr ?: return
        try {
            dvr.fetchScheduledRecordings().forEach { keys += guideRecordingKeys(it, serverId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, e) { "Failed to load scheduled recordings for $serverId" }
        }
        try {
            dvr.fetchRecordingRules(includeGrabs = true, includeStorage = false).forEach { rule ->
                rule.grabOperations.forEach { keys += guideRecordingKeys(it, serverId) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, e) { "Failed to load active recording grabs for $serverId" }
        }
    }

    /** Every minute: the now line moves, and a now-anchored window now has left moves to now. */
    private fun tick() {
        if (!isLoading && nowWasInWindow && !guideWindowContains(windowStart, nowSeconds())) {
            jumpToNow()
            return
        }
        invalidateRows()
        if (followNow()) return
        publish()
    }

    /**
     * Plebz: the guide keeps to the time of day while nobody moves it, above all under the full-screen player, where it
     * stays laid out for hours: a cursor on what was on air goes on to what is on now, and every half hour the view goes
     * on with the now line it shows. A viewer looking elsewhere (an airing later or over, another day, a menu) is left
     * alone. Whether the window itself moved on (it loads and publishes), as too little of what is ahead was left in it.
     */
    private fun followNow(): Boolean {
        val before = checkedAt
        val now = nowSeconds()
        checkedAt = now
        if (isLoading || !opensAtNow || menu != null || channelMenu != null) return false
        val focused = focus.program?.takeIf { focus.zone == GuideZone.GRID && focus.column == GuideColumn.PROGRAM }
        if (focused != null && !focused.isAiringAt(before)) return false
        if (focused != null && !focused.isAiringAt(now)) {
            val current = guideCurrentProgram(programsOf(focus.channelIndex), now)
            focus = focus.copy(column = if (current != null) GuideColumn.PROGRAM else GuideColumn.CHANNEL, program = current, anchorTime = null)
        }
        // Until the UI says how much it shows there is nothing to keep in view.
        if (viewWidth <= 0.0 || !showsNow(before) || !guideWindowContains(windowStart, now)) return false
        if ((now - windowStart) / GuideLayout.SLOT_SECONDS == (before - windowStart) / GuideLayout.SLOT_SECONDS) return false
        if (GuideLayout.GRID_WIDTH - guideOffsetAt(now, windowStart) < viewWidth) {
            jumpToNow()
            return true
        }
        scrollToNow()
        return false
    }

    /** Back on screen: the recordings again; a stale now-anchored window to now, else after a long absence the view. */
    private fun resumed() {
        refreshScheduledKeys()
        val hidden = hiddenSince
        hiddenSince = null
        // A load under way ends with a scroll to now.
        if (isLoading) return
        val nowSeconds = nowSeconds()
        val nowInWindow = guideWindowContains(windowStart, nowSeconds)
        if (nowWasInWindow && !nowInWindow) {
            jumpToNow()
        } else if (nowInWindow && hidden != null && nowSeconds - hidden >= REALIGN_AFTER_SECONDS) {
            // Plebz: the cursor too.
            if (followNow()) return
            scrollToNow()
            publish()
        } else {
            invalidateRows()
            if (!followNow()) publish()
        }
    }

    private fun scrollToNow() = requestScroll(null, GuideHorizontalScroll.ToNow(guideOffsetAt(nowSeconds(), windowStart)))

    private fun requestScroll(channelIndex: Int?, horizontal: GuideHorizontalScroll?) {
        val id = (scroll?.id ?: 0) + 1
        scroll = GuideScroll(id, channelIndex?.let { guideRowTop(currentRows(), it) }, horizontal)
    }

    private fun emit(event: GuideEvent) {
        eventChannel.trySend(event)
    }

    private fun channelIndex(channel: LiveTvChannel): Int? = channels.indexOfFirst { it.scopeKey == channel.scopeKey }.takeIf { it >= 0 }

    private fun programsOf(channelIndex: Int): List<LiveTvProgram> =
        channels.getOrNull(channelIndex)?.let { programsByScope[it.scopeKey] }.orEmpty()

    /**
     * After the channel list changed, the focus follows the channel [focusedKey] it was on (or keeps its row, clamped,
     * when that channel left), and a focused airing stays only when that row has it, else what the row has on now.
     */
    private fun refocusChannel(focusedKey: String?) {
        val index = channels.indexOfFirst { it.scopeKey == focusedKey }.takeIf { it >= 0 }
            ?: focus.channelIndex.coerceAtMost(channels.lastIndex)
        val focused = focus.program
        focus = if (focus.column != GuideColumn.PROGRAM || focused == null || focused in programsOf(index)) {
            focus.copy(channelIndex = index)
        } else {
            val current = guideCurrentProgram(programsOf(index), nowSeconds())
            focus.copy(channelIndex = index, column = if (current != null) GuideColumn.PROGRAM else GuideColumn.CHANNEL, program = current, anchorTime = null)
        }
    }

    private fun grid(): GuideGrid = GuideGrid(
        channels = channels,
        displayOrder = currentDisplayOrder(),
        windowStart = windowStart,
        viewTime = viewTime(nowSeconds()),
        programs = { programsByScope[it.scopeKey].orEmpty() },
    )

    private fun blockLeft(program: LiveTvProgram): Double {
        val end = windowStart + GuideLayout.WINDOW_SECONDS
        return guideOffsetAt((program.beginsAt ?: windowStart).coerceIn(windowStart, end), windowStart)
    }

    private fun nowSeconds(): Long = now().epochSeconds

    private fun invalidateRows() {
        rows = null
        displayOrder = null
    }

    private fun currentRows(): List<GuideRow> = rows ?: buildRows().also { rows = it }

    private fun currentDisplayOrder(): List<Int> =
        displayOrder ?: currentRows().mapNotNull { (it as? GuideRow.Channel)?.channelIndex }.also { displayOrder = it }

    private fun currentTimeMarks(): List<GuideTimeMark> {
        val key = Triple(windowStart, use24HourClock, T.locale)
        timeMarks?.let { (madeFor, marks) -> if (madeFor == key) return marks }
        return guideTimeMarks(windowStart, use24HourClock, utcOffset).also { timeMarks = key to it }
    }

    private fun cells(channel: LiveTvChannel, nowSeconds: Long): List<GuideProgramCell> {
        val programs = programsByScope[channel.scopeKey].orEmpty()
        val archiveDays = channel.catchupDays
        rowCells[channel.scopeKey]
            ?.takeIf { it.programs === programs && it.archiveDays == archiveDays && nowSeconds >= it.from && nowSeconds < it.until }
            ?.let { return it.cells }
        val cells = programs.mapNotNull { cell(it, nowSeconds, archiveDays, channel.scopeKey) }
        // The next moment a cell's [GuideTiming] changes: an airing begins, ends, or leaves the archive.
        var until = Long.MAX_VALUE
        fun at(moment: Long?) {
            if (moment != null && moment > nowSeconds && moment < until) until = moment
        }
        for (program in programs) {
            at(program.beginsAt)
            at(program.endsAt)
            at(program.endsAt?.plus(1))
            if (archiveDays != null) at(program.beginsAt?.plus(archiveDays * 86_400L + 1))
        }
        rowCells[channel.scopeKey] = RowCells(programs, archiveDays, nowSeconds, until, cells)
        return cells
    }

    private fun buildRows(): List<GuideRow> {
        val nowSeconds = nowSeconds()
        val of = listOf(windowStart, use24HourClock, T.locale, scheduledKeys, recordingOverrides, remindedKeys)
        if (of != rowCellsOf) {
            rowCells.clear()
            rowCellsOf = of
        }
        val indexByScope = HashMap<String, Int>()
        channels.forEachIndexed { index, channel -> indexByScope.getOrPut(channel.scopeKey) { index } }
        fun row(channel: LiveTvChannel): GuideRow.Channel = GuideRow.Channel(
            channel = channel,
            channelIndex = indexByScope[channel.scopeKey] ?: 0,
            isFavorite = channel.scopeKey in favoriteKeys,
            programs = cells(channel, nowSeconds),
        )
        if (groups.size <= 1) return channels.map(::row)
        return groups.flatMap { group -> listOf(GuideRow.SourceHeader(group.label)) + group.channels.map(::row) }
    }

    // Plebz: every row is built anew on each change, a whole lineup's starts formatted again; most share their start
    // (the hour, the half hour), and on the box formatting them was most of the way back from the player (2026-12-18).
    private val startTexts = HashMap<Long, String>()
    private var startTextsClock: Boolean? = null

    private fun startText(at: Long): String {
        if (startTextsClock != use24HourClock || startTexts.size > START_TEXTS_KEPT) {
            startTexts.clear()
            startTextsClock = use24HourClock
        }
        return startTexts.getOrPut(at) { clockTime(at, use24HourClock, utcOffset) }
    }

    private fun cell(program: LiveTvProgram, nowSeconds: Long, archiveDays: Int? = null, channelScope: String? = null): GuideProgramCell? {
        val end = windowStart + GuideLayout.WINDOW_SECONDS
        val begins = (program.beginsAt ?: windowStart).coerceIn(windowStart, end)
        val ends = (program.endsAt ?: end).coerceIn(windowStart, end)
        if (ends <= begins) return null
        val left = guideOffsetAt(begins, windowStart)
        val show = program.grandparentTitle
        val season = program.parentIndex
        val episode = program.index
        val start = program.beginsAt?.let(::startText)
        return GuideProgramCell(
            program = program,
            left = left,
            width = maxOf(guideOffsetAt(ends, windowStart) - left, GuideLayout.MIN_BLOCK_WIDTH),
            title = show ?: program.title,
            subtitle = show?.let { formatEpisodeLabel(season, episode, program.title) },
            timeText = start?.let { "$it · ${liveTvDuration(program.durationMinutes)}" },
            startText = start,
            isRecordingScheduled = guideIsRecordingScheduled(program, recordingOverrides, scheduledKeys),
            isPremiere = program.premiere == true,
            isReminded = channelScope != null && program.beginsAt?.let {
                com.edde746.plezy.livetv.reminders.programReminderKey(channelScope, it) in remindedKeys
            } == true,
            timing = when {
                // Plebz: an aired programme whose start the channel's archive still holds.
                program.endsAt.let { it != null && it < nowSeconds } && archiveDays != null &&
                    program.beginsAt.let { it != null && it >= nowSeconds - archiveDays * 86_400L } -> GuideTiming.ARCHIVED
                program.endsAt.let { it != null && it < nowSeconds } -> GuideTiming.PAST
                program.isAiringAt(nowSeconds) -> GuideTiming.AIRING
                else -> GuideTiming.FUTURE
            },
        )
    }

    /**
     * The day pill's label and the time beside it: "Now" alone while the live window shows now; else the day and time of
     * the half hour nearest the view's start ([viewSlotStart]).
     */
    private fun labels(nowSeconds: Long): Pair<String, String?> {
        if (opensAtNow && showsNow(nowSeconds)) return T.liveTv.now to null
        val shown = viewSlotStart()
        return guideDayLabel(localDay(shown * 1000, utcOffset), nowSeconds, utcOffset) to clockTime(shown, use24HourClock, utcOffset)
    }

    /**
     * The start of the half hour nearest the view's start. Until the UI says what it shows, the window shows where it
     * opens: the live window now, any other its start.
     */
    private fun viewSlotStart(): Long {
        val lastSlot = (GuideLayout.WINDOW_SECONDS / GuideLayout.SLOT_SECONDS - 1).toInt()
        val slot = viewStart?.let { round(it / GuideLayout.SLOT_WIDTH).toInt().coerceIn(0, lastSlot) } ?: 0
        return windowStart + slot * GuideLayout.SLOT_SECONDS
    }

    /** Whether the view shows now; until the UI says what it shows, whether the window opens on now. */
    private fun showsNow(nowSeconds: Long): Boolean {
        val start = viewStart ?: return opensAtNow && guideWindowContains(windowStart, nowSeconds)
        return guideWindowContains(windowStart, nowSeconds) && guideOffsetAt(nowSeconds, windowStart) in start..start + viewWidth
    }

    /** The time in view: now while the view shows it, else the half hour nearest the view's start. */
    private fun viewTime(nowSeconds: Long): Long = if (showsNow(nowSeconds)) nowSeconds else viewSlotStart()

    private fun publish() {
        val nowSeconds = nowSeconds()
        val end = windowStart + GuideLayout.WINDOW_SECONDS
        // The live window names itself by its pick, "Now", while it shows now: it opens on now, an hour after its start,
        // which may be the day before (11:00 PM on a guide opened at 12:15 AM).
        val (dayLabel, timeLabel) = labels(nowSeconds)
        mutableState.value = GuideUiState(
            windowStart = windowStart,
            now = nowSeconds,
            dayLabel = dayLabel,
            timeLabel = timeLabel,
            timeMarks = currentTimeMarks(),
            rows = currentRows(),
            // The line moves by whole minutes.
            nowOffset = if (nowSeconds < windowStart || nowSeconds > end) null else guideOffsetAt(windowStart + (nowSeconds - windowStart) / 60 * 60, windowStart),
            isLoading = isLoading,
            hasLoadedOnce = hasLoadedOnce,
            errorText = loadError,
            focus = focus,
            hasFocus = hasFocus,
            menu = menu,
            channelMenu = channelMenu,
            scroll = scroll,
            focusRequest = focusRequest,
            topRequest = topRequest,
            lifted = focus.channelIndex.takeIf { move != null },
        )
    }

    private fun direction(key: InputKey): GuideDirection? = when (key) {
        InputKey.UP -> GuideDirection.UP
        InputKey.DOWN -> GuideDirection.DOWN
        InputKey.LEFT -> GuideDirection.LEFT
        InputKey.RIGHT -> GuideDirection.RIGHT
        else -> null
    }

    private enum class KeyPhase { DOWN, REPEAT, UP }

    private companion object {
        const val TAG = "LiveTvGuide"
        const val SELECT_HOLD_MILLIS = 500L

        /** How long the guide must have been away before coming back scrolls it to now. */
        const val REALIGN_AFTER_SECONDS = 30 * 60L
    }
}

/** Plebz: the start times [GuideStore] keeps formatted, a few days of a large lineup's. */
private const val START_TEXTS_KEPT = 20_000
