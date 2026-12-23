package com.edde746.plezy.trackerprogress

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.ExternalIds
import com.edde746.plezy.model.LibraryPage
import com.edde746.plezy.model.LibraryQuery
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** How a tracker-led profile's sync stands, for its settings rows. */
data class TrackerSyncStatus(
    val active: Boolean = false,
    val syncing: Boolean = false,
    /** The last sync failed; a retry is on its way. */
    val failed: Boolean = false,
    /** When Simkl last answered a sync (epoch ms); null before the first. */
    val lastSyncAtMs: Long? = null,
    val movies: Int = 0,
    val shows: Int = 0,
)

/**
 * Keeps a tracker-led profile's watch state (Plebz, port of Plebz 2.x's `tracker_progress_controller.dart`): reads it
 * from disk, asks Simkl and the servers again, and hands [PlebzProgressRouting] the overlay to lay over every server
 * item and itself as the [TrackerProgressProvider] the backends ask instead of the server.
 *
 * Bound by the session whenever the profile, its choice, its Simkl session or the connected servers change ([bind]); a
 * profile that keeps its progress on the server hands everything back and costs nothing.
 *
 * What Plebz 2.x learnt on big libraries and slow boxes is kept: the id indexes live on disk and are read again only
 * after [INDEX_LIFETIME] (whole after [WHOLE_INDEX_LIFETIME], else only what was added), a server whose index failed is
 * left alone for [indexRetryDelay], a failed sync is tried again after [retryDelays], a position left while playing is
 * echoed only once playback rests ([POSITION_ECHO_DELAY]), and own changes stand ([PATCH_LIFETIME]) until the tracker
 * says something newer.
 */
class TrackerProgressController(
    private val scope: CoroutineScope,
    private val rootDirectory: String,
    private val clock: Clock = Clock.System,
    private val retryDelays: List<Duration> = DEFAULT_RETRY_DELAYS,
    private val indexRetryDelay: Duration = INDEX_RETRY_DELAY,
) : TrackerProgressProvider {
    private var profileId: String? = null
    private var simkl: SimklSyncApi? = null
    private var servers: Map<String, ExternalIdIndexSource> = emptyMap()
    private var files: TrackerWatchFiles? = null

    @Volatile private var state: TrackerWatchState = TrackerWatchState.EMPTY

    @Volatile private var indexes: Map<String, Map<String, ExternalIds>> = emptyMap()

    @Volatile private var patches: Map<String, LocalWatchPatch> = emptyMap()

    @Volatile private var generation = 0

    @Volatile private var changeStamp = 0
    private val indexedAt = HashMap<String, Long>()
    private val indexWholeAt = HashMap<String, Long>()
    private val indexNewest = HashMap<String, Long>()
    private val indexFailedAt = HashMap<String, Long>()
    private val indexesRead = HashSet<String>()
    private val indexLock = Mutex()

    private class Kept<T>(val atMs: Long, val stamp: Int, val value: Deferred<T>)

    private val cacheLock = Mutex()
    private val episodeLists = LinkedHashMap<String, Kept<List<MediaItem>>>()
    private val continueWatching = HashMap<String, Kept<List<MediaItem>>>()
    private val recentTitles = HashMap<String, Kept<List<MediaItem>>>()

    private var refreshing: Deferred<Unit>? = null

    /** Writes launched on their own, joined by [flush]; finished ones are dropped as new ones come. */
    @OptIn(ExperimentalAtomicApi::class)
    private val writes = AtomicReference(emptyList<Job>())

    /** Keeps [job] for [flush]; marks and lookups launch writes from any thread. */
    @OptIn(ExperimentalAtomicApi::class)
    private fun keepWrite(job: Job) {
        while (true) {
            val current = writes.load()
            if (writes.compareAndSet(current, current.filterNot { it.isCompleted } + job)) return
        }
    }
    private var echoJob: Job? = null
    private var retryJob: Job? = null
    private var failedSyncs = 0

    private val libraryPages = TrackerLibraryPages(revision = { revisionState.value }, overlay = PlebzProgressRouting::overlay)

    private val statusState = MutableStateFlow(TrackerSyncStatus())
    val status: StateFlow<TrackerSyncStatus> = statusState.asStateFlow()

    private val revisionState = MutableStateFlow(0)

    /**
     * Counts up whenever what the tracker or the servers said changed, not for changes made here (their own watch
     * events already show those). Screens listing many titles fetch again on it.
     */
    val revision: StateFlow<Int> = revisionState.asStateFlow()

    /** Whether a tracker keeps the active profile's watch state. */
    val isActive: Boolean get() = simkl != null

    /** The ids of [itemId] on [serverId], if its server named them. */
    fun idsOf(serverId: String, itemId: String): ExternalIds? = indexes[serverId]?.get(itemId)

    suspend fun bind(profileId: String?, trackerLed: Boolean, simkl: SimklSyncApi?, servers: Map<String, ExternalIdIndexSource>) {
        if (!trackerLed || simkl == null || profileId == null) {
            deactivate()
            return
        }
        this.simkl = simkl
        this.servers = servers.toMap()
        if (profileId != this.profileId) {
            val generation = ++generation
            this.profileId = profileId
            state = TrackerWatchState.EMPTY
            patches = emptyMap()
            retryJob?.cancel()
            failedSyncs = 0
            clearIndexes()
            val files = TrackerWatchFiles("$rootDirectory/${TrackerWatchFiles.safe(profileId)}")
            this.files = files
            statusState.value = TrackerSyncStatus(active = true)
            publish()
            val kept = files.readState()
            val keptPatches = files.readPatches()
            if (generation != this.generation) return
            state = kept
            patches = keptPatches
            readKeptIndexes()
            if (generation != this.generation) return
            publish(contentChanged = true)
        } else if (readKeptIndexes()) {
            publish(contentChanged = true)
        }
        refresh()
    }

    /** Reads the index kept on disk for each server this profile hasn't looked for one yet; true when one was found. */
    private suspend fun readKeptIndexes(): Boolean = indexLock.withLock {
        val files = files ?: return@withLock false
        val generation = generation
        val fresh = servers.keys.filter { indexesRead.add(it) }
        var found = false
        val grown = indexes.toMutableMap()
        for (serverId in fresh) {
            val ids = files.readIndex(serverId)
            val marks = files.readIndexMarks(serverId)
            if (generation != this.generation) return@withLock false
            if (ids.isEmpty() || serverId in grown) continue
            grown[serverId] = ids
            found = true
            // An index kept without its read times is read whole once more.
            if (marks == null) continue
            indexedAt[serverId] = marks.readAtMs
            indexWholeAt[serverId] = marks.wholeAtMs
            marks.newest?.let { indexNewest[serverId] = it }
        }
        indexes = grown
        found
    }

    private fun clearIndexes() {
        indexes = emptyMap()
        indexedAt.clear()
        indexWholeAt.clear()
        indexNewest.clear()
        indexFailedAt.clear()
        indexesRead.clear()
        episodeLists.clear()
        continueWatching.clear()
        recentTitles.clear()
        libraryPages.clear()
    }

    /** Asks Simkl what changed, and each server for its ids where they have grown old; one pass at a time. */
    fun refresh(): Deferred<Unit> = refreshing ?: scope.async { refreshPass(full = false) }.also { pass ->
        refreshing = pass
        pass.invokeOnCompletion { if (refreshing === pass) refreshing = null }
    }

    /** "Jetzt abgleichen": Simkl whole rather than what changed, every server's ids anew. True when Simkl answered. */
    suspend fun syncNow(): Boolean {
        refreshing?.await()
        if (!isActive) return false
        cacheLock.withLock { episodeLists.clear() }
        val pass = scope.async { refreshPass(full = true) }
        refreshing = pass
        pass.invokeOnCompletion { if (refreshing === pass) refreshing = null }
        pass.await()
        return isActive && !statusState.value.failed
    }

    private suspend fun refreshPass(full: Boolean) {
        val generation = generation
        val simkl = simkl ?: return
        val files = files ?: return
        statusState.update { it.copy(syncing = true) }
        try {
            refreshWith(simkl, files, generation, full)
        } finally {
            if (generation == this.generation) statusState.update { it.copy(syncing = false) }
        }
    }

    private suspend fun refreshWith(simkl: SimklSyncApi, files: TrackerWatchFiles, generation: Int, full: Boolean) {
        var changed = false
        try {
            val next = SimklWatchSync(simkl).refresh(if (full) state.withoutSyncMarks() else state)
            if (generation != this.generation) return
            failedSyncs = 0
            retryJob?.cancel()
            if (next !== state) {
                state = next
                changed = true
                files.writeState(next)
            }
            statusState.update { it.copy(failed = false, lastSyncAtMs = nowMs(), movies = next.movies.size, shows = next.shows.size) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (generation != this.generation) return
            // Not left until the next start: a first sync that failed kept the profile blank until Simkl was reconnected.
            failedSyncs++
            statusState.update { it.copy(failed = true) }
            scheduleRetry()
            Log.w(TAG, e) { "Simkl sync failed (attempt $failedSyncs), trying again later" }
        }
        readKeptIndexes()
        if (generation != this.generation) return
        for ((serverId, client) in servers) {
            if (readIndex(serverId, client, files, generation, full)) changed = true
            if (generation != this.generation) return
        }
        val stale = nowMs() - PATCH_LIFETIME.inWholeMilliseconds
        val before = patches
        patches = before.filterValues { it.atMs >= stale }
        if (patches.size != before.size) files.writePatches(patches)
        if (changed || patches.size != before.size) publish(contentChanged = changed)
        Log.i(TAG) {
            "${state.movies.size} films, ${state.shows.size} series, ${state.playback.size} paused, ${patches.size} own changes waiting"
        }
        if (patches.isNotEmpty()) echoAfter(PATCH_ECHO_CHECK)
    }

    /** Reads [serverId]'s id index when it has grown old; true when it changed. */
    private suspend fun readIndex(serverId: String, client: ExternalIdIndexSource, files: TrackerWatchFiles, generation: Int, full: Boolean): Boolean {
        val now = nowMs()
        val at = indexedAt[serverId]
        if (!full && at != null && now - at < INDEX_LIFETIME.inWholeMilliseconds) return false
        val failedAt = indexFailedAt[serverId]
        if (!full && failedAt != null && now - failedAt < indexRetryDelay.inWholeMilliseconds) return false
        try {
            val known = indexes[serverId]
            val wholeAt = indexWholeAt[serverId]
            val addedSince = if (full || known == null || wholeAt == null || now - wholeAt >= WHOLE_INDEX_LIFETIME.inWholeMilliseconds) {
                null
            } else {
                indexNewest[serverId]
            }
            val read = client.fetchExternalIdIndex(addedSince)
            if (generation != this.generation) return false
            val readAt = nowMs()
            indexedAt[serverId] = readAt
            indexFailedAt.remove(serverId)
            if (read.complete) {
                indexWholeAt[serverId] = readAt
                indexNewest.remove(serverId)
            }
            read.newest?.let { newest -> if (newest > (indexNewest[serverId] ?: 0L)) indexNewest[serverId] = newest }
            if (!read.complete) Log.d(TAG) { "${read.ids.size} titles added on $serverId since the last read" }
            val index = if (read.complete) read.ids else known.orEmpty() + read.ids
            files.writeIndexMarks(serverId, IndexReadMarks(readAt, indexWholeAt[serverId] ?: readAt, indexNewest[serverId]))
            // The same ids again change nothing on screen: no reason to have every page fetch anew.
            if (known == index) return false
            indexLock.withLock { indexes = indexes + (serverId to index) }
            files.writeIndex(serverId, index)
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (generation != this.generation) return false
            indexFailedAt[serverId] = nowMs()
            Log.w(TAG, e) { "ids of $serverId could not be read, next try in ${indexRetryDelay.inWholeMinutes} min" }
            return false
        }
    }

    private fun scheduleRetry() {
        retryJob?.cancel()
        val delay = retryDelays[(failedSyncs - 1).coerceIn(0, retryDelays.lastIndex)]
        retryJob = scope.launch {
            delay(delay)
            refresh()
        }
    }

    /** A watched or unwatched mark ([watched]) or a resume position ([offsetMs]) made here on [serverId]'s [itemId]. */
    fun noteLocalChange(serverId: String, itemId: String, watched: Boolean?, offsetMs: Long?) {
        if (!isActive) return
        patches = patches + (LocalWatchPatch.keyOf(serverId, itemId) to LocalWatchPatch(watched, offsetMs, nowMs()))
        // Kept on disk: a position left here must survive the app being closed before the tracker has it.
        val files = files
        val kept = patches
        keepWrite(scope.launch { files?.writePatches(kept) })
        publish()
        echoAfter(if (watched == null) POSITION_ECHO_DELAY else ECHO_DELAY)
    }

    private fun echoAfter(wait: Duration) {
        echoJob?.cancel()
        echoJob = scope.launch {
            delay(wait)
            refresh()
        }
    }

    private fun publish(contentChanged: Boolean = false) {
        changeStamp++
        if (simkl != null) PlebzProgressRouting.activate(TrackerWatchOverlay(state, ::idsOf, patches), this)
        if (contentChanged) revisionState.value++
    }

    private fun deactivate() {
        if (profileId == null && simkl == null) return
        generation++
        echoJob?.cancel()
        retryJob?.cancel()
        failedSyncs = 0
        profileId = null
        simkl = null
        servers = emptyMap()
        files = null
        state = TrackerWatchState.EMPTY
        patches = emptyMap()
        clearIndexes()
        PlebzProgressRouting.deactivate()
        statusState.value = TrackerSyncStatus()
        revisionState.value++
    }

    // TrackerProgressProvider

    override suspend fun continueWatching(client: MediaBackend, count: Int?, excludedLibraryIds: Set<String>): List<MediaItem> {
        // Home and every library page ask in turn; one answer serves them all for a minute, while nothing changed.
        val key = "${client.serverId.value}|$count|${excludedLibraryIds.sorted().joinToString(",")}"
        return kept(continueWatching, key, CONTINUE_WATCHING_LIFETIME) {
            TrackerContinueWatching(state, indexes[client.serverId.value].orEmpty(), ::episodesOf).fetch(client, count, excludedLibraryIds)
        }
    }

    override suspend fun prepareItem(client: MediaBackend, itemId: String) {
        ensureIdsOf(client, itemId)
    }

    override suspend fun nextEpisode(client: MediaBackend, item: MediaItem?): MediaItem? {
        if (item == null || item.kind != MediaKind.SHOW) return null
        return try {
            ensureIdsOf(client, item.id)
            TrackerContinueWatching(state, indexes[client.serverId.value].orEmpty(), ::episodesOf).nextEpisodeOf(client, item.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, e) { "next episode of ${item.id} unknown" }
            null
        }
    }

    override suspend fun recentlyWatched(client: MediaBackend): List<MediaItem> =
        kept(recentTitles, client.serverId.value, null) {
            TrackerContinueWatching(state, indexes[client.serverId.value].orEmpty()).recentlyWatched(client)
        }

    override suspend fun libraryPage(
        client: MediaBackend,
        libraryId: String,
        query: LibraryQuery,
        libraryKind: MediaKind?,
        read: suspend (LibraryQuery) -> LibraryPage<MediaItem>,
    ): LibraryPage<MediaItem>? {
        if (!TrackerLibraryPages.needsProfileState(query)) return null
        return libraryPages.page("${client.serverId.value}|$libraryId|$libraryKind", query, read)
    }

    /**
     * [showId]'s episodes on [client]'s server, read at most once per [EPISODE_LIST_LIFETIME] and laid over with the
     * profile's state anew each time, so what was watched since shows.
     */
    private suspend fun episodesOf(client: MediaBackend, showId: String): List<MediaItem> =
        kept(episodeLists, "${client.serverId.value}|$showId", EPISODE_LIST_LIFETIME, everyChange = false) {
            TrackerContinueWatching.loadEpisodes(client, showId)
        }.map(PlebzProgressRouting::overlay)

    /**
     * One answer per key, reused while younger than [lifetime] (any age when null) and, unless [everyChange] is false,
     * while nothing the profile watched changed since. A failed answer isn't kept.
     */
    private suspend fun <T> kept(
        cache: MutableMap<String, Kept<T>>,
        key: String,
        lifetime: Duration?,
        everyChange: Boolean = true,
        load: suspend () -> T,
    ): T {
        val now = nowMs()
        var mine: CompletableDeferred<T>? = null
        val answer = cacheLock.withLock {
            val held = cache[key]
            val fresh = held != null && (!everyChange || held.stamp == changeStamp) &&
                (lifetime == null || now - held.atMs < lifetime.inWholeMilliseconds)
            if (fresh) {
                held!!.value
            } else {
                CompletableDeferred<T>().also {
                    mine = it
                    cache[key] = Kept(now, changeStamp, it)
                    // Bounded: every series opened adds one list.
                    if (cache === episodeLists && episodeLists.size > EPISODE_LISTS_KEPT) episodeLists.remove(episodeLists.keys.first())
                }
            }
        }
        mine?.let { deferred ->
            try {
                deferred.complete(load())
            } catch (e: Throwable) {
                cacheLock.withLock { if (cache[key]?.value === deferred) cache.remove(key) }
                deferred.completeExceptionally(e)
                throw e
            }
        }
        return answer.await()
    }

    /**
     * Makes sure [itemId]'s ids on [client]'s server are known, asking the server for this one title when its library
     * listing didn't name it (a copy added since, a library on a server that came online later). Without them a
     * series' page knows nothing the tracker says about it.
     */
    private suspend fun ensureIdsOf(client: MediaBackend, itemId: String) {
        val serverId = client.serverId.value
        if (indexes[serverId]?.containsKey(itemId) == true) return
        val generation = generation
        val ids = client.fetchExternalIds(itemId)
        if (generation != this.generation) return
        if (!ids.hasCatalogIds) {
            Log.i(TAG) { "$serverId/$itemId names no ids, cannot be matched" }
            return
        }
        val index = indexLock.withLock {
            (indexes[serverId].orEmpty() + (itemId to ids)).also { indexes = indexes + (serverId to it) }
        }
        val files = files
        keepWrite(scope.launch { files?.writeIndex(serverId, index) })
        publish()
    }

    private fun nowMs(): Long = clock.now().toEpochMilliseconds()

    /** Done once what was learnt so far is on disk (tests). */
    @OptIn(ExperimentalAtomicApi::class)
    internal suspend fun flush() {
        writes.exchange(emptyList()).forEach { it.join() }
        files?.idle()
    }

    companion object {
        private const val TAG = "TrackerProgress"

        /** How long a change made here is kept at most; it gives way sooner to anything newer the tracker says. */
        val PATCH_LIFETIME = 30.days

        /** How soon the tracker is asked again while changes made here wait for its echo. */
        val PATCH_ECHO_CHECK = 3.minutes

        /** How soon after a mark made here the tracker is asked again. */
        val ECHO_DELAY = 30.seconds

        /**
         * The same after a playback position. Playing leaves one every few seconds, each moving the echo on: longer than
         * that gap, the tracker is asked once playback stopped or paused, never while it runs.
         */
        val POSITION_ECHO_DELAY = 90.seconds

        /** How old a server's id index may grow before it is asked again (kept on disk with its read times). */
        val INDEX_LIFETIME = 1.hours

        /** How old the last whole read may grow; in between the server is asked only for what was added since. */
        val WHOLE_INDEX_LIFETIME = 7.days

        /** How long a series' episode list is reused: the passes at start, the library and the series' page share it. */
        val EPISODE_LIST_LIFETIME = 10.minutes

        /** How long a server whose id index couldn't be read is left alone; its last index stays in use meanwhile. */
        val INDEX_RETRY_DELAY = 15.minutes

        /** After a failed sync, when to try again: sooner first, then less often. */
        val DEFAULT_RETRY_DELAYS = listOf(1.minutes, 5.minutes, 15.minutes)

        val CONTINUE_WATCHING_LIFETIME = 1.minutes

        private const val EPISODE_LISTS_KEPT = 24
    }
}
