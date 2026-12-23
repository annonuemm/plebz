package com.edde746.plezy.trackerprogress

import com.edde746.plezy.model.LibraryPage
import com.edde746.plezy.model.LibraryQuery
import com.edde746.plezy.model.LibrarySortDirection
import com.edde746.plezy.model.MediaFilterField
import com.edde746.plezy.model.MediaItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Library browsing that answers "unwatched" and "last watched" from a tracker-led profile's own state (Plebz, port of
 * Plebz 2.x's `tracker_library_query.dart`).
 *
 * The server evaluates those against the account, which a tracker-led profile shares. So for such a query the library
 * is read whole once (every other filter, the search and the letter jump still asked of the server) and filtered,
 * sorted and paged here. The whole read is kept until the tracker's state changes ([revision]); the profile's own marks
 * since are laid over it again at every page ([overlay]).
 */
class TrackerLibraryPages(private val revision: () -> Int, private val overlay: (MediaItem) -> MediaItem) {
    private class Read(val revision: Int, val items: Deferred<List<MediaItem>>)

    private val reads = HashMap<String, Read>()
    private val lock = Mutex()

    suspend fun page(
        key: String,
        query: LibraryQuery,
        read: suspend (LibraryQuery) -> LibraryPage<MediaItem>,
    ): LibraryPage<MediaItem> {
        val serverQuery = serverQueryOf(query)
        val now = revision()
        val readKey = "$key|$serverQuery"
        var mine: CompletableDeferred<List<MediaItem>>? = null
        val pending = lock.withLock {
            // Reads from before the tracker's state last changed are of no more use.
            reads.entries.removeAll { it.value.revision != now }
            reads[readKey]?.items ?: CompletableDeferred<List<MediaItem>>().also {
                mine = it
                reads[readKey] = Read(now, it)
            }
        }
        mine?.let { deferred ->
            try {
                deferred.complete(readAll(serverQuery, read))
            } catch (e: Throwable) {
                // A failed or cancelled read isn't kept; the next page asks again.
                lock.withLock { if (reads[readKey]?.items === deferred) reads.remove(readKey) }
                deferred.completeExceptionally(e)
                throw e
            }
        }
        var items = pending.await().map(overlay)
        for (clause in query.filters) {
            if (clause.field != MediaFilterField.UNWATCHED) continue
            val wantUnwatched = clause.values.contains("1") != clause.op.isNegated
            items = items.filter { !it.isWatched == wantUnwatched }
        }
        val sort = query.sort
        if (sort != null && sort.field in WATCH_SORTS) {
            val byPlays = sort.field == "viewCount" || sort.field == "playCount"
            val valueOf: (MediaItem) -> Long = { if (byPlays) (it.viewCount ?: 0).toLong() else it.lastViewedAt ?: 0L }
            items = if (sort.direction == LibrarySortDirection.ASCENDING) items.sortedBy(valueOf) else items.sortedByDescending(valueOf)
        }
        val start = query.offset.coerceIn(0, items.size)
        val end = (start + query.limit).coerceIn(start, items.size)
        return LibraryPage(items.subList(start, end), totalCount = items.size, offset = query.offset)
    }

    fun clear() {
        reads.clear()
    }

    companion object {
        /** How much of a library is read at most, and in pages of what size. */
        const val READ_LIMIT = 20_000
        const val READ_PAGE_SIZE = 500

        private val WATCH_SORTS = setOf("lastViewedAt", "datePlayed", "viewCount", "playCount")

        fun needsProfileState(query: LibraryQuery): Boolean =
            query.filters.any { it.field == MediaFilterField.UNWATCHED } || query.sort?.field in WATCH_SORTS

        internal fun serverQueryOf(query: LibraryQuery): LibraryQuery = query.copy(
            offset = 0,
            limit = READ_PAGE_SIZE,
            filters = query.filters.filter { it.field != MediaFilterField.UNWATCHED },
            sort = query.sort?.takeIf { it.field !in WATCH_SORTS },
        )

        private suspend fun readAll(query: LibraryQuery, read: suspend (LibraryQuery) -> LibraryPage<MediaItem>): List<MediaItem> {
            val items = mutableListOf<MediaItem>()
            while (items.size < READ_LIMIT) {
                val page = read(query.copy(offset = items.size))
                items += page.items
                if (page.items.isEmpty() || items.size >= page.totalCount) break
            }
            return items
        }
    }
}
