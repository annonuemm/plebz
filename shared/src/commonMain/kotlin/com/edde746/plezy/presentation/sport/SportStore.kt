package com.edde746.plezy.presentation.sport

// Plebz: the Sport destination's state, ported from Plebz 2.x's lib/screens/sport/sport_screen.dart and
// sport_league_view.dart (which league, which matchday, the live poll, the match window).

import com.edde746.plezy.livetv.LiveTvChannel
import com.edde746.plezy.livetv.reminders.ProgramReminders
import com.edde746.plezy.livetv.reminders.programReminderKey
import com.edde746.plezy.livetv.scopeKey
import com.edde746.plezy.sport.SportBroadcastKind
import com.edde746.plezy.sport.SportFormResult
import com.edde746.plezy.sport.SportLiveRow
import com.edde746.plezy.sport.sportForm
import com.edde746.plezy.sport.sportLiveTable
import com.edde746.plezy.sport.best
import com.edde746.plezy.sport.SportBoardRow
import com.edde746.plezy.sport.SportBroadcast
import com.edde746.plezy.sport.SportBroadcastFinder
import com.edde746.plezy.sport.SportBroadcastResult
import com.edde746.plezy.sport.SportLeague
import com.edde746.plezy.sport.SportLeagueLayout
import com.edde746.plezy.sport.SportMatch
import com.edde746.plezy.sport.SportMatchday
import com.edde746.plezy.sport.SportRepository
import com.edde746.plezy.sport.SportStage
import com.edde746.plezy.sport.SportStageReason
import com.edde746.plezy.sport.SportTableRow
import com.edde746.plezy.sport.sportBoardRows
import com.edde746.plezy.sport.sportStageFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/** One league as the Sport page shows it. [now] in epoch seconds, moved on every minute. */
data class SportLeagueUiState(
    val league: SportLeague,
    val loading: Boolean = true,
    val failed: Boolean = false,
    /** Another matchday was asked for and has not arrived: its games are not the old one's under the new number. */
    val dayLoading: Boolean = false,
    val season: Int? = null,
    val currentMatchday: Int? = null,
    val matchday: Int? = null,
    val matchdays: List<SportMatchday> = emptyList(),
    val matches: List<SportMatch> = emptyList(),
    val table: List<SportTableRow> = emptyList(),
    val favouriteClub: Int = 0,
    /** The game the viewer stepped the stage to; null for the one [sportStageFor] picks. */
    val stageMatchId: Int? = null,
    val now: Long = 0,
    /** Plebz: where the stage's game can be watched, looked up as it comes on stage ([SportStore]). */
    val stageWatch: SportStageWatch? = null,
    /** Plebz: every game of the season, for the form column and the live table (fetched once a day). */
    val seasonMatches: List<SportMatch> = emptyList(),
    /** Plebz: since when the results on show are old because OpenLigaDB stopped answering (0: never answered). */
    val unreachableSince: Long? = null,
) {
    /** Plebz: the league is between two matchdays far apart ([sportPause]); only on the current matchday. */
    val pause: com.edde746.plezy.sport.SportPause? by lazy {
        if (matchday != null && matchday == currentMatchday) com.edde746.plezy.sport.sportPause(matches, favouriteClub, now) else null
    }

    /** Plebz: each club's last five results, oldest first. */
    val form: Map<Int, List<SportFormResult>> by lazy { sportForm(seasonMatches, matches) }

    /** Plebz: the table with the running games counted in; null while none is ([sportLiveTable]). */
    val liveTable: List<SportLiveRow>? by lazy { sportLiveTable(table, matches, seasonMatches, now) }

    /** Plebz: the table to show: live while games run, else the provider's. */
    val shownTable: List<SportLiveRow> by lazy { liveTable ?: table.map { SportLiveRow(it) } }

    /** Plebz: the game [teamId] plays on the matchday on show. */
    fun matchOf(teamId: Int): SportMatch? = matches.firstOrNull { it.home.id == teamId || it.away.id == teamId }

    /** What the stage shows: the game stepped to, else the pick. */
    val stage: SportStage?
        get() {
            stageMatchId?.let { id -> matches.firstOrNull { it.id == id }?.let { return SportStage(it, SportStageReason.NEXT) } }
            return sportStageFor(matches, league, favouriteClub, now)
        }

    /** The pick alone, for the stage's label: why this game stands there. */
    val stagePick: SportStage? get() = sportStageFor(matches, league, favouriteClub, now)

    val rows: List<SportBoardRow> get() = sportBoardRows(matches, league)

    /** The matchday the table stands after: the most games any club has played. */
    val tableAfter: Int get() = table.maxOfOrNull { it.played } ?: 0

    /** The matchday before and after the one on show in the season's list; null at either end. */
    val previousMatchday: Int? get() = neighbour(-1)
    val nextMatchday: Int? get() = neighbour(1)

    private fun neighbour(by: Int): Int? {
        val shown = matchday ?: return null
        val orders = matchdays.map { it.order }
        if (orders.isEmpty()) return (shown + by).takeIf { it >= 1 }
        val index = orders.indexOf(shown)
        if (index < 0) return null
        return orders.getOrNull(index + by)
    }

    /** The provider's name of the matchday on show (a cup round's). */
    val matchdayName: String? get() = matchdays.firstOrNull { it.order == matchday }?.name ?: matches.firstOrNull()?.matchday?.name

    /** [teamId]'s place in the table; null without one. */
    fun placeOf(teamId: Int): Int? = table.firstOrNull { it.team.id == teamId }?.position

    fun tableRowOf(teamId: Int): SportTableRow? = table.firstOrNull { it.team.id == teamId }
}

/**
 * Plebz: where the stage's game [matchId] can be watched ([result], null while [searching] or without a guide to search).
 * [best] is what the stage's button plays or reminds of: a broadcast the guide names before a Konferenz, before one of
 * the league's channels.
 */
data class SportStageWatch(val matchId: Int, val result: SportBroadcastResult? = null, val searching: Boolean = false) {
    val best: SportBroadcast? get() = result?.best()

    /** How many places to watch there are besides [best]. */
    val others: Int get() = ((result?.broadcasts?.size ?: 0) + (result?.leagueChannels?.size ?: 0) - 1).coerceAtLeast(0)
}

/** The Sport page: the leagues on show, in the viewer's order, and the one on show. */
data class SportUiState(
    val layout: SportLeagueLayout = SportLeagueLayout.STANDARD,
    val selected: SportLeague = SportLeagueLayout.STANDARD.visible.first(),
    val league: SportLeagueUiState = SportLeagueUiState(selected),
) {
    val leagues: List<SportLeague> get() = layout.visible
}

/** The match window: the game, and where it can be watched while that is being looked up. */
data class SportMatchSheet(
    val match: SportMatch,
    val league: SportLeague,
    /** Null: a game that is over, which shows no broadcasts (the user's call in 2.x). */
    val broadcasts: SportBroadcastResult? = null,
    val searching: Boolean = false,
)

/**
 * The Sport destination's store. Each league keeps what it loaded while the page lives, so switching back is
 * instant; the league on show asks again every minute while a game of its matchday is being played and the page is
 * [setShown].
 */
class SportStore(
    private val repository: SportRepository,
    private val finder: SportBroadcastFinder?,
    layout: Flow<SportLeagueLayout>,
    favouriteClub: Flow<Int>,
    private val saveLayout: suspend (SportLeagueLayout) -> Unit,
    private val tune: (broadcast: SportBroadcast, channels: List<LiveTvChannel>) -> Unit,
    parentScope: CoroutineScope,
    private val now: () -> Long = { Clock.System.now().epochSeconds },
    /** Plebz: the guide reminders the stage's "Erinnern" sets; null offers none. */
    private val reminders: ProgramReminders? = null,
    /** Plebz: where a game can be watched; the [finder]'s search unless a test brings its own. */
    private val search: (suspend (SportMatch, SportLeague) -> SportBroadcastResult)? = finder?.let { found -> { match, league -> found.search(match, league) } },
    /** Plebz: notices goals between two looks at the scores; shared with the home screen's "Jetzt live" row. */
    val goals: com.edde746.plezy.sport.SportGoalWatch = com.edde746.plezy.sport.SportGoalWatch(),
) {
    private val scope = CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]))
    private val mutableState = MutableStateFlow(SportUiState())
    val state: StateFlow<SportUiState> = mutableState.asStateFlow()

    private val mutableSheet = MutableStateFlow<SportMatchSheet?>(null)
    val sheet: StateFlow<SportMatchSheet?> = mutableSheet.asStateFlow()

    /** What each league loaded, so a league shown again starts where it was. */
    private val kept = HashMap<SportLeague, SportLeagueUiState>()
    private var favourite = 0
    private var generation = 0
    private var loadJob: Job? = null
    private var sheetJob: Job? = null
    private val shown = MutableStateFlow(false)

    /** Plebz: what the stage's games were found on, by game, with when ([STAGE_WATCH_KEPT]). */
    private val stageWatches = HashMap<Int, Pair<Long, SportBroadcastResult>>()
    private var stageWatchJob: Job? = null

    /** Plebz: the keys of the reminders set ([programReminderKey]), for the stage's "Erinnern". */
    val reminderKeys: StateFlow<Set<String>> = reminders?.entries?.map { entries -> entries.mapTo(HashSet()) { it.key } }
        ?.stateIn(parentScope, SharingStarted.Eagerly, emptySet())
        ?: MutableStateFlow(emptySet())

    init {
        scope.launch {
            combine(layout.distinctUntilChanged(), favouriteClub.distinctUntilChanged()) { a, b -> a to b }.collect { (layout, club) ->
                favourite = club
                val before = mutableState.value
                val selected = before.selected.takeIf { it in layout.visible } ?: layout.visible.first()
                val leagueChanged = selected != before.league.league || before.league.season == null && loadJob == null
                mutableState.update { it.copy(layout = layout, selected = selected, league = it.league.copy(favouriteClub = club)) }
                if (leagueChanged) select(selected)
            }
        }
        // Plebz: where the game on stage can be watched, looked up whenever another game comes on stage.
        scope.launch {
            mutableState.map { it.league.stage?.match }.distinctUntilChanged { a, b -> a?.id == b?.id }.collect { match -> lookUpStage(match) }
        }
        // Live scores, and the minute that moves "live" on: only while the page is seen.
        scope.launch {
            shown.collect { on ->
                if (!on) return@collect
                while (shown.value) {
                    delay(TICK)
                    tick()
                }
            }
        }
    }

    /** The page is on screen (true) or covered/left (false): live polling runs only while it is. */
    fun setShown(on: Boolean) {
        shown.value = on
        if (on) mutableState.update { it.copy(league = it.league.copy(now = now())) }
    }

    /** Shows [league], with what it loaded before while it loads again quietly. */
    fun select(league: SportLeague) {
        val current = mutableState.value
        if (current.league.season != null) kept[current.league.league] = current.league
        val restored = kept[league]?.copy(favouriteClub = favourite, now = now(), stageMatchId = null)
            ?: SportLeagueUiState(league, favouriteClub = favourite, now = now())
        mutableState.update { it.copy(selected = league, league = restored) }
        load(quiet = restored.matches.isNotEmpty())
    }

    /** Fresh data for the league on show, keeping its matchday. */
    fun refresh() {
        scope.launch {
            repository.invalidate(mutableState.value.league.league)
            load(quiet = mutableState.value.league.matches.isNotEmpty())
        }
    }

    private fun load(quiet: Boolean) {
        val gen = ++generation
        val league = mutableState.value.league.league
        if (!quiet) updateLeague { it.copy(loading = true, failed = false) }
        loadJob?.cancel()
        loadJob = scope.launch {
            val current = repository.current(league)
            if (gen != generation) return@launch
            if (current == null) {
                updateLeague { it.copy(loading = false, failed = it.matches.isEmpty(), unreachableSince = repository.unreachableSince() ?: it.unreachableSince) }
                return@launch
            }
            val selected = mutableState.value.league.matchday ?: current.matchday
            val days = async { repository.matchdays(league, current.season) }
            val table = async { if (league.hasTable) repository.table(league, current.season) else emptyList() }
            val other = async { if (selected != current.matchday) repository.matchday(league, current.season, selected) else null }
            val seasonGames = async { if (league.hasTable) repository.season(league, current.season) else null }
            val matchdays = days.await()
            val rows = table.await()
            val otherMatches = other.await()
            val season = seasonGames.await()
            if (gen != generation) return@launch
            // Plebz: a reload sees goals too (the page came back to the screen while a game ran).
            goals.observe(current.matches, now())
            updateLeague {
                it.copy(
                    season = current.season,
                    currentMatchday = current.matchday,
                    matchday = selected,
                    matchdays = matchdays ?: it.matchdays,
                    table = rows ?: it.table,
                    seasonMatches = season ?: it.seasonMatches,
                    matches = if (selected == current.matchday) current.matches else otherMatches ?: it.matches,
                    loading = false,
                    failed = false,
                    dayLoading = false,
                    now = now(),
                    unreachableSince = repository.unreachableSince(),
                )
            }
        }
    }

    /** Shows matchday [order] of the season on show. */
    fun showMatchday(order: Int) {
        val league = mutableState.value.league
        val season = league.season ?: return
        if (order == league.matchday) return
        val gen = ++generation
        updateLeague { it.copy(matchday = order, dayLoading = true, stageMatchId = null) }
        loadJob?.cancel()
        loadJob = scope.launch {
            val matches = repository.matchday(league.league, season, order)
            if (gen != generation) return@launch
            updateLeague { it.copy(matches = matches ?: emptyList(), dayLoading = false, now = now()) }
        }
    }

    /** The stage one game on ([by] 1) or back (-1), in kickoff order; nothing past either end. */
    fun stepStage(by: Int) {
        val league = mutableState.value.league
        val from = league.stage?.match ?: return
        val index = league.matches.indexOfFirst { it.id == from.id }
        val target = league.matches.getOrNull(index + by) ?: return
        updateLeague { it.copy(stageMatchId = target.id) }
    }

    /** Plebz: [matchId] on the stage: the game the cursor rests on in the matchday's row. */
    fun showOnStage(matchId: Int) {
        val league = mutableState.value.league
        if (league.stage?.match?.id == matchId || league.matches.none { it.id == matchId }) return
        updateLeague { it.copy(stageMatchId = matchId) }
    }

    private fun lookUpStage(match: SportMatch?) {
        stageWatchJob?.cancel()
        val lookUp = search
        val at = now()
        if (match == null || lookUp == null || match.isFinished || (at >= match.kickoff && !match.isLive(at))) {
            updateLeague { it.copy(stageWatch = null) }
            return
        }
        stageWatches[match.id]?.takeIf { at - it.first < STAGE_WATCH_KEPT }?.let { (_, result) ->
            updateLeague { it.copy(stageWatch = SportStageWatch(match.id, result)) }
            return
        }
        val league = mutableState.value.league.league
        updateLeague { it.copy(stageWatch = SportStageWatch(match.id, searching = true)) }
        stageWatchJob = scope.launch {
            val result = runCatching { lookUp(match, league) }.getOrElse { SportBroadcastResult() }
            stageWatches[match.id] = now() to result
            updateLeague { state -> if (state.stage?.match?.id == match.id) state.copy(stageWatch = SportStageWatch(match.id, result)) else state }
        }
    }

    /** Plebz: the stage's game on its best broadcast ([SportStageWatch.best]), zapping through that broadcast's group. */
    fun watchStage() {
        val watch = mutableState.value.league.stageWatch ?: return
        val best = watch.best ?: return
        tuneAmong(best, watch.result?.channels.orEmpty())
    }

    /** Plebz: the stage's broadcast to remind of: one the guide names, before it begins. */
    fun stageReminderBroadcast(): SportBroadcast? {
        val watch = mutableState.value.league.stageWatch ?: return null
        val candidates = listOfNotNull(watch.best) + watch.result?.broadcasts.orEmpty()
        val at = now()
        return candidates.firstOrNull { broadcast -> broadcast.program?.beginsAt?.let { it > at } == true }
    }

    /** Plebz: whether a reminder is set for [broadcast]'s programme. */
    fun reminderKeyOf(broadcast: SportBroadcast): String? = broadcast.program?.beginsAt?.let { programReminderKey(broadcast.channel.scopeKey, it) }

    /** Plebz: the stage's reminder set, or taken away again; true when it is set now. */
    fun toggleStageReminder(): Boolean {
        val reminders = reminders ?: return false
        val broadcast = stageReminderBroadcast() ?: return false
        val program = broadcast.program ?: return false
        val key = reminderKeyOf(broadcast) ?: return false
        return if (key in reminderKeys.value) {
            reminders.remove(key)
            false
        } else {
            reminders.add(broadcast.channel, program)
            true
        }
    }

    /** Plebz: whether the stage can offer a reminder at all. */
    val offersReminders: Boolean get() = reminders != null

    /** "Ligen verwalten": shows or hides [league]. The last league on show stays. */
    fun setHidden(league: SportLeague, hide: Boolean) {
        scope.launch { saveLayout(mutableState.value.layout.withHidden(league, hide)) }
    }

    /** "Ligen verwalten": moves [league] one place up (-1) or down (1). */
    fun move(league: SportLeague, by: Int) {
        val order = mutableState.value.layout.order.toMutableList()
        val index = order.indexOf(league)
        val target = index + by
        if (index < 0 || target !in order.indices) return
        order.removeAt(index)
        order.add(target, league)
        scope.launch { saveLayout(mutableState.value.layout.withOrder(order)) }
    }

    /** Opens [match]'s window and, for a game not over, looks up where it is on. */
    fun openMatch(match: SportMatch, league: SportLeague = mutableState.value.league.league) {
        val at = now()
        val over = match.isFinished || (at >= match.kickoff && !match.isLive(at))
        val lookUp = search
        val searching = !over && lookUp != null
        // Plebz: what the stage found for this game is shown at once.
        val known = stageWatches[match.id]?.takeIf { at - it.first < STAGE_WATCH_KEPT }?.second
        mutableSheet.value = SportMatchSheet(
            match,
            league,
            broadcasts = if (over || lookUp == null) null else known ?: SportBroadcastResult(searched = true),
            searching = searching && known == null,
        )
        sheetJob?.cancel()
        if (!searching || known != null) return
        sheetJob = scope.launch {
            val result = runCatching { lookUp!!(match, league) }.getOrElse { SportBroadcastResult() }
            stageWatches[match.id] = now() to result
            mutableSheet.update { sheet -> if (sheet?.match?.id == match.id) sheet.copy(broadcasts = result, searching = false) else sheet }
        }
    }

    fun closeMatch() {
        sheetJob?.cancel()
        mutableSheet.value = null
    }

    /**
     * A game of the "Jetzt live" row: one being played goes straight to its broadcast when the guide names one; any
     * other opens its league on the Sport page with its match window over it ([showSport] brings the page up).
     */
    fun openFromLiveNow(match: SportMatch, league: SportLeague, showSport: () -> Unit) {
        scope.launch {
            val lookUp = search
            if (lookUp != null && match.isLive(now())) {
                val found = runCatching { lookUp(match, league) }.getOrNull()
                val broadcast = found?.broadcasts?.firstOrNull()
                if (found != null && broadcast != null) {
                    val group = broadcast.channel.lineup?.trim()?.takeIf { it.isNotEmpty() }
                    val channels = if (group == null) found.channels else found.channels.filter { it.lineup?.trim() == group }.ifEmpty { found.channels }
                    tune(broadcast, channels)
                    return@launch
                }
            }
            if (league in mutableState.value.leagues && league != mutableState.value.selected) select(league)
            showSport()
            openMatch(match, league)
        }
    }

    /**
     * Into the player, the way the guide goes there: zapping through the channels of the broadcast's own group (the
     * Bundesliga channels, for a game on one of them). Live only: no archive playback.
     */
    fun watch(broadcast: SportBroadcast) {
        val all = mutableSheet.value?.broadcasts?.channels.orEmpty()
        closeMatch()
        tuneAmong(broadcast, all)
    }

    private fun tuneAmong(broadcast: SportBroadcast, all: List<LiveTvChannel>) {
        val group = broadcast.channel.lineup?.trim()?.takeIf { it.isNotEmpty() }
        val channels = if (group == null) all else all.filter { it.lineup?.trim() == group }.ifEmpty { all }
        tune(broadcast, channels)
    }

    private suspend fun tick() {
        val league = mutableState.value.league
        val at = now()
        updateLeague { it.copy(now = at) }
        if (league.dayLoading) return
        // Plebz: while OpenLigaDB does not answer, a quiet try every minute (the page says so).
        if (league.failed || league.unreachableSince != null) {
            load(quiet = true)
            return
        }
        if (league.matches.none { it.isLive(at) }) return
        val season = league.season ?: return
        val matchday = league.matchday ?: return
        val gen = generation
        val matches = repository.matchday(league.league, season, matchday)
        val table = if (league.league.hasTable) repository.table(league.league, season) else null
        if (gen != generation || mutableState.value.league.league != league.league) return
        matches?.let { goals.observe(it, now()) }
        updateLeague { it.copy(matches = matches ?: it.matches, table = table ?: it.table, unreachableSince = repository.unreachableSince()) }
    }

    private inline fun updateLeague(crossinline change: (SportLeagueUiState) -> SportLeagueUiState) {
        mutableState.update { it.copy(league = change(it.league)) }
    }

    fun close() = scope.cancel()

    companion object {
        /** How often a running game's score is asked for again (Plebz 2.x's live poll). */
        val TICK = 60.seconds

        /** Plebz: how long a game's broadcasts, once found, are kept (seconds): the guide hardly changes in that time. */
        const val STAGE_WATCH_KEPT = 10 * 60L
    }
}
