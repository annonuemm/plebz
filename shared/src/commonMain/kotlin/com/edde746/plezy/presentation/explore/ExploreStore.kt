package com.edde746.plezy.presentation.explore

import com.edde746.plezy.catalog.CatalogHub
import com.edde746.plezy.catalog.CatalogHubSource
import com.edde746.plezy.catalog.CatalogHubStyle
import com.edde746.plezy.catalog.CatalogItem
import com.edde746.plezy.catalog.CatalogPage
import com.edde746.plezy.catalog.CatalogRowId
import com.edde746.plezy.catalog.CatalogSource
import com.edde746.plezy.catalog.CatalogSourceId
import com.edde746.plezy.catalog.plex.PlexCatalogSource
import com.edde746.plezy.catalog.seerr.SeerrCatalogSource
import com.edde746.plezy.catalog.toMediaItems
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.MediaHub
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.seerr.SeerrBrand
import com.edde746.plezy.seerr.SeerrGenre
import com.edde746.plezy.seerr.SeerrNetworks
import com.edde746.plezy.seerr.SeerrStudios
import com.edde746.plezy.servers.childScope
import com.edde746.plezy.strings.T
import com.edde746.plezy.strings.isolate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import com.edde746.plezy.presentation.libraries.PlebzYearRanges
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * The Explore tab's store: the active catalog source's fixed rows and provider-defined hubs, the source switcher and
 * the inline search.
 *
 * - [ensureFresh] (the tab shown) loads when nothing is loaded yet, after a failure, or when the rows are older than
 *   [STALE_AFTER]; otherwise it only catches the watchlist row up with changes it missed. A load asks every supported
 *   row ([ROW_LIMIT] items) and the provider's hubs at once; loads asked for while one runs join it.
 * - A failed row or hub keeps what it showed. When nothing succeeds Explore keeps the rows it has, or says why it has
 *   none; hubs that answered empty don't hide every fixed row failing.
 * - Switching source drops everything of the old one (its running load included) and loads the new one.
 * - Every watchlist change of the source counts; once the watchlist row is shown, it is fetched again (with the
 *   provider's hubs, which follow the watchlist) [WATCHLIST_REFRESH_DELAY] after the last change. Changes during a load
 *   are caught up after it, and a refresh whose hubs failed is retried once per change.
 * - While the search field holds text its search replaces the shelves ([CatalogSearch]); a source switch searches the
 *   new source for the same text, and clearing the field brings the shelves back.
 *
 * Call everything on the main thread; [release] ends it.
 */
class ExploreStore internal constructor(
    private val sources: StateFlow<CatalogSourcesState>,
    /** Stores the profile's Explore source ([CatalogSources.setActiveSource]). */
    private val storeActiveSource: suspend (CatalogSourceId?) -> Unit,
    parentScope: CoroutineScope,
    private val timeSource: TimeSource = TimeSource.Monotonic,
    // Plebz: the year filter (Plebz 2.x's), on the rows when it reaches beyond the libraries; search stays whole.
    private val yearRanges: StateFlow<PlebzYearRanges> = MutableStateFlow(PlebzYearRanges()),
    // Plebz: a setting the rows were loaded by changed (Seerr's episode facts): shown rows load again.
    private val reloads: Flow<Unit> = emptyFlow(),
) {
    private enum class LoadState { INITIAL, LOADING, LOADED, ERROR }

    private val scope = parentScope.childScope()

    /** The source whose rows are shown. */
    var activeSource: CatalogSource? = null
        private set
    private var connected: List<CatalogSource> = emptyList()

    /** The source the live query was last searched against. */
    private var searchedSourceId: CatalogSourceId? = null

    private var rows: Map<CatalogRowId, CatalogPage> = emptyMap()
    private var providerHubs: List<CatalogHub> = emptyList()
    // Plebz: Seerr genres, recently added snapshot, per-brand spotlight cache, and spotlight detail cache.
    private var seerrGenres: List<SeerrGenre> = emptyList()
    private var seerrTvGenres: List<SeerrGenre> = emptyList()
    private var seerrRecentlyAdded: CatalogPage? = null
    private val brandSpotlights = mutableMapOf<String, CatalogItem>()
    private val spotlightDetails = mutableMapOf<String, CatalogItem>()
    private var loadState = LoadState.INITIAL
    private var error: String? = null
    private var loadedAt: TimeMark? = null

    /** Bumped on a source switch; work started for an earlier source drops its answer. */
    private var generation = 0
    private var loadJob: Job? = null
    private var watchlistChangesJob: Job? = null
    private var watchlistTimer: Job? = null
    private var watchlistRefreshJob: Job? = null

    /** The work [refresh] runs or joined (the rows' load, the live search); null once it is done. */
    private var refreshWork: Job? = null

    /** Every watchlist change bumps [mutationEpoch]; [fetchedEpoch] is the latest one a fetched watchlist row covers. */
    private var mutationEpoch = 0
    private var fetchedEpoch = 0

    /** The change whose failed hub refresh was retried already. */
    private var hubRetryEpoch = -1

    /** The shelves built from [rows] and [providerHubs], and the row title they were built with (a locale change rebuilds them). */
    private var rendered: List<ExploreRow>? = null
    private var renderedWith: String? = null

    private val search = CatalogSearch(scope, { query -> activeSource?.search(query).orEmpty() }, ::publish)

    private val mutableState = MutableStateFlow(build())

    val state: StateFlow<ExploreUiState> = mutableState.asStateFlow()

    init {
        val initial = sources.value
        connected = initial.connected
        activeSource = initial.active
        searchedSourceId = activeSource?.id
        followWatchlist()
        publish()
        // Plebz: the rows built again when the year filter changes.
        scope.launch {
            yearRanges.drop(1).collect {
                rendered = null
                publish()
            }
        }
        // Plebz: rows not loaded yet read the setting as they load.
        scope.launch { reloads.collect { if (loadedAt != null) refresh() } }
        scope.launch {
            sources.collect { sourcesState ->
                connected = sourcesState.connected
                val next = sourcesState.active
                if (next !== activeSource) switchTo(next)
                if (next?.id != searchedSourceId) {
                    searchedSourceId = next?.id
                    if (search.query.isNotEmpty()) search.run()
                }
                publish()
            }
        }
    }

    /** The tab was shown: loads what is missing or stale. */
    fun ensureFresh() {
        if (activeSource == null) return
        if (loadState == LoadState.INITIAL || loadState == LoadState.ERROR) {
            load()
            return
        }
        if (loadedAt?.let { it.elapsedNow() > STALE_AFTER } == true) {
            load()
            return
        }
        if (fetchedEpoch < mutationEpoch) refreshWatchlistRow()
    }

    /** Loads the rows again after [ExploreBody.Failed]. */
    fun retry() {
        load()
    }

    /**
     * Pull-to-refresh and the Refresh action: the live query runs again, otherwise the rows load again (joining a load
     * that runs already). [ExploreUiState.refreshing] holds until that work ends, the shelves shown meanwhile.
     */
    fun refresh() {
        val work = (if (search.query.isNotEmpty()) search.run() else load()) ?: return
        refreshWork = work
        publish()
        scope.launch {
            work.join()
            if (refreshWork !== work) return@launch
            refreshWork = null
            publish()
        }
    }

    /** Shows [id]'s rows: stored as the profile's pick, which switches the source. */
    fun selectSource(id: CatalogSourceId) {
        scope.launch { storeActiveSource(id) }
    }

    fun setSearchText(text: String) = search.setText(text)

    /** The keyboard's search action; true when the results are already shown and focus should move to them. */
    fun submitSearch(): Boolean = search.submit()

    /**
     * Every item of a shelf, for its View All grid: pages of [VIEW_ALL_PAGE_LIMIT], at most [VIEW_ALL_MAX_PAGES]. A
     * provider hub pages through its own endpoint. Throws when a page fails.
     */
    suspend fun loadAll(row: ExploreRow): List<MediaItem> {
        val source = activeSource ?: return emptyList()
        row.row?.let { fixed ->
            return loadAllPages(fixed.id) { page -> source.fetchRow(fixed, page = page, limit = VIEW_ALL_PAGE_LIMIT) }
        }
        val hubId = row.providerHubId
        val hubSource = source as? CatalogHubSource
        if (hubSource == null || hubId == null) return row.hub.items
        return loadAllPages(hubId) { page -> hubSource.fetchHub(hubId, page = page, limit = VIEW_ALL_PAGE_LIMIT) }
    }

    fun release() {
        scope.cancel()
    }

    private suspend fun loadAllPages(label: String, fetchPage: suspend (Int) -> CatalogPage): List<MediaItem> {
        val items = mutableListOf<CatalogItem>()
        var page = 1
        while (true) {
            val result = fetchPage(page)
            items += result.items
            if (!result.hasMore) break
            if (page >= VIEW_ALL_MAX_PAGES) {
                Log.w(TAG) { "$label View All truncated at ${items.size} items ($page pages)" }
                break
            }
            page++
        }
        return items.toMediaItems()
    }

    private fun switchTo(next: CatalogSource?) {
        activeSource = next
        generation++
        loadJob?.cancel()
        watchlistTimer?.cancel()
        watchlistRefreshJob?.cancel()
        loadJob = null
        watchlistRefreshJob = null
        mutationEpoch = 0
        fetchedEpoch = 0
        hubRetryEpoch = -1
        rows = emptyMap()
        providerHubs = emptyList()
        seerrGenres = emptyList()
        seerrTvGenres = emptyList()
        seerrRecentlyAdded = null
        brandSpotlights.clear()
        spotlightDetails.clear()
        rendered = null
        loadedAt = null
        error = null
        loadState = LoadState.INITIAL
        followWatchlist()
        if (next != null) load()
    }

    private fun followWatchlist() {
        watchlistChangesJob?.cancel()
        val source = activeSource ?: return
        watchlistChangesJob = scope.launch { source.watchlistChanges.collect { onWatchlistChanged() } }
    }

    /** Starts a load of the rows, or returns the one running. */
    private fun load(): Job {
        loadJob?.takeIf { it.isActive }?.let { return it }
        return scope.launch { loadOnce() }.also { loadJob = it }
    }

    private suspend fun loadOnce() {
        val source = activeSource ?: return
        val generation = generation
        val epochAtStart = mutationEpoch
        loadState = LoadState.LOADING
        error = null
        publish()

        val hubSource = source as? CatalogHubSource
        val seerrSource = source as? SeerrCatalogSource
        var fetchedGenres: List<SeerrGenre>? = null
        var fetchedTvGenres: List<SeerrGenre>? = null
        var fetchedRecentlyAdded: CatalogPage? = null
        val (rowResults, hubsResult) = coroutineScope {
            val rowCalls = source.supportedRows.map { row ->
                row to async { attempt(source, "row ${row.id}") { source.fetchRow(row, limit = ROW_LIMIT) } }
            }
            val hubsCall = hubSource?.let { async { attempt(source, "provider hubs") { it.fetchHubs(limit = ROW_LIMIT) } } }
            // Plebz: load Seerr genres and recently-added concurrently; failures never block the main shelves.
            val genresCall = seerrSource?.let {
                async {
                    attempt(source, "seerr genres") {
                        val movies = async { it.genres(MediaKind.MOVIE) }
                        val shows = async { it.genres(MediaKind.SHOW) }
                        movies.await() to shows.await()
                    }
                }
            }
            val recentCall = seerrSource?.let {
                async { attempt(source, "seerr recently added") { it.fetchRecentlyAdded(ROW_LIMIT) } }
            }
            genresCall?.await()?.getOrNull()?.let { (movies, shows) ->
                fetchedGenres = movies
                fetchedTvGenres = shows
            }
            recentCall?.await()?.getOrNull()?.let { fetchedRecentlyAdded = it }
            rowCalls.map { (row, call) -> row to call.await() } to hubsCall?.await()
        }
        if (generation != this.generation) return

        val firstError = (rowResults.map { it.second } + listOfNotNull(hubsResult)).firstNotNullOfOrNull { it.exceptionOrNull() }
        var fetched = rowResults.mapNotNull { (row, result) -> result.getOrNull()?.let { row to it } }.toMap()
        var fetchedHubs = hubsResult?.getOrNull()
        // A watchlist refresh that landed during this load covered later changes than both the watchlist page and the
        // hubs that follow it: keep the fresher ones.
        if (fetchedEpoch > epochAtStart) {
            fetched = fetched - CatalogRowId.WATCHLIST
            fetchedHubs = null
        }

        if (fetched.isEmpty() && (fetchedHubs == null || (fetchedHubs.isEmpty() && tileShelvesOf(source).isEmpty() && firstError != null))) {
            // Stale rows beat an error.
            if (rows.isEmpty() && providerHubs.isEmpty() && tileShelvesOf(source).isEmpty()) {
                loadState = LoadState.ERROR
                error = firstError?.message
            } else {
                loadState = LoadState.LOADED
            }
        } else {
            rows = rows + fetched
            fetchedHubs?.let { providerHubs = it }
            fetchedGenres?.let { seerrGenres = it }
            fetchedTvGenres?.let { seerrTvGenres = it }
            fetchedRecentlyAdded?.let { seerrRecentlyAdded = it }
            rendered = null
            loadState = LoadState.LOADED
            loadedAt = timeSource.markNow()
            if (CatalogRowId.WATCHLIST in fetched && epochAtStart > fetchedEpoch) fetchedEpoch = epochAtStart
        }
        // Changes during the load aren't in the page just stored; nothing scheduled their refresh while the row was
        // missing.
        if (CatalogRowId.WATCHLIST in rows && fetchedEpoch < mutationEpoch) scheduleWatchlistRefresh()
        publish()
    }

    private fun onWatchlistChanged() {
        // Always counted: a change during the first load has no row to refresh yet, but the load catches up with it.
        mutationEpoch++
        if (CatalogRowId.WATCHLIST !in rows) return
        scheduleWatchlistRefresh()
    }

    private fun scheduleWatchlistRefresh() {
        watchlistTimer?.cancel()
        watchlistTimer = scope.launch {
            delay(WATCHLIST_REFRESH_DELAY)
            refreshWatchlistRow()
        }
    }

    private fun refreshWatchlistRow() {
        if (watchlistRefreshJob?.isActive == true) return
        watchlistRefreshJob = scope.launch { refreshWatchlistRowOnce() }
    }

    private suspend fun refreshWatchlistRowOnce() {
        val source = activeSource ?: return
        val generation = generation
        val coveredEpoch = mutationEpoch
        val hubSource = source as? CatalogHubSource
        val (pageResult, hubsResult) = coroutineScope {
            val pageCall = async {
                attempt(source, "watchlist row refresh") { source.fetchRow(CatalogRowId.WATCHLIST, limit = ROW_LIMIT) }
            }
            val hubsCall = hubSource?.let { async { attempt(source, "provider hub refresh") { it.fetchHubs(limit = ROW_LIMIT) } } }
            pageCall.await() to hubsCall?.await()
        }
        if (generation != this.generation) return
        val page = pageResult.getOrNull()
        val hubs = hubsResult?.getOrNull()
        val hubsFailed = hubSource != null && hubs == null
        if (page == null && hubs == null) return

        if (page != null) {
            rows = rows + (CatalogRowId.WATCHLIST to page)
            if (!hubsFailed) {
                fetchedEpoch = coveredEpoch
                hubRetryEpoch = -1
            }
        }
        hubs?.let { providerHubs = it }
        rendered = null
        publish()

        if (page == null) return
        if (hubsFailed) {
            // One retry per change keeps derived hubs from going stale without hammering an unavailable endpoint.
            if (hubRetryEpoch != coveredEpoch) {
                hubRetryEpoch = coveredEpoch
                scheduleWatchlistRefresh()
            }
        } else if (mutationEpoch > coveredEpoch) {
            scheduleWatchlistRefresh()
        } else {
            watchlistTimer?.cancel()
        }
    }

    private suspend fun <T> attempt(source: CatalogSource, label: String, block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, e) { "${source.id.id} $label failed" }
        Result.failure(e)
    }

    private fun publish() {
        mutableState.value = build()
    }

    private fun build(): ExploreUiState {
        val source = activeSource
        val sourceName = source?.displayName.orEmpty()
        val shelves = renderedRows()
        return ExploreUiState(
            title = source?.displayName ?: T.explore.title,
            sources = connected.map { ExploreSourceOption(it.id, it.displayName, selected = it === source) },
            searchHint = T.explore.searchHint(isolate(sourceName)),
            searchText = search.text,
            search = if (search.query.isNotEmpty()) search.body(prompt = null) else null,
            body = when {
                shelves.isNotEmpty() -> ExploreBody.Rows(shelves)
                loadState == LoadState.INITIAL || loadState == LoadState.LOADING -> ExploreBody.Loading
                loadState == LoadState.ERROR -> ExploreBody.Failed(error ?: T.explore.emptyTitle)
                else -> ExploreBody.Empty(T.explore.emptyMessage(isolate(sourceName)))
            },
            refreshing = refreshWork != null,
        )
    }

    private fun renderedRows(): List<ExploreRow> {
        val source = activeSource ?: return emptyList()
        val titleKey = T.explore.rows.watchlist
        rendered?.takeIf { renderedWith == titleKey }?.let { return it }
        val shelves = buildList {
            // Plebz: Seerr's recently-added row leads the page when non-empty (matching Plebz 2.x).
            if (source is SeerrCatalogSource) {
                seerrRecentlyAdded?.takeIf { it.items.isNotEmpty() }?.let { recent ->
                    add(
                        ExploreRow(
                            hub = recent.toHub(
                                id = "explore:${source.id.id}:recentlyAdded",
                                identifier = "explore.recentlyAdded",
                                title = T.discover.recentlyAdded,
                            ),
                            icon = ExploreRowIcon.RECOMMENDED,
                            providerHubId = SEERR_RECENTLY_ADDED_HUB_ID,
                            totalResults = recent.totalResults,
                        ),
                    )
                }
            }
            for (row in source.supportedRows) {
                val page = rows[row]?.takeIf { it.items.isNotEmpty() } ?: continue
                add(
                    ExploreRow(
                        hub = page.toHub(id = "explore:${source.id.id}:${row.id}", identifier = "explore.${row.id}", title = rowTitle(row)),
                        icon = rowIcon(row),
                        row = row,
                        totalResults = page.totalResults,
                    ),
                )
            }
            // Plebz: Seerr genre, studio, and streaming-network shelves (ported from Plebz 2.x).
            if (source is SeerrCatalogSource) {
                if (seerrGenres.isNotEmpty()) {
                    val tiles = seerrGenreTiles(seerrGenres, seerrTvGenres)
                    add(
                        ExploreRow(
                            hub = MediaHub(
                                id = "explore:${source.id.id}:genres",
                                identifier = "explore.genres",
                                title = T.explore.rows.genres,
                                type = "genre",
                                items = emptyList(),
                                size = tiles.size,
                                more = false,
                            ),
                            icon = ExploreRowIcon.RECOMMENDED,
                            providerHubId = SEERR_GENRES_HUB_ID,
                            tileShelf = ExploreTileShelf(
                                isPlatform = false,
                                tiles = tiles,
                                kind = ExploreTileShelfKind.GENRE,
                            ),
                        ),
                    )
                }
                if (rows.isNotEmpty()) {
                    add(seerrBrandShelfRow(source.id, SEERR_STUDIOS_HUB_ID, T.explore.rows.studios, "studio", SeerrStudios, isNetwork = false))
                    add(seerrBrandShelfRow(source.id, SEERR_NETWORKS_HUB_ID, T.explore.rows.networks, "network", SeerrNetworks, isNetwork = true))
                }
            }
            for (hub in providerHubs) {
                // Plex's availability-platform hubs list streaming services, not titles.
                if (hub.style == CatalogHubStyle.AVAILABILITY_PLATFORMS || hub.page.items.isEmpty()) continue
                add(
                    ExploreRow(
                        hub = hub.page.toHub(id = "explore:${source.id.id}:hub:${hub.id}", identifier = "explore.hub.${hub.id}", title = hub.title),
                        icon = ExploreRowIcon.RECOMMENDED,
                        providerHubId = hub.id,
                        style = hub.style,
                        totalResults = hub.page.totalResults,
                    ),
                )
            }
        }
        val ordered = withYears(spreadTileShelves(liftNetworksUnderPopularShows(shelves), tileShelfRows(source)), yearRanges.value)
        rendered = ordered
        renderedWith = titleKey
        return ordered
    }

    /**
     * Plebz: [shelves] without the titles [years] leave out, as Plebz 2.x's Explore; a row left empty drops out. Tile
     * shelves are left alone: a genre or a service has no year to judge.
     */
    private fun withYears(shelves: List<ExploreRow>, years: PlebzYearRanges): List<ExploreRow> {
        if (!years.beyondLibraries || years.isEmpty) return shelves
        return shelves.mapNotNull { row ->
            if (row.tileShelf != null) return@mapNotNull row
            val hub = years.filter(row.hub)
            when {
                hub === row.hub -> row
                hub.items.isEmpty() -> null
                else -> row.copy(hub = hub)
            }
        }
    }

    /**
     * Plebz: Fetches and caches the enriched detail (summary + clear logo) for a focused Explore card whose row
     * payload omitted an overview (e.g. Plex Discover hubs). Cached per session so re-focusing costs zero network.
     */
    suspend fun resolveSpotlightDetail(item: CatalogItem): CatalogItem? {
        // Plebz: a title without a backdrop of its own is looked up too (Plebz 2.x's _needsDetail).
        if (!item.overview.isNullOrBlank() && !item.logoUrl.isNullOrBlank() && !item.backdropUrl.isNullOrEmpty()) return item
        val source = activeSource ?: return null
        if (source.id != item.source) return null
        spotlightDetails[item.identityKey]?.let { return it }
        return try {
            val detail = source.fetchDetail(item, castLimit = 0, relatedLimit = 0)
            spotlightDetails[item.identityKey] = detail.item
            detail.item
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, e) { "Explore: spotlight detail failed for ${item.identityKey}" }
            null
        }
    }

    /**
     * Plebz: Fetches and caches one popular title with a unique backdrop for a focused Seerr studio or network tile,
     * so the TV spotlight shows a representative still instead of blowing up a brand wordmark.
     */
    suspend fun resolveBrandSpotlight(action: ExploreTileAction): CatalogItem? {
        val seerr = activeSource as? SeerrCatalogSource ?: return null
        val key = when (action) {
            is ExploreTileAction.SeerrStudio -> "studio:${action.studioId}"
            is ExploreTileAction.SeerrNetwork -> "network:${action.networkId}"
            else -> return null
        }
        brandSpotlights[key]?.let { return it }
        return try {
            val page = when (action) {
                is ExploreTileAction.SeerrStudio -> seerr.discoverMoviesPage(studio = action.studioId, sortBy = "popularity.desc")
                is ExploreTileAction.SeerrNetwork -> seerr.discoverTvPage(network = action.networkId, sortBy = "popularity.desc")
                else -> return null
            }
            val taken = brandSpotlights.values.mapTo(mutableSetOf()) { it.identityKey }
            val pick = page.items.firstOrNull { !it.backdropUrl.isNullOrBlank() && it.identityKey !in taken }
                ?: page.items.firstOrNull { !it.backdropUrl.isNullOrBlank() }
                ?: return null
            brandSpotlights[key] = pick
            pick
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, e) { "Explore: brand spotlight failed for $key" }
            null
        }
    }

    private fun seerrBrandShelfRow(
        sourceId: CatalogSourceId,
        hubId: String,
        title: String,
        type: String,
        brands: List<SeerrBrand>,
        isNetwork: Boolean,
    ): ExploreRow {
        val tiles = brands.map { brand ->
            ExploreTile(
                id = "$hubId:${brand.id}",
                title = brand.name,
                imageUrl = brand.logoUrl(),
                action = if (isNetwork) ExploreTileAction.SeerrNetwork(brand.id) else ExploreTileAction.SeerrStudio(brand.id),
            )
        }
        return ExploreRow(
            hub = MediaHub(
                id = "explore:${sourceId.id}:$type",
                identifier = "explore.$type",
                title = title,
                type = type,
                items = emptyList(),
                size = tiles.size,
                more = false,
            ),
            icon = ExploreRowIcon.RECOMMENDED,
            providerHubId = hubId,
            tileShelf = ExploreTileShelf(
                isPlatform = false,
                tiles = tiles,
                kind = ExploreTileShelfKind.BRAND,
            ),
        )
    }

    private fun seerrGenreTiles(movieGenres: List<SeerrGenre>, tvGenres: List<SeerrGenre>): List<ExploreTile> {
        val tvIds = tvGenres.mapTo(mutableSetOf()) { it.id }
        val usedBackdrops = mutableSetOf<String>()
        return movieGenres.map { genre ->
            val tvId = tvGenreIdFor(genre.id, tvIds)
            val backdrop = genre.backdrops.firstOrNull { usedBackdrops.add(it) } ?: genre.backdrops.firstOrNull().orEmpty()
            ExploreTile(
                id = "seerr:genre:movie:${genre.id}${if (tvId == null) "" else ":$tvId"}",
                title = genre.name,
                imageUrl = if (backdrop.isEmpty()) null else SeerrCatalogSource.tmdbImageUrl(backdrop, "w780"),
                action = ExploreTileAction.SeerrGenre(movieGenreId = genre.id, tvGenreId = tvId),
            )
        }
    }

    // Plebz: Plex's Discover destination shelves (streaming services, genres, awards), spread through the title rows
    // the way Plebz 2.x does (first shelf second, then every four rows).
    private fun tileShelvesOf(source: CatalogSource) = (source as? PlexCatalogSource)?.tileShelves.orEmpty()

    private fun tileShelfRows(source: CatalogSource): List<ExploreRow> {
        val plex = source as? PlexCatalogSource ?: return emptyList()
        return plex.tileShelves.map { shelf ->
            val title = if (shelf.isPlatform) T.explore.rows.platforms else shelf.title
            ExploreRow(
                hub = MediaHub(
                    id = "explore:${source.id.id}:tiles:${shelf.id}",
                    identifier = "explore.tiles.${shelf.id}",
                    title = title,
                    type = if (shelf.isPlatform) "platform" else "chip",
                    items = emptyList(),
                    size = shelf.tiles.size,
                    more = false,
                ),
                icon = ExploreRowIcon.RECOMMENDED,
                providerHubId = "plex:tiles:${shelf.id}",
                tileShelf = ExploreTileShelf(
                    isPlatform = shelf.isPlatform,
                    tiles = shelf.tiles.map { tile ->
                        ExploreTile(
                            id = tile.id,
                            title = tile.title,
                            sectionKey = tile.sectionKey,
                            imageUrl = tile.imageUrl,
                        )
                    },
                ),
            )
        }
    }

    companion object {
        // Plebz: Seerr hub identifiers and movie -> TV genre mapping (ported from Plebz 2.x).
        const val SEERR_RECENTLY_ADDED_HUB_ID = "seerr:recentlyAdded"
        const val SEERR_GENRES_HUB_ID = "seerr:genres"
        const val SEERR_STUDIOS_HUB_ID = "seerr:studios"
        const val SEERR_NETWORKS_HUB_ID = "seerr:networks"

        private val TV_GENRE_FOR_MOVIE_GENRE = mapOf(
            28 to 10759, // Action -> Action & Adventure
            12 to 10759, // Adventure -> Action & Adventure
            878 to 10765, // Science Fiction -> Sci-Fi & Fantasy
            14 to 10765, // Fantasy -> Sci-Fi & Fantasy
            10752 to 10768, // War -> War & Politics
        )

        internal fun tvGenreIdFor(movieGenreId: Int, tvGenreIds: Set<Int>): Int? {
            if (tvGenreIds.isEmpty()) return null
            if (movieGenreId in tvGenreIds) return movieGenreId
            val mapped = TV_GENRE_FOR_MOVIE_GENRE[movieGenreId]
            return mapped?.takeIf { it in tvGenreIds }
        }

        // Plebz: Place Seerr's streaming-service shelf directly under Popular Shows (ported from Plebz 2.x).
        internal fun liftNetworksUnderPopularShows(hubs: List<ExploreRow>): List<ExploreRow> {
            val networkIndex = hubs.indexOfFirst { it.providerHubId == SEERR_NETWORKS_HUB_ID }
            val popularIndex = hubs.indexOfFirst { it.row == CatalogRowId.POPULAR_SHOWS }
            if (networkIndex < 0 || popularIndex < 0 || networkIndex == popularIndex + 1) return hubs
            val reordered = hubs.toMutableList()
            val networks = reordered.removeAt(networkIndex)
            val target = reordered.indexOfFirst { it.row == CatalogRowId.POPULAR_SHOWS } + 1
            reordered.add(target, networks)
            return reordered
        }

        // Plebz: alternate destination shelves with title rows (first tile shelf at index 1, rest every 4 rows).
        internal fun spreadTileShelves(hubs: List<ExploreRow>, shelves: List<ExploreRow>): List<ExploreRow> {
            if (shelves.isEmpty()) return hubs
            val spread = hubs.toMutableList()
            var at = 1
            for (shelf in shelves) {
                spread.add(at.coerceIn(0, spread.size), shelf)
                at += 4
            }
            return spread
        }
        /** Rows load again when the tab is shown after this long. */
        val STALE_AFTER = 15.minutes
        const val ROW_LIMIT = 25
        const val VIEW_ALL_PAGE_LIMIT = 100
        const val VIEW_ALL_MAX_PAGES = 3

        /** Watchlist changes show before their request finishes; the refetch waits out the burst to read settled state. */
        val WATCHLIST_REFRESH_DELAY = 1.seconds
        private const val TAG = "Explore"

        fun rowTitle(row: CatalogRowId): String = when (row) {
            CatalogRowId.WATCHLIST -> T.explore.rows.watchlist
            CatalogRowId.RECOMMENDED_MOVIES -> T.explore.rows.recommendedMovies
            CatalogRowId.RECOMMENDED_SHOWS -> T.explore.rows.recommendedShows
            CatalogRowId.TRENDING_MOVIES -> T.explore.rows.trendingMovies
            CatalogRowId.TRENDING_SHOWS -> T.explore.rows.trendingShows
            CatalogRowId.POPULAR_MOVIES -> T.explore.rows.popularMovies
            CatalogRowId.POPULAR_SHOWS -> T.explore.rows.popularShows
            CatalogRowId.TRENDING_ANIME -> T.explore.rows.trendingAnime
            CatalogRowId.SUGGESTED_ANIME -> T.explore.rows.suggestedAnime
            CatalogRowId.AIRING_ANIME -> T.explore.rows.airingAnime
            CatalogRowId.POPULAR_ANIME -> T.explore.rows.popularAnime
            CatalogRowId.TRENDING -> T.explore.rows.trending
            CatalogRowId.UPCOMING_MOVIES -> T.explore.rows.upcomingMovies
            CatalogRowId.UPCOMING_SHOWS -> T.explore.rows.upcomingShows
        }

        fun rowIcon(row: CatalogRowId): ExploreRowIcon = when (row) {
            CatalogRowId.WATCHLIST -> ExploreRowIcon.WATCHLIST
            CatalogRowId.RECOMMENDED_MOVIES, CatalogRowId.RECOMMENDED_SHOWS, CatalogRowId.SUGGESTED_ANIME -> ExploreRowIcon.RECOMMENDED
            CatalogRowId.TRENDING_MOVIES, CatalogRowId.TRENDING_SHOWS, CatalogRowId.TRENDING_ANIME, CatalogRowId.AIRING_ANIME,
            CatalogRowId.TRENDING,
            -> ExploreRowIcon.TRENDING
            CatalogRowId.POPULAR_MOVIES, CatalogRowId.POPULAR_SHOWS, CatalogRowId.POPULAR_ANIME -> ExploreRowIcon.POPULAR
            CatalogRowId.UPCOMING_MOVIES, CatalogRowId.UPCOMING_SHOWS -> ExploreRowIcon.UPCOMING
        }
    }
}

private fun CatalogPage.toHub(id: String, identifier: String, title: String) = MediaHub(
    id = id,
    identifier = identifier,
    title = title,
    type = "mixed",
    items = items.toMediaItems(),
    size = totalResults ?: items.size,
    more = hasMore,
)
