package com.edde746.plezy.sport

// Plebz: ported from Plebz 2.x's lib/screens/sport/sport_broadcast_finder.dart.

import com.edde746.plezy.livetv.LiveTvChannel
import com.edde746.plezy.livetv.LiveTvChannelLayout
import com.edde746.plezy.livetv.LiveTvProgram
import com.edde746.plezy.livetv.applyLiveTvChannelLayout
import com.edde746.plezy.livetv.liveTvEnabledChannelKeys
import com.edde746.plezy.livetv.scopeKey
import com.edde746.plezy.log.Log
import com.edde746.plezy.presentation.livetv.LiveTvServers
import com.edde746.plezy.presentation.livetv.forEachLiveTvServer
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Where a game can be watched: the broadcasts the guide names ([broadcasts]), the viewer's channels for its league when it
 * names none ([leagueChannels]), and every channel, in the viewer's order, to zap through from the one picked
 * ([channels]). [searched] false: the game is too far off (or long past) to be looked for.
 */
data class SportBroadcastResult(
    val broadcasts: List<SportBroadcast> = emptyList(),
    val leagueChannels: List<SportBroadcast> = emptyList(),
    val channels: List<LiveTvChannel> = emptyList(),
    val searched: Boolean = true,
) {
    val isEmpty: Boolean get() = broadcasts.isEmpty() && leagueChannels.isEmpty()
}

/**
 * Finds a game's broadcasts in the guide of every Live TV server and IPTV source: the DVR's switched-off channels and the
 * channels hidden under "Sender verwalten" left out, in the viewer's own order. The channels are loaded once for a run of
 * games ([CHANNELS_KEPT]); the guide for each game around its kickoff only (half an hour before to three hours after).
 */
class SportBroadcastFinder(
    private val servers: () -> LiveTvServers,
    private val loadChannelLayout: suspend () -> LiveTvChannelLayout,
    private val now: () -> Instant = { Clock.System.now() },
) {
    private class Loaded(val at: Instant, val channels: List<LiveTvChannel>)

    private var loaded: Loaded? = null
    private val lock = Mutex()

    suspend fun search(match: SportMatch, league: SportLeague): SportBroadcastResult {
        val at = now()
        val kickoff = Instant.fromEpochSeconds(match.kickoff)
        if (kickoff < at - REACH || kickoff > at + REACH) return SportBroadcastResult(searched = false)
        val sources = servers()
        if (sources.entries.isEmpty()) return SportBroadcastResult()
        val channels = channels(sources)
        if (channels.isEmpty()) return SportBroadcastResult()
        val programs = mutableListOf<LiveTvProgram>()
        val scheduled = HashSet<String>()
        sources.forEachLiveTvServer(
            dedupeByServerId = false,
            onError = { _, entry, e -> Log.w(TAG, e) { "Sport: guide of ${entry.serverId.value} failed" } },
        ) { client, entry ->
            if (scheduled.add(entry.serverId.value)) programs += client.liveTv.fetchSchedule(kickoff - GUIDE_BEFORE, kickoff + GUIDE_AFTER)
        }
        val broadcasts = findSportBroadcasts(match, league, channels, programs)
        // Without a named broadcast, the league's channels, while the game is near: where it most likely is.
        val near = at >= kickoff - FALLBACK_BEFORE && at <= kickoff + FALLBACK_AFTER
        val leagueChannels = if (broadcasts.isEmpty() && near) sportLeagueChannels(match, league, channels, programs) else emptyList()
        Log.d(TAG) {
            "Sport: ${match.home.shortName}–${match.away.shortName}: ${programs.size} programmes around kickoff, " +
                "${broadcasts.size} broadcasts, ${leagueChannels.size} league channels"
        }
        return SportBroadcastResult(broadcasts, leagueChannels, channels)
    }

    private suspend fun channels(sources: LiveTvServers): List<LiveTvChannel> = lock.withLock {
        loaded?.takeIf { now() - it.at < CHANNELS_KEPT }?.let { return@withLock it.channels }
        val channels = mutableListOf<LiveTvChannel>()
        val seen = HashSet<String>()
        sources.forEachLiveTvServer(
            dedupeByServerId = false,
            onError = { _, entry, e -> Log.w(TAG, e) { "Sport: channels of ${entry.serverId.value} failed" } },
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
        val arranged = applyLiveTvChannelLayout(channels, loadChannelLayout())
        if (arranged.isNotEmpty()) loaded = Loaded(now(), arranged)
        arranged
    }

    companion object {
        private const val TAG = "Sport"

        /** Games further off than this are not looked for: no guide reaches them. */
        private val REACH = (7 * 24).hours
        private val GUIDE_BEFORE = 30.minutes
        private val GUIDE_AFTER = 3.hours
        private val FALLBACK_BEFORE = 2.hours
        private val FALLBACK_AFTER = 2.hours + 15.minutes
        private val CHANNELS_KEPT = 5.minutes
    }
}
