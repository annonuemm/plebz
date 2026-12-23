package com.edde746.plezy.presentation.libraries

import com.edde746.plezy.model.LibraryFilter
import com.edde746.plezy.model.MediaFilterField
import com.edde746.plezy.model.MediaHub
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.data.settings.DeviceSetting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Plebz: a range of release years (Plebz 2.x's `YearRange`). Both ends are optional: "from 1985" with no end means up to
 * whatever comes out next, and an empty range filters nothing.
 */
data class PlebzYearRange(val from: Int? = null, val to: Int? = null) {
    val isEmpty: Boolean get() = from == null && to == null

    /**
     * Whether a title from [year] belongs. A title whose year the server never supplied is kept: an unknown year is not
     * evidence of the wrong year, and hiding it would make the library look damaged.
     */
    fun allows(year: Int?): Boolean {
        if (isEmpty || year == null) return true
        if (from != null && year < from) return false
        if (to != null && year > to) return false
        return true
    }

    /**
     * The range written out, the only form the servers take (Plex `year=1985,1986,…`, Jellyfin `Years=…`; neither has
     * "or later"): an open end closes at [upperBound] (next year: a library carries titles announced for it) or
     * [lowerBound].
     */
    fun years(upperBound: Int, lowerBound: Int = LOWEST_YEAR): List<Int> {
        if (isEmpty) return emptyList()
        val start = from ?: lowerBound
        val end = to ?: upperBound
        return if (end < start) emptyList() else (start..end).toList()
    }

    companion object {
        const val LOWEST_YEAR = 1900

        /**
         * A stored pair of years as a range: zero and below mean "not set", and a pair the wrong way round reads as the
         * range meant (nobody types 2010–1997 to see nothing).
         */
        fun of(from: Int, to: Int): PlebzYearRange {
            val start = from.takeIf { it > 0 }
            val end = to.takeIf { it > 0 }
            return if (start != null && end != null && end < start) PlebzYearRange(end, start) else PlebzYearRange(start, end)
        }
    }
}

/**
 * Plebz: the year filter's settings (Plebz 2.x's): one range for films, one for series, always applied in the libraries
 * (on the server, so paging and totals stay right) and, with [beyondLibraries], on Home and Explore too (on the device:
 * their rows come ready-made). Search is never filtered: a title asked for by name is to be found.
 */
data class PlebzYearRanges(
    val movies: PlebzYearRange = PlebzYearRange(),
    val shows: PlebzYearRange = PlebzYearRange(),
    val beyondLibraries: Boolean = false,
) {
    val isEmpty: Boolean get() = movies.isEmpty && shows.isEmpty

    /** The range a library of [kind] keeps to: films' for a film library, series' for a series library, else none. */
    fun forLibrary(kind: MediaKind): PlebzYearRange = when (kind) {
        MediaKind.MOVIE -> movies
        MediaKind.SHOW -> shows
        else -> PlebzYearRange()
    }

    /** The server filter clause of a library of [kind]; null when its range is empty. */
    fun libraryClause(kind: MediaKind, now: Instant = Clock.System.now()): LibraryFilter? {
        val years = forLibrary(kind).years(upperBound = yearOf(now) + 1)
        return if (years.isEmpty()) null else LibraryFilter(MediaFilterField.YEAR, years.map(Int::toString))
    }

    /**
     * Whether [item] passes outside the libraries. Seasons and episodes always pass: a 1999 series whose fourth season
     * aired in 2005 is still the 1999 series, and what belongs is decided on the series. Music, photos and channels are
     * left alone.
     */
    fun allows(item: MediaItem): Boolean {
        if (!beyondLibraries) return true
        return when (item.kind) {
            MediaKind.MOVIE -> movies.allows(item.year)
            MediaKind.SHOW -> shows.allows(item.year)
            else -> true
        }
    }

    /** [items] without the titles the ranges leave out, outside the libraries. */
    fun filter(items: List<MediaItem>): List<MediaItem> = if (!beyondLibraries || isEmpty) items else items.filter(::allows)

    /** [hub] without the titles the ranges leave out; a row left empty is handed back empty, for the caller to drop. */
    fun filter(hub: MediaHub): MediaHub {
        if (!beyondLibraries || isEmpty) return hub
        val kept = hub.items.filter(::allows)
        return if (kept.size == hub.items.size) hub else hub.copy(items = kept, size = kept.size)
    }

    companion object {
        /** The (UTC) calendar year of [instant]. */
        fun yearOf(instant: Instant): Int {
            // Days from the epoch to a civil date (H. Hinnant's algorithm), year only.
            val days = instant.epochSeconds.floorDiv(86_400L) + 719_468L
            val era = days.floorDiv(146_097L)
            val dayOfEra = days - era * 146_097L
            val yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
            val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
            val monthIndex = (5 * dayOfYear + 2) / 153
            val year = yearOfEra + era * 400 + if (monthIndex >= 10) 1 else 0
            return year.toInt()
        }
    }
}

/** The settings that make up the year filter, in [plebzYearRanges]' order. */
internal val PLEBZ_YEAR_SETTINGS: List<DeviceSetting<*>> = listOf(
    AppSettings.yearFilterMovieFrom,
    AppSettings.yearFilterMovieTo,
    AppSettings.yearFilterShowFrom,
    AppSettings.yearFilterShowTo,
    AppSettings.yearFilterBeyondLibraries,
)

/** Plebz: the year filter's ranges as stored, now and after every change. */
fun plebzYearRanges(settings: DeviceSettingsRepository): Flow<PlebzYearRanges> =
    settings.observe(PLEBZ_YEAR_SETTINGS).map { values ->
        PlebzYearRanges(
            movies = PlebzYearRange.of(values[0] as Int, values[1] as Int),
            shows = PlebzYearRange.of(values[2] as Int, values[3] as Int),
            beyondLibraries = values[4] as Boolean,
        )
    }.distinctUntilChanged()
