package com.edde746.plezy.livetv

import com.edde746.plezy.data.livetv.FavoriteChannel
import com.edde746.plezy.log.Log
import com.edde746.plezy.presentation.livetv.LiveTvServers
import com.edde746.plezy.presentation.livetv.localUtcOffsetSeconds
import com.edde746.plezy.presentation.livetv.forEachLiveTvServer
import com.edde746.plezy.servers.LiveTvServerEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Plebz: one of the viewer's favourite channels with what is on it now (Plebz 2.x's `LiveNowChannel`). */
data class LiveNowChannel(val channel: LiveTvChannel, val program: LiveTvProgram?)

/** Plebz: a game of the Sport leagues, on now or still to come today (Plebz 2.x's `LiveNowGame`). */
data class LiveNowGame(
    val match: com.edde746.plezy.sport.SportMatch,
    val league: com.edde746.plezy.sport.SportLeague,
    /** Plebz: a goal just seen in it ([com.edde746.plezy.sport.SportGoalWatch]). */
    val goal: com.edde746.plezy.sport.SportGoalMoment? = null,
)

/**
 * Plebz: what the "Jetzt live" row shows (today's games, then the favourite channels), and the channel list a channel
 * tuned from it zaps through.
 */
data class LiveNowSnapshot(
    val entries: List<LiveNowChannel> = emptyList(),
    val channels: List<LiveTvChannel> = emptyList(),
    val games: List<LiveNowGame> = emptyList(),
    /** The Live TV sources have been asked: without entries, the viewer has no favourite channel. */
    val asked: Boolean = false,
)

/**
 * Plebz: the games worth a tile, best first: those on now, then those still to come today; within each the higher league
 * first ([com.edde746.plezy.sport.SportLeague]'s own order is the tier), then the earlier kickoff. Finished games and
 * games of other days are left out. [now] in epoch seconds.
 */
fun liveNowGames(
    byLeague: Map<com.edde746.plezy.sport.SportLeague, List<com.edde746.plezy.sport.SportMatch>>,
    now: Long,
    utcOffset: (Long) -> Int = ::localUtcOffsetSeconds,
): List<LiveNowGame> {
    val today = com.edde746.plezy.presentation.livetv.localDay(now * 1000, utcOffset)
    val live = ArrayList<LiveNowGame>()
    val later = ArrayList<LiveNowGame>()
    for (league in com.edde746.plezy.sport.SportLeague.entries) {
        for (match in byLeague[league].orEmpty()) {
            when {
                match.isLive(now) -> live += LiveNowGame(match, league)
                !match.isFinished && match.kickoff > now && com.edde746.plezy.presentation.livetv.localDay(match.kickoff * 1000, utcOffset) == today ->
                    later += LiveNowGame(match, league)
            }
        }
    }
    val order = compareBy<LiveNowGame>({ it.league.ordinal }, { it.match.kickoff })
    return live.sortedWith(order) + later.sortedWith(order)
}

/**
 * Plebz: the favourites that are channels here, in the order the viewer keeps them, each with what [programs] has on it
 * at [now]. A favourite whose channel is gone (or hidden) is left out.
 */
fun liveNowFavorites(channels: List<LiveTvChannel>, favorites: List<FavoriteChannel>, programs: List<LiveTvProgram>, now: Long): List<LiveNowChannel> {
    val byKey = channels.associateBy { favoriteChannelKey(it.favoriteSource.orEmpty(), it.key) }
    val seen = HashSet<String>()
    return favorites.mapNotNull { favorite ->
        val channel = byKey[favorite.stableKey] ?: return@mapNotNull null
        if (!seen.add(channel.scopeKey)) return@mapNotNull null
        val program = programs.firstOrNull { program ->
            val begins = program.beginsAt ?: return@firstOrNull false
            val ends = program.endsAt ?: return@firstOrNull false
            begins <= now && now < ends && liveTvProgramMatchesChannel(program, channel)
        }
        LiveNowChannel(channel, program)
    }
}

/** Plebz: [favorites] in the device's [order]: the listed ones first, the rest after them in the servers' order. */
fun liveNowFavoritesInOrder(favorites: List<FavoriteChannel>, order: List<String>): List<FavoriteChannel> {
    if (order.isEmpty()) return favorites
    val rank = order.withIndex().associate { (index, key) -> key to index }
    return favorites.sortedBy { rank[it.stableKey] ?: order.size }
}

/**
 * Plebz: the home screen's "Jetzt live" row (Plebz 2.x's `LiveNowLoader`): the viewer's favourite channels across every
 * Live TV source, in their order, with what is on now. Loads while [enabled] (the setting) and the app shows
 * ([visible]): channels, favourites and the next hours' programmes every [RELOAD], what is on picked again every
 * minute. Off, the row is empty and nothing is asked of the servers.
 */
class LiveNowRow(
    private val servers: () -> LiveTvServers,
    private val loadFavoriteOrder: suspend () -> List<String>,
    private val loadChannelLayout: suspend () -> LiveTvChannelLayout,
    enabled: Flow<Boolean>,
    visible: Flow<Boolean>,
    scope: CoroutineScope,
    private val now: () -> Instant = { Clock.System.now() },
    // Plebz: today's Sport games, asked on every tick (the Sport repository keeps them as long as they hold).
    private val loadGames: suspend () -> List<LiveNowGame> = { emptyList() },
    // Plebz: whether there is a Live TV source at all; the first one to come (after the start) is asked at once.
    hasSources: Flow<Boolean> = flowOf(true),
) {
    private val mutableSnapshot = MutableStateFlow(LiveNowSnapshot())

    /** The row now: empty while off, before the first load, and with no favourites. */
    val snapshot: StateFlow<LiveNowSnapshot> = mutableSnapshot.asStateFlow()

    private var loaded: Loaded? = null
    private val reload = MutableStateFlow(0)

    private class Loaded(
        val at: Instant,
        val channels: List<LiveTvChannel>,
        val favorites: List<FavoriteChannel>,
        val programs: List<LiveTvProgram>,
        /** There was a source to ask. */
        val asked: Boolean = true,
    )

    init {
        scope.launch {
            hasSources.distinctUntilChanged().collect { if (it && loaded?.asked == false) invalidate() }
        }
        scope.launch {
            combine(enabled.distinctUntilChanged(), visible.distinctUntilChanged(), reload) { on, shown, _ -> on to shown }.collectLatest { (on, shown) ->
                if (!on) {
                    loaded = null
                    mutableSnapshot.value = LiveNowSnapshot()
                    return@collectLatest
                }
                if (!shown) return@collectLatest
                while (true) {
                    val current = loaded?.takeIf { now() - it.at < RELOAD } ?: load()?.also { loaded = it }
                    val games = runCatching { loadGames() }.getOrElse { emptyList() }
                    if (current != null) publish(current, games)
                    delay(TICK)
                }
            }
        }
    }

    /** Loads again now (the favourites or the layout changed). */
    fun invalidate() {
        loaded = null
        reload.value++
    }

    private fun publish(data: Loaded, games: List<LiveNowGame>) {
        val entries = liveNowFavorites(data.channels, data.favorites, data.programs, now().epochSeconds)
        mutableSnapshot.value = LiveNowSnapshot(entries, data.channels, games, data.asked)
    }

    private suspend fun load(): Loaded? {
        val sources = servers()
        if (sources.entries.isEmpty()) return Loaded(now(), emptyList(), emptyList(), emptyList(), asked = false)
        val channels = mutableListOf<LiveTvChannel>()
        val seen = HashSet<String>()
        val favorites = mutableListOf<FavoriteChannel>()
        val favoriteKeys = HashSet<String>()
        val stores = HashSet<String>()
        val scheduled = HashSet<String>()
        val programs = mutableListOf<LiveTvProgram>()
        val from = now()
        // The favourites first: without any, no channel list and no guide is asked for.
        sources.forEachLiveTvServer(
            dedupeByServerId = false,
            onError = { _, entry, e -> Log.w(TAG, e) { "Live now: favourites of ${entry.serverId.value} failed" } },
        ) { client, _ ->
            val liveTv = client.liveTv
            if (stores.add(liveTv.favoriteStoreKey)) {
                for (favorite in liveTv.fetchFavoriteChannels()) if (favoriteKeys.add(favorite.stableKey)) favorites += favorite
            }
        }
        if (favorites.isEmpty()) return Loaded(from, emptyList(), emptyList(), emptyList())
        sources.forEachLiveTvServer(
            dedupeByServerId = false,
            onError = { _, entry, e -> Log.w(TAG, e) { "Live now: ${entry.serverId.value} failed" } },
        ) { client, entry ->
            val liveTv = client.liveTv
            val source = liveTv.buildFavoriteChannelSource(entry.lineup)
            val enabledKeys = liveTvEnabledChannelKeys(entry)
            for (channel in liveTv.fetchChannels(entry.lineup)) {
                if (enabledKeys != null && channel.key !in enabledKeys) continue
                val scoped = channel.copy(
                    serverId = channel.serverId ?: entry.serverId.value,
                    liveDvrKey = entry.dvrKey,
                    favoriteSource = source,
                    favoriteStoreKey = liveTv.favoriteStoreKey,
                )
                if (seen.add(scoped.scopeKey)) channels += scoped
            }
        }
        // Then what is on, on the favourites alone.
        val favourite = channels.filter { favoriteChannelKey(it.favoriteSource.orEmpty(), it.key) in favoriteKeys }
        sources.forEachLiveTvServer(
            dedupeByServerId = false,
            onError = { _, entry, e -> Log.w(TAG, e) { "Live now: guide of ${entry.serverId.value} failed" } },
        ) { client, entry ->
            val own = favourite.filter { it.serverId == entry.serverId.value }
            if (own.isNotEmpty() && scheduled.add(entry.serverId.value)) programs += client.liveTv.fetchScheduleOf(own, from, from + RELOAD + SCHEDULE_AHEAD)
        }
        val arranged = applyLiveTvChannelLayout(channels, loadChannelLayout())
        return Loaded(from, arranged, liveNowFavoritesInOrder(favorites, loadFavoriteOrder()), programs)
    }

    companion object {
        /** How long channels, favourites and programmes are kept before they load again (Plebz 2.x's favourites' TTL). */
        val RELOAD: Duration = 5.minutes

        /** How often what is on is picked again from what was loaded. */
        val TICK: Duration = 1.minutes

        /** How far past the next reload the programmes reach, so a reload that fails still knows what follows. */
        private val SCHEDULE_AHEAD: Duration = 3.hours

        private const val TAG = "LiveNow"
    }
}

/**
 * Plebz: the channels a Plex DVR has enabled; null where it maps none (Jellyfin, Emby, IPTV list only subscribed ones).
 * Shared by the "Jetzt live" row and the Sport page's broadcasts.
 */
internal fun liveTvEnabledChannelKeys(entry: LiveTvServerEntry): Set<String>? {
    val dvrs = entry.dvrs.filter { it.key == entry.dvrKey }.ifEmpty { entry.dvrs }
    if (dvrs.none { it.channelMappings.isNotEmpty() }) return null
    return dvrs.flatMap { dvr -> dvr.channelMappings.filter { it.enabled == true }.mapNotNull { it.channelKey } }.toSet()
}
