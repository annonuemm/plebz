package com.edde746.plezy.presentation.home

import com.edde746.plezy.log.Log
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.MediaLibrary
import com.edde746.plezy.model.normalizeSearchText
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.math.pow
import kotlin.random.Random
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * Plebz: "Weil du das gesehen hast" for the home screen (Plebz 2.x's `RecommendationsService`), built out of the
 * viewer's own libraries. A handful of titles the viewer watched, rated highly or marked a favourite become the seeds;
 * each seed is handed to its server's own "more like this" ([related], the call behind the detail page's related row).
 * What comes back is merged by title across servers, and anything the viewer has already dealt with is dropped. Only
 * titles on a server can appear: the related endpoints answer out of the library, never out of a catalog.
 *
 * [recentlyViewed] reads a library's titles by when they were last watched (a Plex section without its collections: a
 * library that hides collection members would otherwise answer with collections and give no seed); [related] a seed's
 * related titles. A failure of either costs the row only that library or seed.
 */
class PlebzRecommendations(
    private val recentlyViewed: suspend (MediaLibrary) -> List<MediaItem>,
    private val related: suspend (MediaItem) -> List<MediaItem>,
) {
    /**
     * Recommendations across [libraries], best first, or empty when there is nothing to go on. [excludeKeys] (global
     * keys) and [excludeItems] are shown elsewhere already (Continue Watching above all); [underWay] (Continue
     * Watching) seeds too, an episode standing for its series; [liked] are titles asked for more of, [disliked] copy
     * keys kept out ("Weniger davon"), [heldBack] copy keys whose likes count a quarter. [rotation] ([rotationAt]) moves
     * the whole reading, so the row holds still for a period and reads differently in the next.
     */
    suspend fun recommend(
        libraries: List<MediaLibrary>,
        excludeKeys: Set<String> = emptySet(),
        excludeItems: List<MediaItem> = emptyList(),
        underWay: List<MediaItem> = emptyList(),
        liked: List<MediaItem> = emptyList(),
        disliked: Set<String> = emptySet(),
        heldBack: Set<String> = emptySet(),
        limit: Int = 20,
        rotation: Long = 0,
    ): List<MediaItem> = coroutineScope {
        val scan = scan(libraries, underWay, liked, rotation)
        val seeds = scan.seeds
        if (seeds.isEmpty()) return@coroutineScope emptyList()
        val seedKeys = seeds.mapTo(HashSet()) { it.globalKey }
        val likedKeys = liked.mapTo(HashSet()) { copyKeyOf(it) }
        // One title is one title, whichever server holds it: identity is the copy key (kind, title, year).
        val excluded = buildSet {
            seeds.forEach { add(copyKeyOf(it)) }
            excludeItems.forEach { add(copyKeyOf(it)) }
            addAll(scan.dealtWith)
            addAll(disliked)
        }
        val lists = seeds.map { seed -> async { runCatching { related(seed) }.getOrElse { e -> Log.d(TAG, e) { "related lookup failed for ${seed.globalKey}" }; emptyList() } } }.awaitAll()
        val fromLiked = seeds.map { copyKeyOf(it) in likedKeys }

        // Round-robin rather than seed by seed, so one favourite cannot fill the row; [rotation] moves which seed speaks
        // first and how far down each list the round starts.
        val ordered = rotated(lists, rotation)
        val orderedFromLiked = rotated(fromLiked, rotation)
        val order = mutableListOf<String>()
        val copies = HashMap<String, MutableList<MediaItem>>()
        val votes = HashMap<String, MutableSet<Int>>()
        val longest = ordered.maxOfOrNull { it.size } ?: 0
        for (round in 0 until longest) {
            for ((list, items) in ordered.withIndex()) {
                if (round >= items.size) continue
                // Each list read from its own starting point, wrapping: a rotation deep into a short list still offers it.
                val item = items[((rotation + round) % items.size).toInt()]
                if (item.globalKey in excludeKeys || item.globalKey in seedKeys) continue
                if (!item.isTitle || dealtWith(item)) continue
                val key = copyKeyOf(item)
                if (key in excluded) continue
                votes.getOrPut(key) { HashSet() }.add(if (orderedFromLiked[list]) -1 - list else list)
                val known = copies[key]
                if (known == null) {
                    order += key
                    copies[key] = mutableListOf(item)
                } else if (known.none { it.globalKey == item.globalKey }) {
                    known += item
                }
            }
        }

        // A weighted draw (Efraimidis–Spirakis, u^(1/w) highest first) seeded by [rotation]: a title several seeds name
        // is likelier to go first, doubly so from a liked seed, a quarter as likely when like a disliked one, but none
        // holds the front for good.
        fun weight(key: String): Double {
            val base = votes.getValue(key).sumOf { if (it < 0) 2.0 else 1.0 }
            return if (key in heldBack) base / 4 else base
        }
        val random = Random(rotation)
        val draw = order.associateWith { random.nextDouble().pow(1 / weight(it)) }
        val picked = order.sortedByDescending { draw.getValue(it) }.take(limit).map { key -> copies.getValue(key).sortedWith(PlebzCopyOrder).first() }
        Log.d(TAG) { "Recommendations: ${seeds.size} seeds → ${picked.size} titles (rotation $rotation)" }
        picked
    }

    /**
     * The copy keys of the titles [item]'s server calls like it ("Weniger davon" holds them back), without [item]
     * itself; empty when the server doesn't answer.
     */
    suspend fun relatedKeys(item: MediaItem): List<String> {
        val own = copyKeyOf(item)
        val items = runCatching { related(item) }.getOrElse { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.d(TAG, e) { "related lookup failed for ${item.globalKey}" }
            emptyList()
        }
        return items.filter { it.isTitle }.map(::copyKeyOf).filter { it != own }.distinct()
    }

    private class Scan(val seeds: List<MediaItem>, val dealtWith: Set<String>)

    /**
     * The seeds and every title the scan showed watched or under way (by copy key). Up to [MAX_FAVOURITE_SEEDS] liked
     * and favourite titles, [MAX_UNDER_WAY_SEEDS] under way, [MAX_RATED_SEEDS] rated [RATED_SEED_THRESHOLD] or better,
     * then what was watched last across every library; room left over goes to the others beyond their share.
     */
    private suspend fun scan(libraries: List<MediaLibrary>, underWay: List<MediaItem>, liked: List<MediaItem>, rotation: Long): Scan = coroutineScope {
        val underWaySeeds = underWay.mapNotNull { item ->
            val seriesId = when (item.kind) {
                MediaKind.EPISODE -> item.grandparentId
                MediaKind.SEASON -> item.grandparentId ?: item.parentId
                else -> null
            }
            when {
                seriesId != null -> MediaItem(
                    id = seriesId,
                    backend = item.backend,
                    kind = MediaKind.SHOW,
                    title = item.grandparentTitle ?: item.parentTitle ?: "",
                    serverId = item.serverId,
                )
                item.isTitle -> item
                else -> null
            }
        }
        // The libraries the viewer is watching in come first.
        val busy = underWay.mapNotNullTo(HashSet()) { it.libraryGlobalKey }
        val eligible = libraries.filter { it.kind == MediaKind.MOVIE || it.kind == MediaKind.SHOW || it.kind == MediaKind.UNKNOWN }
        val candidates = (eligible.filter { it.globalKey in busy } + eligible.filter { it.globalKey !in busy }).take(MAX_SEED_LIBRARIES)
        if (candidates.isEmpty() && underWaySeeds.isEmpty() && liked.isEmpty()) return@coroutineScope Scan(emptyList(), emptySet())

        val pages = candidates.map { library ->
            async { runCatching { recentlyViewed(library) }.getOrElse { e -> Log.d(TAG, e) { "seed scan failed on ${library.title}" }; emptyList() } }
        }.awaitAll()
        val favourites = mutableListOf<MediaItem>()
        val rated = mutableListOf<MediaItem>()
        val watched = mutableListOf<MediaItem>()
        val dealtWith = HashSet<String>()
        for (item in pages.flatten()) {
            if (!item.isTitle) continue
            if (dealtWith(item)) dealtWith += copyKeyOf(item)
            when {
                item.isFavorite == true -> favourites += item
                (item.userRating ?: 0.0) >= RATED_SEED_THRESHOLD -> rated += item
                item.isWatched || (item.viewCount ?: 0) > 0 || item.isPartiallyWatched -> watched += item
            }
        }
        watched.sortByDescending { it.recencySortKey }
        val likedPool = (liked + favourites).shuffled(Random(rotation))
        val ratedPool = rated.shuffled(Random(rotation + 1))

        val seeds = mutableListOf<MediaItem>()
        val seen = HashSet<String>()
        fun take(from: List<MediaItem>, most: Int) {
            var taken = 0
            for (item in from) {
                if (seeds.size >= MAX_SEEDS || taken >= most) return
                if (!seen.add(copyKeyOf(item))) continue
                seeds += item
                taken++
            }
        }
        take(likedPool, MAX_FAVOURITE_SEEDS)
        take(underWaySeeds, MAX_UNDER_WAY_SEEDS)
        take(ratedPool, MAX_RATED_SEEDS)
        take(watched, MAX_SEEDS)
        take(likedPool, MAX_SEEDS)
        take(underWaySeeds, MAX_SEEDS)
        take(ratedPool, MAX_SEEDS)
        if (seeds.isEmpty()) {
            Log.d(TAG) { "Recommendations: no seeds in ${candidates.size} libraries (${pages.sumOf { it.size }} titles scanned, ${underWay.size} under way)" }
        }
        Scan(seeds, dealtWith)
    }

    companion object {
        private const val TAG = "Recommendations"

        /** How many libraries are read for seeds. */
        const val MAX_SEED_LIBRARIES = 8

        /** How many titles are asked "what is like this". */
        const val MAX_SEEDS = 10
        const val MAX_FAVOURITE_SEEDS = 3
        const val MAX_RATED_SEEDS = 3
        const val MAX_UNDER_WAY_SEEDS = 3

        /** A personal rating at or above this (of 10) makes a title a seed. */
        const val RATED_SEED_THRESHOLD = 8.0

        /** How far down each library's recently watched list to look for seeds. */
        const val SEED_SCAN_LIMIT = 20

        /** How long one reading of the row holds: through an evening, never the same twenty morning and night. */
        val ROTATION_PERIOD = 3.hours

        fun rotationAt(now: Instant): Long = now.toEpochMilliseconds() / ROTATION_PERIOD.inWholeMilliseconds

        /** The key one title goes by on every server: kind, title and year, or the item itself without those. */
        fun copyKeyOf(item: MediaItem): String = plebzTitleKey(item) ?: "self:${item.globalKey}"

        private fun <T> rotated(lists: List<T>, rotation: Long): List<T> {
            if (lists.size < 2) return lists
            val offset = (rotation % lists.size).toInt()
            return if (offset == 0) lists else lists.drop(offset) + lists.take(offset)
        }

        /** Watched, or under way (a resume point, a series some of whose episodes are behind the viewer). */
        private fun dealtWith(item: MediaItem) = item.isWatched || item.hasActiveProgress || item.isPartiallyWatched
    }
}

/** Plebz: a film or a series, the titles the home screen's own rows offer. */
internal val MediaItem.isTitle: Boolean get() = kind == MediaKind.MOVIE || kind == MediaKind.SHOW

/** Plebz: kind, title and year (Plebz 2.x's `mediaSearchTitleKey`), or null without a title or a year. */
internal fun plebzTitleKey(item: MediaItem): String? {
    val title = normalizeSearchText(item.title)
    val year = item.year ?: return null
    if (title.isEmpty()) return null
    return "ty|${item.kind.name}|$title|$year"
}

/** Plebz: copies of one title, the best first: highest resolution, then library, server and key (2.x's order). */
internal val PlebzCopyOrder: Comparator<MediaItem> =
    compareByDescending<MediaItem> { copy -> copy.mediaVersions.orEmpty().maxOfOrNull { it.height ?: 0 } ?: 0 }
        .thenBy { it.libraryTitle.orEmpty() }
        .thenBy { it.serverName.orEmpty() }
        .thenBy { it.globalKey }
