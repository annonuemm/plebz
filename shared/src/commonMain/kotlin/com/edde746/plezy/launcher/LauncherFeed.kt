package com.edde746.plezy.launcher

import com.edde746.plezy.app.ContinueWatchingShelf
import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.livetv.reminders.ProgramReminder
import com.edde746.plezy.log.Log
import com.edde746.plezy.livetv.LiveNowSnapshot
import com.edde746.plezy.livetv.liveNowGames
import com.edde746.plezy.model.MediaHub
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.ServerId
import com.edde746.plezy.model.buildGlobalKey
import com.edde746.plezy.profiles.Profile
import com.edde746.plezy.sport.SportLeague
import com.edde746.plezy.sport.SportMatch
import com.edde746.plezy.sport.sportLeagueName
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Plebz: Home's shelves as they were read for [profileId]. */
data class LauncherHubs(val profileId: String?, val hubs: List<MediaHub>)

/** Plebz: a league's matchday on show. */
data class LauncherMatchday(val league: SportLeague, val label: String?, val matches: List<SportMatch>)

/** Plebz: the settings the rows follow. */
data class LauncherSettings(val askOnOpen: Boolean, val hideSpoilers: Boolean, val playDirectly: Boolean, val favouriteClub: Int)

/** Plebz: whose rows they are. [hydrated]: the profiles have been read, so no profile means none is signed in. */
data class LauncherProfile(val hydrated: Boolean, val active: Profile?, val all: List<Profile>)

/** Plebz: where [LauncherFeed] reads. The suspending ones ask caches first and never throw for a source that is away. */
class LauncherSources(
    val profile: Flow<LauncherProfile>,
    val settings: Flow<LauncherSettings>,
    val continueWatching: Flow<ContinueWatchingShelf?>,
    val hubs: Flow<LauncherHubs>,
    val recommendations: Flow<List<MediaItem>>,
    val liveNow: Flow<LiveNowSnapshot>,
    val reminders: Flow<List<ProgramReminder>>,
    val watchlist: suspend () -> List<MediaItem>,
    val matchdays: suspend () -> List<LauncherMatchday>,
    val clientFor: (ServerId) -> MediaBackend?,
    /** A Live TV picture's address: a server's path or an IPTV logo's own. */
    val liveArt: (serverId: String?, path: String) -> String?,
    val refreshContinueWatching: () -> Unit,
    /** The app is in front. */
    val visible: Flow<Boolean>,
)

/**
 * Plebz: keeps [rows] on what the active profile's home shows (Plebz 2.x's `HomeRowsFeed`): what Home, "Jetzt live",
 * the watchlist and the Sport page have read anyway, so a launcher and the screensaver cost no request of their own but
 * the watchlist's first page every quarter of an hour. In the background nothing runs; a launcher in front may ask for
 * fresh rows, answered at most every two minutes.
 *
 * What it keeps is never another profile's: a change of profile empties it first. A profile whose PIN the app asks for
 * on opening keeps nothing but the word that it is locked.
 */
class LauncherFeed(
    private val rows: LauncherRows,
    private val sources: LauncherSources,
    private val scope: CoroutineScope,
    private val now: () -> Instant,
    private val builder: CoroutineDispatcher = Dispatchers.Default,
) {
    private class Side(val profileId: String? = null, val watchlist: List<MediaItem> = emptyList(), val matchdays: List<LauncherMatchday> = emptyList())

    private val side = MutableStateFlow(Side())
    private var watchlistAt: Instant? = null
    private var requestedAt: Instant? = null
    private var written: LauncherContent? = null
    private var writtenAt: Instant? = null

    fun start() {
        rows.onRefresh = { scope.launch { refreshOnRequest() } }
        scope.launch {
            val home = combine(sources.continueWatching, sources.hubs, sources.recommendations, sources.liveNow) { shelf, hubs, recommended, live ->
                Home(shelf, hubs, recommended, live)
            }
            combine(sources.profile, sources.settings, home, side, sources.reminders) { profile, settings, shown, beside, reminders ->
                Input(profile, settings, shown, beside, reminders)
            }
                .distinctUntilChanged()
                .collectLatest { input ->
                    val profile = input.profile
                    if (!profile.hydrated) return@collectLatest
                    val active = profile.active
                    if (active == null) {
                        forget()
                        return@collectLatest
                    }
                    rows.begin(launcherArtKey(active.id))
                    if (active.isPinProtected && input.settings.askOnOpen && profile.all.size > 1) {
                        write(LauncherContent(locked = true))
                        return@collectLatest
                    }
                    // Home fills in several strokes: one snapshot for them all.
                    delay(SETTLE)
                    // Home not read yet: what is kept from the last run stands.
                    if (input.home.shelf?.profileId != active.id) return@collectLatest
                    write(withContext(builder) { build(input, active) })
                }
        }
        scope.launch {
            combine(sources.profile, sources.visible) { profile, visible -> profile.active?.id.takeIf { visible } }.distinctUntilChanged().collectLatest { id ->
                if (id == null) return@collectLatest
                if (side.value.profileId != id) {
                    side.value = Side(id)
                    watchlistAt = null
                }
                // After Home's own requests.
                delay(AFTER_HOME)
                while (true) {
                    loadBeside(id)
                    delay(TICK)
                }
            }
        }
    }

    /** A launcher came to the front. */
    private suspend fun refreshOnRequest() {
        val at = now()
        requestedAt?.let { if (at - it < REQUEST_INTERVAL) return }
        requestedAt = at
        val id = side.value.profileId ?: return
        writtenAt = null
        sources.refreshContinueWatching()
        loadBeside(id)
    }

    private suspend fun loadBeside(id: String) {
        val due = watchlistAt?.let { now() - it >= WATCHLIST_INTERVAL } ?: true
        val watchlist = if (due) attempt { sources.watchlist() }?.also { watchlistAt = now() } else null
        val matchdays = attempt { sources.matchdays() }
        val current = side.value
        if (current.profileId != id) return
        side.value = Side(id, watchlist ?: current.watchlist, matchdays ?: current.matchdays)
    }

    private suspend fun <T> attempt(read: suspend () -> T): T? = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.d(TAG, e) { "A launcher row couldn't be read" }
        null
    }

    private fun forget() {
        written = null
        writtenAt = null
        rows.clear()
    }

    private fun write(content: LauncherContent) {
        val at = now()
        // The time goes stale too: a launcher says how old its rows are.
        if (content == written && writtenAt?.let { at - it < RESTAMP } == true) return
        written = content
        writtenAt = at
        val payload = launcherPayload(content, rows.artBase, at.toEpochMilliseconds())
        rows.publish(payload.json, payload.sources)
    }

    private fun build(input: Input, active: Profile): LauncherContent {
        val at = now()
        val seconds = at.epochSeconds
        val tiles = LauncherTiles(sources.clientFor, input.settings.hideSpoilers)
        val club = input.settings.favouriteClub
        val beside = input.side.takeIf { it.profileId == active.id } ?: Side()
        val hubs = input.home.hubs.takeIf { it.profileId == active.id }?.hubs.orEmpty()
        val byLeague = beside.matchdays.associate { it.league to it.matches }
        val games = if (byLeague.isEmpty()) input.home.live.games else liveNowGames(byLeague, seconds)
        val list = buildList {
            add(
                LauncherRow(
                    LauncherRowId.LIVE_NOW,
                    T.plebzLiveTv.liveNowRow,
                    games.map { LauncherTiles.ofGame(it, club, seconds) } +
                        input.home.live.entries.map { entry -> LauncherTiles.ofChannel(entry) { path -> path?.ifEmpty { null }?.let { sources.liveArt(entry.channel.serverId, it) } } },
                ),
            )
            add(LauncherRow(LauncherRowId.CONTINUE, T.discover.continueWatching, input.home.shelf?.items.orEmpty().take(LIMIT).mapNotNull { tiles.of(it, resume = true, playDirectly = input.settings.playDirectly) }))
            add(LauncherRow(LauncherRowId.WATCHLIST, T.explore.rows.watchlist, beside.watchlist.take(LIMIT).mapNotNull { tiles.of(it) }))
            add(LauncherRow(LauncherRowId.RECOMMENDATIONS, T.plebzHome.recommendedForYou, input.home.recommended.take(LIMIT).mapNotNull { tiles.of(it) }))
            val shelves = hubs.flatMap { it.items }.filter { it.kind in TITLES && !it.isWatched }.distinctBy { it.globalKeyOrId() }
            add(LauncherRow(LauncherRowId.NEW, T.plebzHome.newInLibrary, newTitles(shelves, at).mapNotNull { tiles.of(it) }))
            add(LauncherRow(LauncherRowId.LIBRARY, T.libraries.title, sample(shelves, at).mapNotNull { tiles.of(it) }.filter { it.backdrop != null }))
            add(LauncherRow(LauncherRowId.REMINDERS, T.plebzHome.reminders, input.reminders.filter { it.over > seconds }.sortedBy { it.beginsAt }.take(LIMIT).map(LauncherTiles::ofReminder)))
            for (day in beside.matchdays) {
                add(
                    LauncherRow(
                        LauncherRowId.SPORT + day.league.shortcut,
                        sportLeagueName(day.league),
                        day.matches.sortedBy { it.kickoff }.map { LauncherTiles.ofMatch(it, day.league, club, seconds) },
                        subtitle = day.label,
                        selected = club != 0 && day.matches.any { it.home.id == club || it.away.id == club },
                    ),
                )
            }
        }
        return LauncherContent(active.displayName, input.profile.all.size > 1, locked = false, rows = list.filter { it.tiles.isNotEmpty() })
    }

    private data class Home(val shelf: ContinueWatchingShelf?, val hubs: LauncherHubs, val recommended: List<MediaItem>, val live: LiveNowSnapshot)
    private data class Input(val profile: LauncherProfile, val settings: LauncherSettings, val home: Home, val side: Side, val reminders: List<ProgramReminder>)

    companion object {
        private const val TAG = "LauncherFeed"
        private val SETTLE = 1.seconds
        private val AFTER_HOME = 4.seconds
        private val TICK = 1.minutes
        private val RESTAMP = 10.minutes
        internal val REQUEST_INTERVAL = 2.minutes
        private val WATCHLIST_INTERVAL = 15.minutes
        private const val LIMIT = 20
        private const val SAMPLE = 30
        private val NEW_FOR = 7.days
        private val TITLES = setOf(MediaKind.MOVIE, MediaKind.SHOW, MediaKind.SEASON, MediaKind.EPISODE)

        private fun MediaItem.globalKeyOrId(): String = serverId?.let { "$it:$id" } ?: id

        /** What came into the libraries within a week, the newest first. */
        internal fun newTitles(items: List<MediaItem>, now: Instant): List<MediaItem> {
            val since = (now - NEW_FOR).epochSeconds
            return items.filter { (it.addedAt ?: 0) in since..(now + 1.hours).epochSeconds }.sortedByDescending { it.addedAt }.take(LIMIT)
        }

        /** Some of [items] in an order of the day: the same all day, so nothing is fetched anew at each write. */
        internal fun sample(items: List<MediaItem>, now: Instant): List<MediaItem> {
            val day = now.epochSeconds / 86_400
            return items.filter { it.kind == MediaKind.MOVIE || it.kind == MediaKind.SHOW }.sortedBy { mix(it.globalKeyOrId().hashCode() * 31L + day) }.take(SAMPLE)
        }

        private fun mix(seed: Long): Long {
            var x = seed * -7046029254386353131L
            x = (x xor (x ushr 30)) * -4658895280553007687L
            return x xor (x ushr 27)
        }
    }
}

/** Plebz: the rows' ids, read by a launcher: never rename one. */
object LauncherRowId {
    const val LIVE_NOW = "live_now"
    const val CONTINUE = "continue"
    const val WATCHLIST = "watchlist"
    const val RECOMMENDATIONS = "recommendations"
    const val NEW = "new"

    /** Some titles of the libraries, for the screensaver; a launcher leaves it. */
    const val LIBRARY = "library"

    const val REMINDERS = "reminders"

    /** Followed by the league. */
    const val SPORT = "sport:"
}
