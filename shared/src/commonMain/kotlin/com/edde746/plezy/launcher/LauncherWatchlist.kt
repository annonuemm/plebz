package com.edde746.plezy.launcher

import com.edde746.plezy.catalog.CatalogItem
import com.edde746.plezy.log.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Plebz: what a watchlist leaves out of its titles and a launcher's stage shows: the summary, above all, and the logo.
 * Plex's watchlist names neither; [detail] asks for one title, null where there is no answer. An answer is kept while
 * its title is on the list, so a title costs one request a run. The titles keep their order, picture and name.
 */
class LauncherWatchlist(private val language: () -> String, private val detail: suspend (CatalogItem) -> CatalogItem?) {
    private val lock = Mutex()
    private var known = emptyMap<String, CatalogItem>()
    private var knownIn = ""

    /** [items] with what is known of them after at most [PATIENCE]; the rest follows with the next read. */
    suspend fun complete(items: List<CatalogItem>): List<CatalogItem> {
        val asked = language()
        lock.withLock {
            if (knownIn != asked) known = emptyMap()
            knownIn = asked
            val keys = items.mapTo(HashSet()) { it.identityKey }
            known = known.filterKeys { it in keys }
        }
        withTimeoutOrNull(PATIENCE) {
            val turns = Semaphore(AT_ONCE)
            coroutineScope {
                items.filter { it.overview.isNullOrBlank() && it.identityKey !in known }.map { item ->
                    async {
                        val answer = turns.withPermit { ask(item) } ?: return@async
                        lock.withLock { if (knownIn == asked) known = known + (item.identityKey to answer) }
                    }
                }.awaitAll()
            }
        }
        return items.map { item -> known[item.identityKey]?.let { item.filledFrom(it) } ?: item }
    }

    private suspend fun ask(item: CatalogItem): CatalogItem? = try {
        detail(item)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.d(TAG, e) { "A watchlist title's detail couldn't be read" }
        null
    }

    private fun CatalogItem.filledFrom(detail: CatalogItem) = copy(
        overview = overview?.ifBlank { null } ?: detail.overview,
        logoUrl = logoUrl ?: detail.logoUrl,
        backdropUrl = backdropUrl ?: detail.backdropUrl,
        runtimeMinutes = runtimeMinutes ?: detail.runtimeMinutes,
        genres = genres ?: detail.genres,
        certification = certification ?: detail.certification,
    )

    companion object {
        private const val TAG = "LauncherWatchlist"
        private const val AT_ONCE = 4
        internal val PATIENCE = 10.seconds
    }
}
