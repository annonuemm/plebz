package com.edde746.plezy.sport

// Plebz: ported from Plebz 2.x's lib/services/sport/sport_repository.dart.

import com.edde746.plezy.presentation.livetv.localDay
import com.edde746.plezy.presentation.livetv.localUtcOffsetSeconds
import com.edde746.plezy.presentation.livetv.localWallTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What a league looks like now: the season, the current matchday ([SportRepository.current]) and its fixtures. */
data class SportLeagueNow(val season: Int, val matchday: Int, val matches: List<SportMatch>)

/**
 * The Sport destination's memory of what it fetched. How long an answer is kept depends on how fast it can change: a
 * finished matchday is history, one being played changes by the minute. A failed fetch hands back what was kept
 * before, however old, and answers null only when there was never anything. [now] in epoch seconds.
 */
class SportRepository(
    private val client: OpenLigaDbClient,
    private val now: () -> Long,
    private val utcOffset: (Long) -> Int = ::localUtcOffsetSeconds,
) {
    private class Cached(val value: Any, var expiresAt: Long)

    private val cache = HashMap<String, Cached>()
    private val inFlight = HashMap<String, CompletableDeferred<Any?>>()
    private val lock = Mutex()

    /** Plebz: when the provider last answered anything (epoch seconds). */
    private var answeredAt: Long? = null

    /**
     * Plebz: since when the page shows old results because the provider stopped answering: the time of its last answer
     * (0 when it never answered), null while it answers.
     */
    fun unreachableSince(): Long? = if (client.unreachable) answeredAt ?: 0 else null

    /**
     * The matchday a league opens on, and the one marked current. The provider's own "current" matchday stays on a
     * finished one for days, so once every game of it is over, from the Tuesday after its last one the next matchday is
     * current instead ([movesOnAt]).
     */
    suspend fun current(league: SportLeague): SportLeagueNow? = cached("now:${league.shortcut}", { currentTtl(it.matches) }) {
        val answer = client.currentMatchday(league)
        if (answer.isNullOrEmpty()) return@cached null
        val season = answer.first().season
        val order = answer.first().matchday.order
        // The provider keeps its "current" answer for hours on its side (on a Saturday evening it still had the
        // afternoon's games at the fifth minute): good for which matchday it is; the scores come from the numbered one.
        val numbered = matchday(league, season, order)
        val matches = if (numbered.isNullOrEmpty()) answer else numbered
        // Only when a game is still to come well after the rest does it matter when the next matchday starts.
        var next: List<SportMatch>? = if (hasLateGame(matches)) matchday(league, season, order + 1) else null
        val nextStarts = next?.takeIf { it.isNotEmpty() }?.minOf { it.kickoff }
        val movesOn = movesOnAt(matches, nextStarts)
        if (movesOn != null && now() >= movesOn) {
            if (next == null) next = matchday(league, season, order + 1)
            // Past the season's last matchday there is no next one, and the last stays current.
            if (!next.isNullOrEmpty()) return@cached SportLeagueNow(season, order + 1, next)
        }
        SportLeagueNow(season, order, matches)
    }

    /**
     * When a matchday stops being the current one: the start of the first Tuesday after the day of its last game, or
     * null while a game of it is still to be played or being played. A game still to come holds its matchday, unless it
     * kicks off after [nextStarts] (the following matchday's first kickoff): a Nachholspiel. Local time.
     */
    fun movesOnAt(matches: List<SportMatch>, nextStarts: Long? = null): Long? {
        val now = now()
        var last: Long? = null
        for (match in matches) {
            val over = match.isFinished || (now >= match.kickoff && !match.isLive(now))
            if (!over) {
                if (nextStarts != null && match.kickoff >= nextStarts) continue
                return null
            }
            if (last == null || match.kickoff > last) last = match.kickoff
        }
        last ?: return null
        var day = localDay(last * 1000, utcOffset) + 1
        while (weekday(day) != TUESDAY) day++
        return localWallTime(day, 0, utcOffset) / 1000
    }

    suspend fun matchdays(league: SportLeague, season: Int): List<SportMatchday>? =
        cached("days:${league.shortcut}:$season", { MATCHDAYS_TTL }) { client.matchdays(league, season) }

    suspend fun matchday(league: SportLeague, season: Int, matchday: Int): List<SportMatch>? =
        cached("day:${league.shortcut}:$season:$matchday", ::matchdayTtl) { client.matchday(league, season, matchday) }

    suspend fun table(league: SportLeague, season: Int): List<SportTableRow>? =
        cached("table:${league.shortcut}:$season", { TABLE_TTL }) { client.table(league, season) }

    /** Plebz: every game of [season], kept a day: the form column needs only finished games, the matchday on show adds today's. */
    suspend fun season(league: SportLeague, season: Int): List<SportMatch>? =
        cached("season:${league.shortcut}:$season", { SEASON_TTL }) { client.season(league, season) }

    /** Forgets everything about [league] (a manual refresh); the answers stay as a fallback until fresh ones come. */
    suspend fun invalidate(league: SportLeague) = lock.withLock {
        val marker = ":${league.shortcut}"
        cache.forEach { (key, value) -> if (marker in key) value.expiresAt = 0 }
    }

    private fun matchdayTtl(matches: List<SportMatch>): Long {
        val now = now()
        return when {
            matches.all { it.isFinished } -> FINISHED_MATCHDAY_TTL
            matches.any { it.isLive(now) } -> LIVE_TTL
            else -> untilNextKickoff(matches, now, UPCOMING_MATCHDAY_TTL)
        }
    }

    /** While a game is on its score moves by the minute; otherwise nothing changes before the next kickoff. */
    private fun currentTtl(matches: List<SportMatch>): Long {
        val now = now()
        return if (matches.any { it.isLive(now) }) LIVE_TTL else untilNextKickoff(matches, now, QUIET_CURRENT_TTL)
    }

    /** [cap], or less when a game kicks off sooner; never under a minute. */
    private fun untilNextKickoff(matches: List<SportMatch>, now: Long, cap: Long): Long {
        var ttl = cap
        for (match in matches) {
            if (match.isFinished || match.kickoff <= now) continue
            ttl = minOf(ttl, match.kickoff - now)
        }
        return maxOf(ttl, LIVE_TTL)
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> cached(key: String, ttl: (T) -> Long, fetch: suspend () -> T?): T? {
        var owner = false
        val kept: Cached?
        val pending: CompletableDeferred<Any?>
        lock.withLock {
            kept = cache[key]
            if (kept != null && kept.expiresAt > now()) return kept.value as T
            pending = inFlight[key] ?: CompletableDeferred<Any?>().also {
                inFlight[key] = it
                owner = true
            }
        }
        if (owner) {
            val fresh = try {
                fetch()
            } catch (e: Throwable) {
                lock.withLock { inFlight.remove(key) }
                pending.completeExceptionally(e)
                throw e
            }
            lock.withLock {
                inFlight.remove(key)
                if (fresh != null) {
                    cache[key] = Cached(fresh, now() + ttl(fresh))
                    answeredAt = now()
                }
            }
            pending.complete(fresh)
        }
        val fresh = pending.await() as T?
        return fresh ?: kept?.value as T?
    }

    companion object {
        private const val LIVE_TTL = 60L
        private const val QUIET_CURRENT_TTL = 15 * 60L
        private const val TABLE_TTL = 2 * 60L
        private const val SEASON_TTL = 24 * 3600L
        private const val MATCHDAYS_TTL = 12 * 3600L
        private const val UPCOMING_MATCHDAY_TTL = 15 * 60L
        private const val FINISHED_MATCHDAY_TTL = 6 * 3600L

        /** Friday to Monday, with a day to spare. */
        private const val MATCHDAY_SPAN = 5 * 86_400L
        private const val TUESDAY = 1

        /** Whether a game is still to come more than [MATCHDAY_SPAN] after the matchday's first kickoff. */
        fun hasLateGame(matches: List<SportMatch>): Boolean {
            if (matches.isEmpty()) return false
            val first = matches.minOf { it.kickoff }
            return matches.any { !it.isFinished && it.kickoff - first > MATCHDAY_SPAN }
        }

        /** The weekday of a local [epochDay], Monday 0 to Sunday 6 (1970-01-01 was a Thursday). */
        fun weekday(epochDay: Long): Int = (epochDay + 3).mod(7)
    }
}
