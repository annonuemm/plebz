package com.edde746.plezy.presentation.trailerstage

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.BackendKind
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.MediaLibrary
import com.edde746.plezy.model.primaryTrailer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Plebz: one library the trailer stage may draw from. [genres] maps a genre's display name to this library's own filter
 * value (a Plex genre id belongs to the section that issued it); empty means "genres unknown here", and the selection
 * then drops its genre clause for this library rather than inventing a value.
 */
data class TrailerStageLibrary(
    val client: MediaBackend,
    val libraryId: String,
    val kind: MediaKind,
    val genres: Map<String, String> = emptyMap(),
)

/**
 * Plebz: a title whose trailer is ready to play: the film or series ([item], what the facts name), the extra that is
 * its trailer, and the trailer's self-contained stream address ([MediaBackend.resolveExternalPlayback]: no transcode
 * session and no progress report, so an evening here leaves no trace in the server's dashboard or on a tracker).
 */
data class TrailerStageEntry(val item: MediaItem, val trailer: MediaItem, val url: String, val client: MediaBackend)

/**
 * Plebz: feeds the trailer stage one playable trailer after another (Plebz 2.x's `TrailerStageQueue`).
 *
 * The hard part is the sifting, not the order: a library query answers with titles, and whether a title has a trailer
 * is a request of its own per title. So the queue keeps a pool of candidates drawn in random order and a short run of
 * resolved entries [lookAhead] beyond the one in hand, filled in [scope] while a trailer plays. Titles without a trailer
 * are skipped silently. [examined] and [found] are the honest report of that sifting, which also answers "does my
 * library even have trailers". Main thread only.
 */
class TrailerStageQueue(
    libraries: List<TrailerStageLibrary>,
    val selection: TrailerStageSelection,
    private val scope: CoroutineScope,
    private val upperYear: Int,
    private val random: Random = Random.Default,
    private val pageSize: Int = 30,
    private val lookAhead: Int = 2,
) {
    private class Source(val library: TrailerStageLibrary) {
        var offset = 0
        var drained = false
    }

    private val sources = libraries
        .filter { selection.kind.accepts(it.kind) && selection.canBeServedBy(it.genres) }
        .map(::Source)
    private val candidates = ArrayDeque<Pair<MediaItem, Source>>()
    private val ready = ArrayDeque<TrailerStageEntry>()
    private val seen = HashSet<String>()
    private var filling: Job? = null
    private var disposed = false

    /** Titles whose extras were looked at. */
    var examined = 0
        private set

    /** How many of those had a trailer. */
    var found = 0
        private set

    /** Whether the stage has any library to draw from at all: false when the selection names a kind no library holds. */
    val hasSources: Boolean get() = sources.isNotEmpty()

    /** Every library walked to its end and nothing left. */
    val isExhausted: Boolean get() = ready.isEmpty() && candidates.isEmpty() && sources.all { it.drained }

    /**
     * The next trailer, or null when there are no more. Comes from the look-ahead when it can, and waits only when it
     * is empty (the first call, and after that only when the sifting could not keep up); the next ones are sifted while
     * this one plays.
     */
    suspend fun next(): TrailerStageEntry? {
        while (!disposed) {
            ready.removeFirstOrNull()?.let { entry ->
                fillAhead()
                return entry
            }
            // A scope that ended (the stage gone) fills nothing more.
            if (isExhausted || !scope.isActive) return null
            fillAhead().join()
        }
        return null
    }

    /** Ends the sifting; [next] hands out nothing more. */
    fun dispose() {
        disposed = true
        filling?.cancel()
        candidates.clear()
        ready.clear()
    }

    private fun fillAhead(): Job = filling?.takeIf { it.isActive } ?: scope.launch { fillOnce() }.also { filling = it }

    private suspend fun fillOnce() {
        while (!disposed && ready.size <= lookAhead) {
            if (candidates.isEmpty() && !loadCandidates()) return
            val (item, source) = candidates.removeFirstOrNull() ?: return
            resolve(item, source.library.client)?.let { if (!disposed) ready.addLast(it) }
        }
    }

    /** One title: does it have a trailer, and where does it stream from. One unreachable title doesn't end the evening. */
    private suspend fun resolve(item: MediaItem, client: MediaBackend): TrailerStageEntry? = try {
        val extras = client.fetchExtras(item.id)
        examined++
        primaryTrailer(item, extras)?.let { trailer ->
            client.resolveExternalPlayback(trailer, 0, null, null)?.url?.let { url ->
                found++
                TrailerStageEntry(item, trailer, url, client)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // It counts as examined, so the report stays honest about how much was looked at.
        examined++
        Log.d(TAG, e) { "Trailer stage: a title could not be resolved" }
        null
    }

    /**
     * One more page from every library that still has one, shuffled together (so two libraries don't arrive in
     * alternating blocks); false once none has any left.
     */
    private suspend fun loadCandidates(): Boolean {
        val live = sources.filter { !it.drained }
        if (live.isEmpty()) return false
        val pages = coroutineScope { live.map { source -> async { source to loadPage(source) } }.awaitAll() }
        // Plebz: a title kept in two libraries (Serien and Serien 4K, or on two servers) plays once.
        val drawn = pages.flatMap { (source, items) -> items.filter { seen.add(it.globalKey) && sameTitle(it)?.let(seen::add) != false }.map { it to source } }.shuffled(random)
        candidates.addAll(drawn)
        return drawn.isNotEmpty() || sources.any { !it.drained }
    }

    /** One key for every copy of a title: its kind, name and year; null for a title without a name. */
    private fun sameTitle(item: MediaItem): String? =
        item.title?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { "title:${item.kind}:$it:${item.year ?: ""}" }

    private suspend fun loadPage(source: Source): List<MediaItem> = try {
        val library = source.library
        val query = selection.queryFor(
            library.kind, library.genres, source.offset, pageSize, upperYear,
            excludeOnServer = library.client.backend == BackendKind.PLEX,
        )
        val page = library.client.fetchLibraryPagedContent(library.libraryId, query, library.kind)
        source.offset += page.items.size
        // A short page is the library's end; the total isn't trusted for that (a random sort makes some backends
        // report a total they then don't deliver).
        if (page.items.size < pageSize) source.drained = true
        // Plebz: the server's genre filter takes any title carrying a picked genre; the stage keeps those it is the
        // main genre of, and none carrying an excluded one.
        page.items.filter(selection::admits)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, e) { "Trailer stage: a library page failed" }
        source.drained = true
        emptyList()
    }

    companion object {
        private const val TAG = "TrailerStage"

        /**
         * The libraries the stage may draw from, without their genres: films and series only (a music or photo
         * library has no trailers), and none the viewer hid ([hiddenKeys], [MediaLibrary.hidden]): a library taken off
         * the screens has no business supplying an evening's programme.
         */
        fun librariesFrom(libraries: List<MediaLibrary>, hiddenKeys: Set<String>, clientOf: (MediaLibrary) -> MediaBackend?): List<TrailerStageLibrary> =
            libraries.mapNotNull { library ->
                if (library.hidden || library.globalKey in hiddenKeys) return@mapNotNull null
                if (library.kind != MediaKind.MOVIE && library.kind != MediaKind.SHOW) return@mapNotNull null
                val client = clientOf(library) ?: return@mapNotNull null
                TrailerStageLibrary(client, library.id, library.kind)
            }

        /**
         * The same libraries with each one's genres (name to filter value), all asked at once. A library whose genres
         * can't be read keeps none: the selection then drops its genre clause there, which shows too much rather than
         * silently skipping a whole library.
         */
        suspend fun withGenres(libraries: List<TrailerStageLibrary>): List<TrailerStageLibrary> = coroutineScope {
            libraries.map { library ->
                async {
                    val genres = try {
                        library.client.fetchLibraryGenres(library.libraryId, library.kind)
                            .filter { it.title.isNotBlank() }
                            .associate { it.title to it.filterValue }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d(TAG, e) { "Trailer stage: a library's genres are unavailable" }
                        emptyMap()
                    }
                    library.copy(genres = genres)
                }
            }.awaitAll()
        }
    }
}
