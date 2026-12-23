package com.edde746.plezy.presentation.home

import com.edde746.plezy.catalog.CatalogItem
import com.edde746.plezy.log.Log
import com.edde746.plezy.plex.tv.PlexFriend
import com.edde746.plezy.plex.tv.PlexWatchActivity
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.edde746.plezy.model.ExternalIds
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Plebz: one friend's latest watch of a title; [season] and [episode] for a series. */
data class PlebzFriendWatch(val friend: PlexFriend, val at: Instant, val season: Int? = null, val episode: Int? = null)

/** Plebz: a title friends watched, with who and when, newest first. */
data class PlebzFriendTitle(val item: CatalogItem, val watches: List<PlebzFriendWatch>) {
    val latest: PlebzFriendWatch get() = watches.first()
}

/**
 * Plebz: what the Plex account's friends watched (Plebz 2.x's `FriendsActivity`), for the home screen's "Was Freunde
 * schauen" row and a detail page's "Geschaut". [friends] and [activity] read Plex's community feed, [activityFor] one
 * title's part of it, [resolve] turns a Discover id into its catalog title (Explore opens it as it opens any catalog
 * title) and [discoverIds] a library title's outside ids into its Discover id. The friend list is kept for
 * [FRIENDS_LIFETIME], a title's watchers for [WATCHERS_LIFETIME], resolved titles and ids for the session; a failure
 * costs the row, nothing else.
 */
class PlebzFriendsFeed(
    private val friends: suspend () -> List<PlexFriend>,
    private val activity: suspend () -> List<PlexWatchActivity>,
    private val resolve: suspend (discoverId: String) -> CatalogItem?,
    private val now: () -> Instant = { Clock.System.now() },
    private val activityFor: suspend (discoverId: String) -> List<PlexWatchActivity> = { emptyList() },
    private val discoverIds: suspend (MediaKind, ExternalIds) -> String? = { _, _ -> null },
) {
    private var known: Map<String, PlexFriend>? = null
    private var knownAt: Instant? = null
    private val items = HashMap<String, CatalogItem?>()
    private val watchers = HashMap<String, Pair<Instant, List<PlebzFriendWatch>>>()
    private val discoverIdsByKey = HashMap<String, String?>()
    private val lock = Mutex()

    /**
     * The friends who watched the title [discoverId] names, their latest watch each, newest first; empty without friends
     * or when it could not be read (asked again next time then).
     */
    suspend fun watchersOf(discoverId: String): List<PlebzFriendWatch> {
        lock.withLock { watchers[discoverId] }?.takeIf { (at, _) -> now() - at < WATCHERS_LIFETIME }?.let { return it.second }
        return try {
            val byId = lock.withLock { friendsById() }
            if (byId.isEmpty()) return emptyList()
            val watches = groupWatches(activityFor(discoverId), byId).values.flatten().sortedByDescending { it.at }.distinctBy { it.friend.id }
            lock.withLock { watchers[discoverId] = now() to watches }
            watches
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            Log.d(TAG, e) { "Friends: watchers of $discoverId could not be read" }
            emptyList()
        }
    }

    /**
     * [item]'s Discover id: its `plex://movie/…` or `plex://show/…` guid's, else (a movie or show only) found by the
     * outside ids [externalIds] reads; null when there is none.
     */
    suspend fun discoverIdOf(item: MediaItem, externalIds: suspend () -> ExternalIds): String? {
        discoverIdFromGuid(item.guid)?.let { return it }
        if (item.kind != MediaKind.MOVIE && item.kind != MediaKind.SHOW) return null
        val key = item.globalKey
        lock.withLock { if (key in discoverIdsByKey) return discoverIdsByKey[key] }
        return try {
            discoverIds(item.kind, externalIds()).also { id -> lock.withLock { discoverIdsByKey[key] = id } }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            Log.d(TAG, e) { "Friends: no Discover id for ${item.title}" }
            null
        }
    }

    /** The titles friends watched lately, newest first, at most [MAX_TITLES]; empty without friends. */
    suspend fun titles(): List<PlebzFriendTitle> = coroutineScope {
        val byId = lock.withLock { friendsById() }
        if (byId.isEmpty()) return@coroutineScope emptyList()
        val grouped = groupWatches(activity(), byId)
        val ids = grouped.keys.take(MAX_TITLES)
        for (batch in ids.filter { it !in items }.chunked(4)) {
            batch.map { id ->
                async {
                    id to try {
                        resolve(id)
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        Log.d(TAG, e) { "Friends: title $id could not be read" }
                        return@async null
                    }
                }
            }.awaitAll().filterNotNull().forEach { (id, item) -> items[id] = item }
        }
        val titles = ids.mapNotNull { id -> items[id]?.let { PlebzFriendTitle(it, grouped.getValue(id)) } }.sortedByDescending { it.latest.at }
        Log.d(TAG) { "Friends: ${titles.size} titles from ${byId.size} friends" }
        titles
    }

    private suspend fun friendsById(): Map<String, PlexFriend> {
        val at = knownAt
        known?.takeIf { at != null && now() - at < FRIENDS_LIFETIME }?.let { return it }
        return friends().associateBy { it.id }.also {
            known = it
            knownAt = now()
        }
    }

    companion object {
        private const val TAG = "Friends"

        /** Titles the row is built from. */
        const val MAX_TITLES = 40

        /** Titles the row shows. */
        const val ROW_LIMIT = 20

        val FRIENDS_LIFETIME = 6.hours

        /** How long a title's watchers hold. */
        val WATCHERS_LIFETIME = 30.minutes

        private val TITLE_GUID = Regex("^plex://(?:movie|show)/([A-Za-z0-9]{1,64})$")

        /** The id in a `plex://movie/<id>` or `plex://show/<id>` guid; null for any other. */
        fun discoverIdFromGuid(guid: String?): String? = guid?.let { TITLE_GUID.matchEntire(it)?.groupValues?.get(1) }

        private val COLOURS = longArrayOf(0xFFC0587E, 0xFF3D7FB8, 0xFF4F9A6B, 0xFFB07A2E, 0xFF7A62C9, 0xFF2E9AA0)

        /** A friend's colour (ARGB) behind their initial, Plebz 2.x's: the same friend gets the same one everywhere. */
        fun colourOf(name: String): Long = COLOURS[name.sumOf { it.code } % COLOURS.size]

        /** "Anna, Ben, Jonas +2": the first [shown] names, then how many more. */
        fun namesOf(watches: List<PlebzFriendWatch>, shown: Int = 3): String {
            val names = watches.take(shown).joinToString(", ") { it.friend.name }
            val rest = watches.size - shown
            return if (rest > 0) "$names ${T.plebzHome.friendsMore(rest.toString())}" else names
        }

        /**
         * [entries] (newest first) by title, one watch per friend and title (their latest), each title's watches newest
         * first; entries of anyone not among [friends] are dropped. The titles keep the feed's order.
         */
        fun groupWatches(entries: List<PlexWatchActivity>, friends: Map<String, PlexFriend>): Map<String, List<PlebzFriendWatch>> {
            val grouped = LinkedHashMap<String, MutableList<PlebzFriendWatch>>()
            for (entry in entries) {
                val friend = friends[entry.userId] ?: continue
                val watches = grouped.getOrPut(entry.titleId) { mutableListOf() }
                if (watches.any { it.friend.id == friend.id }) continue
                watches += PlebzFriendWatch(friend, entry.at, entry.season, entry.episode)
            }
            return grouped.mapValues { (_, watches) -> watches.sortedByDescending { it.at } }
        }

        /**
         * When a friend watched (Plebz 2.x's `friendWatchWhen`): "heute", "gestern", the weekday within a week ("Di."),
         * else the day and month ("2. Okt."); days in local time, [offsetSeconds] from UTC.
         */
        fun whenLabel(at: Instant, now: Instant, offsetSeconds: (Instant) -> Int = { com.edde746.plezy.presentation.livetv.localUtcOffsetSeconds(it.toEpochMilliseconds()) }): String {
            fun day(instant: Instant) = (instant.epochSeconds + offsetSeconds(instant)).floorDiv(86_400L)
            val watched = day(at)
            val days = day(now) - watched
            return when {
                days <= 0L -> T.plebzHome.today
                days == 1L -> T.plebzHome.yesterday
                days < 7L -> com.edde746.plezy.presentation.livetv.localizedDate(watched, "EEE", T.locale)
                else -> com.edde746.plezy.presentation.livetv.localizedDate(watched, "MMMd", T.locale)
            }
        }
    }
}
