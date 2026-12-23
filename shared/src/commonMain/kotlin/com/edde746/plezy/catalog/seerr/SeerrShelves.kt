package com.edde746.plezy.catalog.seerr

import com.edde746.plezy.catalog.CatalogAvailability
import com.edde746.plezy.catalog.CatalogItem
import com.edde746.plezy.catalog.CatalogPage
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.seerr.SeerrWatchProvider
import com.edde746.plezy.strings.T

/*
 * Plebz: Curated shelves for a Seerr studio, streaming service/network, or genre — ported 1:1 from Plebz 2.x
 * (lib/services/catalog/seerr_shelves.dart). Uses Seerr's parent `/discover/movies` and `/discover/tv` filter routes
 * so each shelf carries its own sort order, date window, vote floor, or watch-provider filter.
 */

/** What one Seerr discover page holds (fixed by Seerr). */
const val SEERR_PAGE_SIZE = 20

/** Vote floor for top-rated shelves so single-vote titles cannot outrank classics. */
const val SEERR_TOP_RATED_VOTE_FLOOR = 200

/** How many pages the "already available" shelf scans before giving up. */
const val SEERR_AVAILABLE_SCAN_PAGES = 3

/** One curated shelf of a Seerr studio, network, or genre page. */
data class SeerrShelf(
    val id: String,
    val title: String,
    val kind: MediaKind,
    /** One 1-based page of this shelf. */
    val load: suspend (page: Int) -> CatalogPage,
    /** Set on the leading "Everything" shelf only: one tab per kind (Movies / Shows). */
    val tabs: List<SeerrShelf>? = null,
)

/**
 * Matches a brand tile's name (e.g. "Disney+", "Prime Video") to one of the region's watch providers
 * (e.g. "Disney Plus", "Amazon Prime Video"). Returns null rather than guessing on a weak miss.
 */
fun matchWatchProvider(brand: String, providers: List<SeerrWatchProvider>): Int? {
    val wanted = normalizeProviderName(brand)
    if (wanted.isEmpty()) return null
    providers.firstOrNull { normalizeProviderName(it.name) == wanted }?.let { return it.id }
    providers.firstOrNull {
        val name = normalizeProviderName(it.name)
        name.isNotEmpty() && (name.contains(wanted) || wanted.contains(name))
    }?.let { return it.id }
    return null
}

private fun normalizeProviderName(name: String): String =
    name.lowercase()
        .replace("+", "plus")
        .replace("&", "and")
        .replace(Regex("[^a-z0-9]"), "")

/**
 * Builds the curated shelves for a Seerr studio (movies), network (shows + optional watch-provider movies),
 * or genre (movies and/or shows), interleaving movies and shows and prepending the leading "Everything" shelf.
 *
 * [todayIso] is `YYYY-MM-DD` so "Recent" caps at already-released titles and "Upcoming" starts today.
 */
fun seerrShelvesFor(
    source: SeerrCatalogSource,
    todayIso: String,
    studioId: Int? = null,
    networkId: Int? = null,
    movieGenreId: Int? = null,
    tvGenreId: Int? = null,
    movieWatchProviderId: Int? = null,
    watchRegion: String? = null,
    rotation: Int = 0,
): List<SeerrShelf> {
    val shelves = mutableListOf<SeerrShelf>()

    fun addMovieShelves(studio: Int? = null, genre: Int? = null, watchProvider: Int? = null) {
        suspend fun movies(
            page: Int,
            sortBy: String? = null,
            gte: String? = null,
            lte: String? = null,
            votes: Int? = null,
        ): CatalogPage = source.discoverMoviesPage(
            page = page,
            studio = studio,
            genre = genre,
            sortBy = sortBy,
            releaseDateGte = gte,
            releaseDateLte = lte,
            voteCountGte = votes,
            watchProviders = watchProvider,
            watchRegion = if (watchProvider == null) null else watchRegion,
        )

        shelves += listOf(
            SeerrShelf(
                id = "movie:popular",
                title = T.seerr.shelfPopularMovies,
                kind = MediaKind.MOVIE,
                load = { page -> movies(page, sortBy = "popularity.desc") },
            ),
            SeerrShelf(
                id = "movie:recent",
                title = T.seerr.shelfRecentMovies,
                kind = MediaKind.MOVIE,
                load = { page -> movies(page, sortBy = "primary_release_date.desc", lte = todayIso) },
            ),
            SeerrShelf(
                id = "movie:upcoming",
                title = T.seerr.shelfUpcomingMovies,
                kind = MediaKind.MOVIE,
                load = { page -> movies(page, sortBy = "primary_release_date.asc", gte = todayIso) },
            ),
            SeerrShelf(
                id = "movie:top",
                title = T.seerr.shelfTopRatedMovies,
                kind = MediaKind.MOVIE,
                load = { page -> movies(page, sortBy = "vote_average.desc", votes = SEERR_TOP_RATED_VOTE_FLOOR) },
            ),
            SeerrShelf(
                id = "movie:available",
                title = T.seerr.shelfAvailableMovies,
                kind = MediaKind.MOVIE,
                load = { page -> availablePage({ p -> movies(p, sortBy = "popularity.desc") }, page = page, rotation = rotation) },
            ),
        )
    }

    fun addTvShelves(network: Int? = null, genre: Int? = null) {
        suspend fun shows(
            page: Int,
            sortBy: String? = null,
            gte: String? = null,
            lte: String? = null,
            votes: Int? = null,
        ): CatalogPage = source.discoverTvPage(
            page = page,
            network = network,
            genre = genre,
            sortBy = sortBy,
            firstAirDateGte = gte,
            firstAirDateLte = lte,
            voteCountGte = votes,
        )

        shelves += listOf(
            SeerrShelf(
                id = "tv:popular",
                title = T.seerr.shelfPopularShows,
                kind = MediaKind.SHOW,
                load = { page -> shows(page, sortBy = "popularity.desc") },
            ),
            SeerrShelf(
                id = "tv:recent",
                title = T.seerr.shelfRecentShows,
                kind = MediaKind.SHOW,
                load = { page -> shows(page, sortBy = "first_air_date.desc", lte = todayIso) },
            ),
            SeerrShelf(
                id = "tv:upcoming",
                title = T.seerr.shelfUpcomingShows,
                kind = MediaKind.SHOW,
                load = { page -> shows(page, sortBy = "first_air_date.asc", gte = todayIso) },
            ),
            SeerrShelf(
                id = "tv:top",
                title = T.seerr.shelfTopRatedShows,
                kind = MediaKind.SHOW,
                load = { page -> shows(page, sortBy = "vote_average.desc", votes = SEERR_TOP_RATED_VOTE_FLOOR) },
            ),
            SeerrShelf(
                id = "tv:available",
                title = T.seerr.shelfAvailableShows,
                kind = MediaKind.SHOW,
                load = { page -> availablePage({ p -> shows(p, sortBy = "popularity.desc") }, page = page, rotation = rotation) },
            ),
        )
    }

    if (studioId != null) addMovieShelves(studio = studioId)
    if (movieGenreId != null) addMovieShelves(genre = movieGenreId)
    if (networkId != null && movieWatchProviderId != null) addMovieShelves(watchProvider = movieWatchProviderId)
    if (networkId != null) addTvShelves(network = networkId)
    if (tvGenreId != null) addTvShelves(genre = tvGenreId)

    val rows = interleaved(shelves)
    val everything = everythingShelf(rows)
    return listOfNotNull(everything) + rows
}

private fun everythingShelf(rows: List<SeerrShelf>): SeerrShelf? {
    val popular = rows.filter { it.id.endsWith(":popular") }
    if (popular.isEmpty()) return null
    return SeerrShelf(
        id = "all",
        title = T.seerr.shelfEverything,
        kind = popular.first().kind,
        load = popular.first().load,
        tabs = popular,
    )
}

private fun interleaved(shelves: List<SeerrShelf>): List<SeerrShelf> {
    val movies = shelves.filter { it.kind == MediaKind.MOVIE }
    val shows = shelves.filter { it.kind != MediaKind.MOVIE }
    if (movies.isEmpty() || shows.isEmpty()) return shelves
    val out = ArrayList<SeerrShelf>(shelves.size)
    val max = maxOf(movies.size, shows.size)
    for (i in 0 until max) {
        if (i < movies.size) out += movies[i]
        if (i < shows.size) out += shows[i]
    }
    return out
}

private suspend fun availablePage(
    fetch: suspend (Int) -> CatalogPage,
    page: Int,
    rotation: Int,
): CatalogPage {
    val found = mutableListOf<CatalogItem>()
    var hasMore = false
    for (offset in 0 until SEERR_AVAILABLE_SCAN_PAGES) {
        val result = fetch(page + rotation + offset)
        hasMore = result.hasMore
        found += result.items.filter(::isAvailable)
        if (found.isNotEmpty() || !result.hasMore) break
    }
    return CatalogPage(items = found, hasMore = hasMore)
}

private fun isAvailable(item: CatalogItem): Boolean {
    val availability = item.serverState?.availability
    return availability == CatalogAvailability.AVAILABLE || availability == CatalogAvailability.PARTIALLY_AVAILABLE
}
