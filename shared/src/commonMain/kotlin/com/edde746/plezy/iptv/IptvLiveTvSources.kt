package com.edde746.plezy.iptv

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.data.livetv.FavoriteChannel
import com.edde746.plezy.data.livetv.LiveTvFavoriteRepository
import com.edde746.plezy.model.ServerId
import com.edde746.plezy.servers.ExtraLiveTvSources
import com.edde746.plezy.servers.LiveTvServerEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/**
 * The IPTV [sources] as Live TV beside the servers: one [IptvBackend] per source, made again only when the source
 * changed (so an unchanged one keeps the playlist and guide it holds), one Live TV entry each, in the sources' order.
 */
class IptvLiveTvSources(
    private val sources: IptvSources,
    private val catalog: IptvCatalog,
    private val favorites: IptvFavoriteStore,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
    // Plebz: IPTV settings (duplicate merging and refresh interval), read on demand without adding DB observers.
    private val mergeDuplicates: suspend () -> Boolean = { false },
    private val channelsFor: suspend () -> Duration = { 1.days },
    // Plebz: persistent disk cache + background stale-while-revalidate notification.
    private val diskCache: IptvCacheStore? = null,
    private val onCacheUpdated: (() -> Unit)? = null,
    // Plebz: opt-in public GitHub tv-logos fallback index.
    private val publicLogos: (suspend () -> PublicLogoIndex?) = { null },
    // Plebz: where a whole playlist's or guide's lists are made ([IptvLiveTvSupport]).
    private val work: CoroutineContext = EmptyCoroutineContext,
) : ExtraLiveTvSources {
    private val backends = MutableStateFlow<List<IptvBackend>>(emptyList())

    override val entries: StateFlow<List<LiveTvServerEntry>> =
        backends.map { list -> list.map { LiveTvServerEntry(it.serverId, IptvBackend.DVR_KEY) } }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    init {
        scope.launch {
            sources.load()
            sources.listed.collect(::rebuild)
        }
    }

    override fun client(serverId: ServerId): MediaBackend? = backends.value.firstOrNull { it.serverId == serverId }

    /** [sourceId]'s Live TV, to drop what it holds (a refresh, a changed source); null when there is none. */
    fun liveTvOf(sourceId: String): IptvLiveTvSupport? = backends.value.firstOrNull { it.source.id == sourceId }?.liveTv as? IptvLiveTvSupport

    /** Plebz: Drop every configured source's cached playlist and guide ("Refresh now"). */
    suspend fun invalidateAll() {
        for (backend in backends.value) {
            (backend.liveTv as? IptvLiveTvSupport)?.invalidate()
        }
    }

    /** Where the shown list is kept ([IptvSources.Listed.key]). */
    private var shownKey: String? = null

    private fun rebuild(listed: IptvSources.Listed) {
        val list = listed.sources
        val previous = backends.value.associateBy { it.source.id }
        // Plebz: a source removed or set up differently drops its stored copy; another profile's list (or the device's of
        // before, shown at the start until the profile is known) leaves it, or every change of profile loaded it all again.
        if (diskCache != null && listed.key == shownKey) {
            val kept = list.mapTo(HashSet(), ::iptvCacheKey)
            for (old in previous.values) {
                if (iptvCacheKey(old.source) !in kept) scope.launch { diskCache.clear(old.source) }
            }
        }
        shownKey = listed.key
        backends.value = list.map { source ->
            previous[source.id]?.takeIf { it.source == source } ?: IptvBackend(
                source,
                IptvLiveTvSupport(
                    source = source,
                    serverId = IptvBackend.serverIdOf(source.id).value,
                    catalog = catalog,
                    favorites = favorites,
                    clock = clock,
                    channelsFor = channelsFor,
                    mergeDuplicates = mergeDuplicates,
                    diskCache = diskCache,
                    backgroundScope = if (diskCache != null) scope else null,
                    onCacheUpdated = onCacheUpdated,
                    publicLogos = publicLogos,
                    work = work,
                ),
            )
        }
    }
}

/** [IptvFavoriteStore] on this device's Live TV favourites ([LiveTvFavoriteRepository]). */
class LocalIptvFavorites(private val repository: LiveTvFavoriteRepository) : IptvFavoriteStore {
    override suspend fun favorites(storeId: String): List<FavoriteChannel> = repository.favorites(storeId)

    override suspend fun replace(storeId: String, channels: List<FavoriteChannel>) = repository.replace(storeId, channels)
}
