package com.edde746.plezy.catalog.matching

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.catalog.CatalogItemIds
import com.edde746.plezy.catalog.CatalogSource
import com.edde746.plezy.catalog.CatalogSourceId
import com.edde746.plezy.catalog.catalogEnumOf
import com.edde746.plezy.catalog.catalogItem
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.ServerId
import com.edde746.plezy.settings.ProfileSetting
import com.edde746.plezy.settings.ProfileSettingsRepository
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

private const val TAG = "PlebzLocalWatchlist"

/**
 * Plebz: a library title its watchlist's provider doesn't know yet, kept by the app itself. Times are epoch ms.
 *
 * @param source the provider whose watchlist the title goes to once it knows it.
 * @param checkedAt when the provider was last asked whether it knows the title now.
 * @param promotedAt set once the title went to the provider. The entry stays a while after, standing in for it until
 *   the provider's own list shows it: Plex takes its time with an addition.
 */
data class PlebzLocalWatchlistEntry(
    val serverId: String,
    val itemId: String,
    val backend: String,
    val kind: MediaKind,
    val title: String,
    val year: Int?,
    val source: CatalogSourceId,
    val addedAt: Long,
    val checkedAt: Long? = null,
    val promotedAt: Long? = null,
    val promotedIds: CatalogItemIds? = null,
) {
    val key: String get() = keyOf(serverId, itemId)
    val isPromoted: Boolean get() = promotedAt != null

    fun toJson(): JsonObject = buildJsonObject {
        put("serverId", JsonPrimitive(serverId))
        put("itemId", JsonPrimitive(itemId))
        put("backend", JsonPrimitive(backend))
        put("kind", JsonPrimitive(kind.id))
        put("title", JsonPrimitive(title))
        put("year", JsonPrimitive(year))
        put("source", JsonPrimitive(source.id))
        put("addedAt", JsonPrimitive(addedAt))
        put("checkedAt", JsonPrimitive(checkedAt))
        put("promotedAt", JsonPrimitive(promotedAt))
        put("promotedIds", promotedIds?.toJson() ?: JsonNull)
    }

    companion object {
        fun keyOf(serverId: String, itemId: String): String = "$serverId/$itemId"

        /** An entry as [toJson] and Plebz 2.x write it; null for anything that names no title or no provider. */
        fun fromJson(json: JsonElement): PlebzLocalWatchlistEntry? {
            val map = json as? JsonObject ?: return null
            fun text(key: String) = (map[key] as? JsonPrimitive)?.contentOrNull
            fun time(key: String) = (map[key] as? JsonPrimitive)?.longOrNull
            return PlebzLocalWatchlistEntry(
                serverId = text("serverId") ?: return null,
                itemId = text("itemId") ?: return null,
                backend = text("backend").orEmpty(),
                kind = MediaKind.fromString(text("kind")),
                title = text("title").orEmpty(),
                year = (map["year"] as? JsonPrimitive)?.intOrNull,
                source = catalogEnumOf<CatalogSourceId>(text("source")) ?: return null,
                addedAt = time("addedAt") ?: return null,
                checkedAt = time("checkedAt"),
                promotedAt = time("promotedAt"),
                promotedIds = (map["promotedIds"] as? JsonObject)?.let(CatalogItemIds::fromJson),
            )
        }
    }
}

/**
 * Plebz: the watchlist's fallback for library titles its provider doesn't know (Plebz 2.x's, under its key and in its
 * shape). Plex Discover only takes titles from its own catalogue, and a new series can be missing there for weeks.
 * Rather than turn the press away, the app keeps the title itself, per profile, on this device, and hands it to the
 * provider as soon as the provider knows it ([promoteDue], [promote]).
 *
 * @param profileScope the active profile's settings scope; null without a profile, which keeps nothing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlebzLocalWatchlist(
    private val settings: ProfileSettingsRepository,
    profileScope: Flow<String?>,
    private val clock: Clock,
    parentScope: CoroutineScope,
) {
    private val lock = Mutex()
    private val promoting = Mutex()
    private val activeScope: StateFlow<String?> = profileScope.stateIn(parentScope, SharingStarted.Eagerly, null)

    /** The active profile's entries, newest first, handed-over ones included. */
    val entries: StateFlow<List<PlebzLocalWatchlistEntry>> = activeScope
        .flatMapLatest { scope -> if (scope == null) flowOf(emptyList()) else settings.observe(scope, setting).map(::decode) }
        .distinctUntilChanged()
        .stateIn(parentScope, SharingStarted.Eagerly, emptyList())

    /** Whether the app itself keeps [item]. A handed-over entry doesn't count: the provider's own membership answers then. */
    fun holds(item: MediaItem): Boolean = entries.value.any { it.key == keyOf(item) && !it.isPromoted }

    /**
     * Keeps [item] for [source], which was just asked and doesn't know it, and says so: that it goes there once
     * [source] knows it, or that it stays here, when [client] has no ids to look it up by.
     */
    suspend fun keep(item: MediaItem, source: CatalogSource, client: MediaBackend): String {
        checkNotNull(activeScope.value) { "No profile to keep a title for" }
        val serverId = checkNotNull(item.serverId) { "${item.id} has no server" }
        val ids = client.fetchExternalIds(item.id)
        val now = now()
        val entry = PlebzLocalWatchlistEntry(
            serverId, item.id, item.backend.id, item.kind, item.title.orEmpty(), item.year, source.id, addedAt = now, checkedAt = now,
        )
        edit { kept -> (listOf(entry) + kept.filterNot { it.key == entry.key }).take(MAX_ENTRIES) }
        return if (ids.hasAny) T.explore.watchlistKeptLocally(provider = source.displayName) else T.explore.watchlistKeptLocallyNoIds
    }

    /** Drops [item], handed over or not. */
    suspend fun remove(item: MediaItem) {
        val key = keyOf(item) ?: return
        edit { kept -> kept.filterNot { it.key == key } }
    }

    /** Hands [item] to the provider among [candidates] it waits for, which knows it now; nothing when none is. */
    suspend fun promote(item: MediaItem, candidates: List<WatchlistCandidate>) {
        val entry = entries.value.firstOrNull { it.key == keyOf(item) && !it.isPromoted } ?: return
        candidates.firstOrNull { it.source.id == entry.source }?.let { promote(entry, it) }
    }

    private suspend fun promote(entry: PlebzLocalWatchlistEntry, candidate: WatchlistCandidate) = withContext(NonCancellable) {
        candidate.source.addToWatchlist(entry.kind, candidate.ids)
        replace(entry.copy(promotedAt = now(), promotedIds = candidate.ids))
        Log.i(TAG) { "A kept title went to ${candidate.source.id.id}" }
    }

    /**
     * Asks [source] about the entries waiting for it that weren't asked about within [RECHECK_INTERVAL], and hands over
     * what it knows now. At most [MAX_CHECKS] each time: every one takes several requests.
     */
    suspend fun promoteDue(source: CatalogSource, clientFor: (ServerId) -> MediaBackend?) {
        if (!promoting.tryLock()) return
        try {
            val now = now()
            val due = entries.value.filter { entry ->
                entry.source == source.id && !entry.isPromoted &&
                    (entry.checkedAt == null || now - entry.checkedAt >= RECHECK_INTERVAL.inWholeMilliseconds)
            }.take(MAX_CHECKS)
            for (entry in due) {
                val client = ServerId.tryParse(entry.serverId)?.let(clientFor) ?: continue
                try {
                    val external = client.fetchExternalIds(entry.itemId)
                    val ids = if (external.hasAny) source.plebzResolveItemIds(entry.kind, external, entry.title) else null
                    if (ids == null) replace(entry.copy(checkedAt = now())) else promote(entry, WatchlistCandidate(source, ids))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(TAG, e) { "Asking ${source.id.id} about a kept title failed" }
                    replace(entry.copy(checkedAt = now()))
                }
            }
        } finally {
            promoting.unlock()
        }
    }

    /**
     * The entries [source]'s watchlist shows beside its own [listed] titles. A handed-over entry is shown until the
     * provider's list has it, or [PROMOTED_GRACE] has run out; either way it is then forgotten.
     */
    suspend fun shownBeside(source: CatalogSourceId, listed: List<MediaItem>): List<PlebzLocalWatchlistEntry> {
        val own = entries.value.filter { it.source == source }
        if (own.isEmpty()) return own
        val listedKeys = listed.flatMapTo(HashSet()) { it.catalogItem?.ids?.allKeys.orEmpty() }
        val now = now()
        val (done, shown) = own.partition { entry ->
            entry.promotedAt != null &&
                (entry.promotedIds?.allKeys.orEmpty().any { it in listedKeys } || now - entry.promotedAt >= PROMOTED_GRACE.inWholeMilliseconds)
        }
        if (done.isNotEmpty()) edit { kept -> kept - done.toSet() }
        return shown
    }

    /** [updated] in its entry's place; nothing when that was dropped meanwhile. */
    private suspend fun replace(updated: PlebzLocalWatchlistEntry) = edit { kept -> kept.map { if (it.key == updated.key) updated else it } }

    private suspend fun edit(change: (List<PlebzLocalWatchlistEntry>) -> List<PlebzLocalWatchlistEntry>) {
        val scope = activeScope.value ?: return
        lock.withLock {
            val kept = decode(settings.value(scope, setting))
            val next = change(kept)
            if (next != kept) settings.set(scope, setting, next.takeIf { it.isNotEmpty() }?.let { list -> JsonArray(list.map { it.toJson() }) })
        }
    }

    private fun now(): Long = clock.now().toEpochMilliseconds()

    companion object {
        val setting = ProfileSetting<JsonArray?>("local_watchlist", null, JsonArray.serializer().nullable)

        val RECHECK_INTERVAL = 1.hours
        val PROMOTED_GRACE = 1.days
        private const val MAX_CHECKS = 10
        private const val MAX_ENTRIES = 500

        private fun decode(json: JsonArray?): List<PlebzLocalWatchlistEntry> = json.orEmpty().mapNotNull(PlebzLocalWatchlistEntry::fromJson)

        private fun keyOf(item: MediaItem): String? = item.serverId?.let { PlebzLocalWatchlistEntry.keyOf(it, item.id) }
    }
}
