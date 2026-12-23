package com.edde746.plezy.presentation.trailerstage

import com.edde746.plezy.model.LibraryFilter
import com.edde746.plezy.model.LibraryFilterOperator
import com.edde746.plezy.model.LibraryQuery
import com.edde746.plezy.model.LibrarySort
import com.edde746.plezy.model.LibrarySortDirection
import com.edde746.plezy.model.MediaFilterField
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.presentation.libraries.PlebzYearRange

/** Plebz: what the viewer is in the mood for on the trailer stage (Plebz 2.x's): films, series, or no preference. */
enum class TrailerStageKind {
    ANY,
    MOVIE,
    SHOW,
    ;

    /** The library kinds this draws from. [ANY] takes both, which is why the stage asks each library on its own. */
    val mediaKinds: List<MediaKind>
        get() = when (this) {
            ANY -> listOf(MediaKind.MOVIE, MediaKind.SHOW)
            MOVIE -> listOf(MediaKind.MOVIE)
            SHOW -> listOf(MediaKind.SHOW)
        }

    fun accepts(kind: MediaKind): Boolean = kind in mediaKinds
}

/**
 * Plebz: one evening's answer to "what am I in the mood for" (Plebz 2.x's `TrailerStageSelection`): a kind, any number
 * of genres, a release-year range, and whether titles already seen come too. Every part may be left open, and an open
 * part is simply a clause the query never carries.
 *
 * [genres] are display names, not backend ids: a Plex genre's id belongs to its library, so the name is the only
 * identity that survives two libraries and two servers; each library resolves them to its own values
 * ([genreValuesFor]). [includeWatched] is off by default (the user's call 2026-12-18): the stage is for finding
 * something new, so it asks for unwatched titles only unless told otherwise.
 *
 * Plebz (the user's calls 2026-12-20, after a "Krimi" evening brought children's animation and action): genres are
 * named once across languages ([PlebzGenreNames]); a picked genre must be the title's main genre, its first
 * ([admits]), since Plex tags an animated film "Krimi" as readily as a crime film; [excludedGenres] take every title
 * carrying one of them away.
 */
data class TrailerStageSelection(
    val kind: TrailerStageKind = TrailerStageKind.ANY,
    val genres: Set<String> = emptySet(),
    val years: PlebzYearRange = PlebzYearRange(),
    val includeWatched: Boolean = false,
    val excludedGenres: Set<String> = emptySet(),
) {
    /** No kind, genre or year asked for, and nothing left out. */
    val isWideOpen: Boolean get() = kind == TrailerStageKind.ANY && genres.isEmpty() && years.isEmpty && excludedGenres.isEmpty()

    /** This library's own values for the chosen [genres] in every spelling it uses, none where it has no such genre. */
    fun genreValuesFor(libraryGenres: Map<String, String>): List<String> = valuesFor(genres, libraryGenres)

    /** This library's own values for the [excludedGenres]. */
    fun excludedValuesFor(libraryGenres: Map<String, String>): List<String> = valuesFor(excludedGenres, libraryGenres)

    private fun valuesFor(names: Set<String>, libraryGenres: Map<String, String>): List<String> {
        if (names.isEmpty()) return emptyList()
        val wanted = names.mapTo(HashSet(), PlebzGenreNames::label)
        return libraryGenres.mapNotNull { (name, value) -> value.takeIf { PlebzGenreNames.label(name) in wanted } }.distinct()
    }

    /**
     * Whether [item] belongs on the stage by its genres as the library listed them: none excluded, and with genres
     * picked, its main genre (the first) among them. A title listed without genres stays: the server's filter chose it.
     */
    fun admits(item: MediaItem): Boolean {
        val names = item.genres.orEmpty().map(PlebzGenreNames::label).filter { it.isNotEmpty() }
        if (names.isEmpty()) return true
        if (excludedGenres.isNotEmpty()) {
            val excluded = excludedGenres.mapTo(HashSet(), PlebzGenreNames::label)
            if (names.any { it in excluded }) return false
        }
        return genres.isEmpty() || names.first() in genres.mapTo(HashSet(), PlebzGenreNames::label)
    }

    /**
     * Whether a library with these genres can serve this selection at all: false only when genres were asked for and
     * the library knows none of them (a documentary library genuinely has no "Film noir").
     */
    fun canBeServedBy(libraryGenres: Map<String, String>): Boolean = genres.isEmpty() || genreValuesFor(libraryGenres).isNotEmpty()

    /**
     * The query for one library, in random order (the same selection on two evenings must not open with the same
     * trailer). [libraryGenres] maps a genre's name to the library's filter value; an empty map (genres never loaded)
     * drops the genre clause rather than guessing, so the stage shows too much rather than nothing. A year range is
     * written out year by year, the one form both Plex and Jellyfin take; an open end runs to [upperBound] (next year:
     * libraries carry titles announced for it). [excludeOnServer] sends the excluded genres along (Plex takes
     * `genre!=`; Jellyfin's `/Items` has no exclusion, so [admits] alone drops them there).
     */
    fun queryFor(
        libraryKind: MediaKind,
        libraryGenres: Map<String, String>,
        offset: Int,
        limit: Int,
        upperBound: Int,
        excludeOnServer: Boolean = false,
    ): LibraryQuery {
        val genreValues = genreValuesFor(libraryGenres)
        val excludedValues = if (excludeOnServer) excludedValuesFor(libraryGenres) else emptyList()
        val years = years.years(upperBound = upperBound)
        return LibraryQuery(
            kind = libraryKind,
            offset = offset,
            limit = limit,
            sort = LibrarySort(RANDOM_SORT, LibrarySortDirection.ASCENDING),
            filters = listOfNotNull(
                genreValues.takeIf { it.isNotEmpty() }?.let { LibraryFilter(MediaFilterField.GENRE, it) },
                excludedValues.takeIf { it.isNotEmpty() }?.let { LibraryFilter(MediaFilterField.GENRE, it, LibraryFilterOperator.IS_NOT) },
                years.takeIf { it.isNotEmpty() }?.let { picked -> LibraryFilter(MediaFilterField.YEAR, picked.map(Int::toString)) },
                if (includeWatched) null else LibraryFilter(MediaFilterField.UNWATCHED, listOf("1")),
            ),
        )
    }

    companion object {
        const val RANDOM_SORT = "random"
    }
}
