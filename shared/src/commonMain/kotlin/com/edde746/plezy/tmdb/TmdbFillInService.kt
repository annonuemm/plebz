package com.edde746.plezy.tmdb

import com.edde746.plezy.catalog.CatalogItem
import com.edde746.plezy.catalog.catalogItem
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.ExternalIds
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/**
 * Plebz: what a TMDB lookup runs for, once episodes and seasons are folded into their series ([forItem]). [ids] are the
 * ids known without asking anyone (catalog titles carry them); a library title's live on its server, asked for with
 * [serverId] and [serverItemId].
 */
data class TmdbSubject(
    val cacheKey: String,
    val movie: Boolean,
    val serverId: String? = null,
    val serverItemId: String? = null,
    val ids: ExternalIds = ExternalIds(),
    /**
     * Whether a summary may be filled in: a movie's, a show's or a catalog title's. An episode's lookup runs under its
     * series, right for a logo and wrong for a summary (it would caption one episode with the whole series' plot); nor
     * while spoilers are hidden.
     */
    val fillsSummary: Boolean = true,
) {
    companion object {
        /** A catalog title's subject, by its ids ([fallbackKey] names it without a TMDB id); null for anything but film and series. */
        fun forCatalog(catalog: CatalogItem, fallbackKey: String = catalog.title): TmdbSubject? {
            if (catalog.kind != MediaKind.MOVIE && catalog.kind != MediaKind.SHOW) return null
            val movie = catalog.kind == MediaKind.MOVIE
            val ids = ExternalIds(imdb = catalog.ids.imdb, tmdb = catalog.ids.tmdb, tvdb = catalog.ids.tvdb)
            if (!ids.hasCatalogIds) return null
            val key = catalog.ids.tmdb?.let { "tmdb:${if (movie) "movie" else "tv"}:$it" } ?: "catalog:${catalog.source.id}:$fallbackKey"
            return TmdbSubject(key, movie, ids = ids)
        }

        /** [item]'s subject: itself for movies and shows, its series below one; null for music and everything else. */
        fun forItem(item: MediaItem): TmdbSubject? {
            item.catalogItem?.let { return forCatalog(it, item.id) }
            return when (item.kind) {
                MediaKind.MOVIE -> TmdbSubject(item.globalKey, true, item.serverId, item.id)
                MediaKind.SHOW -> TmdbSubject(item.globalKey, false, item.serverId, item.id)
                MediaKind.EPISODE, MediaKind.SEASON -> {
                    // The show's own id, not the episode's: external ids are recorded on the series.
                    val seriesId = (if (item.kind == MediaKind.EPISODE) item.grandparentId else item.grandparentId ?: item.parentId)
                    val seriesKey = item.seriesGlobalKey
                    if (seriesId == null || seriesKey == null) null else TmdbSubject(seriesKey, false, item.serverId, seriesId, fillsSummary = false)
                }
                else -> null
            }
        }
    }
}

/** An answer as stored: [at] is when it was resolved, epoch milliseconds; an empty one is a remembered miss. */
@Serializable
data class TmdbStoredFillIn(val logo: String? = null, val summary: String? = null, val at: Long) {
    val fillIn: TmdbFillIn get() = TmdbFillIn(logo, summary)
}

/** Where answers survive a restart. */
interface TmdbFillInStore {
    suspend fun load(): Map<String, TmdbStoredFillIn>

    suspend fun save(entries: Map<String, TmdbStoredFillIn>)

    suspend fun clear()
}

/**
 * Plebz: fills in what the media server did not supply — clear logos, and the summary catalog rows arrive without — from
 * the user's own TMDB key, as Plebz 2.x's `TmdbFillInService`. Plex carries a logo only when its agent or a poster tool
 * supplied one; catalog titles (Seerr) carry none at all.
 *
 * Every answer is remembered, which is the point: one title costs a request to the media server (its external ids) and
 * one to TMDB, and the surfaces that show logos change title with every press. So answers survive restarts ([store]),
 * misses are remembered too ([MISS_TTL], hits [HIT_TTL]), logo and summary come from one request, episodes and seasons
 * resolve under their series, and concurrent callers share one lookup. A failed lookup never reaches the user.
 *
 * [enabled] is the switch, [credential] the stored key (independent of the switch, so the key can be checked first);
 * [externalIds] asks a library title's server for its ids (null: no server to ask yet; throws: it failed).
 */
class TmdbFillInService(
    private val clientFor: (String) -> TmdbClient,
    private val enabled: () -> Boolean,
    private val credential: () -> String?,
    private val languages: () -> List<String>,
    private val externalIds: suspend (serverId: String, itemId: String) -> ExternalIds?,
    private val store: TmdbFillInStore,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
    private val saveDelay: Duration = 2.seconds,
) {
    private val lock = Mutex()
    // Replaced whole under [lock], read without it: the UI asks [known] on every frame.
    @Volatile private var resolved: Map<String, TmdbStoredFillIn> = emptyMap()
    private val inFlight = HashMap<String, Deferred<TmdbFillIn>>()
    private var client: TmdbClient? = null
    private var loaded = false
    private var warming: Deferred<Unit>? = null
    private var saveJob: Job? = null
    private val mutableVersion = MutableStateFlow(0)

    /** Bumped when stored answers arrive, the cache is cleared or the key or switch changes: callers look again. */
    val version: StateFlow<Int> = mutableVersion.asStateFlow()

    /** Whether lookups may happen at all: a key and the switch. */
    val isEnabled: Boolean get() = enabled() && credential() != null

    /** Tells callers to look again (the switch or the key changed). */
    fun changed() {
        mutableVersion.value++
    }

    /**
     * Reads stored answers into memory, once, so a title's first paint already knows them; without it every title would
     * show its plain name once per launch. Every lookup waits for it, so a stored answer is never asked for again.
     */
    suspend fun warmUp() {
        val reading = lock.withLock { warming ?: scope.async(start = CoroutineStart.LAZY) { readStore() }.also { warming = it } }
        reading.await()
    }

    private suspend fun readStore() {
        val stored = try {
            store.load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG) { "TMDB fill-in warm-up failed: ${e.message}" }
            emptyMap()
        }
        lock.withLock {
            val warm = LinkedHashMap<String, TmdbStoredFillIn>()
            stored.entries.sortedBy { it.value.at }.takeLast(STORE_LIMIT).forEach { (key, value) -> if (!isStale(value)) warm[key] = value }
            warm.putAll(resolved)
            resolved = warm
            loaded = true
        }
        mutableVersion.value++
    }

    /** What is already known about [subject], without waiting; null is "not known yet", not "nothing to be had". */
    fun known(subject: TmdbSubject): TmdbFillIn? {
        if (!isEnabled) return null
        val key = keyOf(subject)
        return resolved[key]?.takeIf { !isStale(it) }?.fillIn
    }

    /** What TMDB can add for [subject]; empty when there is nothing to be had or the feature is off. */
    suspend fun resolve(subject: TmdbSubject): TmdbFillIn {
        if (!isEnabled) return TmdbFillIn()
        warmUp()
        val key = keyOf(subject)
        val (pending, owner) = lock.withLock {
            resolved[key]?.takeIf { !isStale(it) }?.let { return it.fillIn }
            inFlight[key]?.let { return@withLock it to false }
            val deferred = CompletableDeferred<TmdbFillIn>()
            inFlight[key] = deferred
            deferred to true
        }
        if (!owner) return pending.await()
        val deferred = pending as CompletableDeferred<TmdbFillIn>
        try {
            val answer = lookup(key, subject)
            deferred.complete(answer)
            return answer
        } catch (e: Throwable) {
            deferred.completeExceptionally(e)
            throw e
        } finally {
            lock.withLock { inFlight.remove(key) }
        }
    }

    private suspend fun lookup(key: String, subject: TmdbSubject): TmdbFillIn {
        val tmdb = currentClient() ?: return TmdbFillIn()
        val id = resolveTmdbId(subject, tmdb)
        if (id.value == null) {
            // "Not on TMDB" is worth remembering; "could not ask" is not, or a busy server once leaves a title bare.
            if (id.conclusive) remember(key, TmdbFillIn())
            return TmdbFillIn()
        }
        val found = tmdb.fetchFillIn(subject.movie, id.value, languages())
        val fillIn = found.value
        if (!found.conclusive || fillIn == null) return TmdbFillIn()
        remember(key, fillIn)
        return fillIn
    }

    private suspend fun resolveTmdbId(subject: TmdbSubject, tmdb: TmdbClient): TmdbLookup<Int> {
        subject.ids.tmdb?.let { return TmdbLookup(it, true) }
        var ids = subject.ids
        if (!ids.hasCatalogIds) {
            val serverId = subject.serverId
            val itemId = subject.serverItemId
            if (serverId == null || itemId == null) return TmdbLookup(null, false)
            val fromServer = try {
                externalIds(serverId, itemId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG) { "TMDB fill-in: external ids failed for $itemId: ${e.message}" }
                return TmdbLookup(null, false)
            } ?: return TmdbLookup(null, false)
            ids = ids.fillFrom(fromServer)
        }
        // The server answered and knows no catalog id: nothing changes that until the item is rematched.
        if (!ids.hasCatalogIds) return TmdbLookup(null, true)
        return tmdb.resolveId(subject.movie, ids)
    }

    private suspend fun remember(key: String, fillIn: TmdbFillIn) {
        lock.withLock {
            val next = LinkedHashMap(resolved)
            next.remove(key)
            next[key] = TmdbStoredFillIn(fillIn.logoUrl, fillIn.summary, clock.now().toEpochMilliseconds())
            while (next.size > STORE_LIMIT) next.remove(next.keys.first())
            resolved = next
        }
        scheduleSave()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(saveDelay)
            val snapshot = lock.withLock { if (loaded) HashMap(resolved) else null } ?: return@launch
            try {
                // Merge with what is on disk so answers older than this session's warm-up window are kept.
                val merged = HashMap(store.load())
                merged.putAll(snapshot)
                val kept = merged.entries.filter { !isStale(it.value) }.sortedBy { it.value.at }.takeLast(STORE_LIMIT)
                store.save(kept.associate { it.key to it.value })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG) { "TMDB fill-in cache write failed: ${e.message}" }
            }
        }
    }

    /** Drops every remembered answer: after a key change, or when artwork was added at TMDB. */
    suspend fun clearCache() {
        saveJob?.cancel()
        lock.withLock { resolved = emptyMap() }
        try {
            store.clear()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG) { "TMDB fill-in cache clear failed: ${e.message}" }
        }
        mutableVersion.value++
    }

    /** Whether TMDB accepts the stored key. */
    suspend fun verifyCredential(): Boolean = currentClient()?.verifyCredential() ?: false

    private suspend fun currentClient(): TmdbClient? {
        val key = credential() ?: return null
        return lock.withLock {
            client?.takeIf { it.credential == key } ?: clientFor(key).also { client = it }
        }
    }

    private fun keyOf(subject: TmdbSubject) = "${subject.cacheKey}:${languages().firstOrNull() ?: "en"}"

    private fun isStale(stored: TmdbStoredFillIn): Boolean =
        clock.now().toEpochMilliseconds() - stored.at > (if (stored.fillIn.isEmpty) MISS_TTL else HIT_TTL).inWholeMilliseconds

    companion object {
        private const val TAG = "Tmdb"

        /** Long enough that a library is looked up once; short enough that artwork added at TMDB later arrives. */
        val HIT_TTL = 30.days

        /** "No logo yet" is the answer most likely to change. */
        val MISS_TTL = 7.days
        /** Answers kept, in memory and on disk alike: the newest ones. */
        const val STORE_LIMIT = 3000
    }
}

/** [TmdbFillInStore] in one JSON file, `<directory>/tmdb_fill_in.json`; unreadable is empty. */
class FileTmdbFillInStore(private val directory: String) : TmdbFillInStore {
    private val file get() = Path(directory, FILE_NAME)
    private val serializer = MapSerializer(String.serializer(), TmdbStoredFillIn.serializer())
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()

    override suspend fun load(): Map<String, TmdbStoredFillIn> = lock.withLock {
        withContext(Dispatchers.Default) {
            if (!SystemFileSystem.exists(file)) return@withContext emptyMap()
            runCatching { json.decodeFromString(serializer, SystemFileSystem.source(file).buffered().use { it.readString() }) }
                .getOrDefault(emptyMap())
        }
    }

    override suspend fun save(entries: Map<String, TmdbStoredFillIn>) = lock.withLock {
        withContext(Dispatchers.Default) {
            SystemFileSystem.createDirectories(Path(directory))
            val temp = Path(directory, "$FILE_NAME.tmp")
            SystemFileSystem.sink(temp).buffered().use { it.writeString(json.encodeToString(serializer, entries)) }
            SystemFileSystem.atomicMove(temp, file)
        }
    }

    override suspend fun clear() = lock.withLock {
        withContext(Dispatchers.Default) { if (SystemFileSystem.exists(file)) SystemFileSystem.delete(file) }
    }

    private companion object {
        const val FILE_NAME = "tmdb_fill_in.json"
    }
}
