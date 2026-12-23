package com.edde746.plezy.presentation.settings

import com.edde746.plezy.data.settings.DeviceSetting
import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.presentation.libraries.PLEBZ_YEAR_SETTINGS
import com.edde746.plezy.presentation.libraries.PlebzYearRange
import com.edde746.plezy.presentation.libraries.PlebzYearRanges
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CoroutineScope
import kotlin.time.Clock

/**
 * Plebz: Settings → Libraries → Year range (Plebz 2.x's): films' and series' release-year ranges, each end typed as a
 * year or left empty ("any"), then whether the ranges reach Home and Explore too. Two ranges because the years wanted
 * from films are rarely the years wanted from series.
 */
internal class PlebzYearFilterPage(
    settings: DeviceSettingsRepository,
    parentScope: CoroutineScope,
    private val clock: Clock = Clock.System,
) : RowPageStore(settings, parentScope, { T.plebzYearFilter.title }) {
    init {
        start(PLEBZ_YEAR_SETTINGS)
    }

    /** One past this year: libraries carry titles announced for next year. */
    private val maxYear: Int get() = PlebzYearRanges.yearOf(clock.now()) + 1

    override fun build(rows: Rows): List<SettingsGroup> {
        val movies = PlebzYearRange.of(value(AppSettings.yearFilterMovieFrom), value(AppSettings.yearFilterMovieTo))
        val shows = PlebzYearRange.of(value(AppSettings.yearFilterShowFrom), value(AppSettings.yearFilterShowTo))
        return listOf(
            SettingsGroup(
                "movies", T.plebzYearFilter.movies,
                ends(rows, MOVIES, AppSettings.yearFilterMovieFrom, AppSettings.yearFilterMovieTo, movies, SettingIcon.MOVIE),
            ),
            SettingsGroup(
                "shows", T.plebzYearFilter.shows,
                ends(rows, SHOWS, AppSettings.yearFilterShowFrom, AppSettings.yearFilterShowTo, shows, SettingIcon.TV),
            ),
            SettingsGroup(
                "beyond", null,
                listOf(
                    rows.toggle(
                        BEYOND, AppSettings.yearFilterBeyondLibraries, T.plebzYearFilter.beyondLibraries,
                        T.plebzYearFilter.beyondLibrariesDescription, SettingIcon.EXPLORE,
                    ),
                ),
            ),
        )
    }

    /** A range's From and To rows; From carries the range written out. */
    private fun ends(rows: Rows, prefix: String, from: DeviceSetting<Int>, to: DeviceSetting<Int>, range: PlebzYearRange, icon: SettingIcon) =
        listOf(
            year(rows, prefix + FROM, from, T.plebzYearFilter.from, rangeLabel(range), icon),
            year(rows, prefix + TO, to, T.plebzYearFilter.to, null, icon),
        )

    /** A year typed in a dialog; empty leaves that end open, the reset action empties it. */
    private fun year(rows: Rows, id: String, setting: DeviceSetting<Int>, title: String, caption: String?, icon: SettingIcon): SettingTextRow {
        val current = value(setting)
        val check = { text: String ->
            val typed = text.trim()
            val year = typed.toIntOrNull()
            if (typed.isEmpty() || (year != null && year in PlebzYearRange.LOWEST_YEAR..maxYear)) null else T.plebzYearFilter.invalid(maxYear.toString())
        }
        return rows.text(
            id = id,
            title = title,
            caption = caption,
            value = if (current > 0) current.toString() else T.plebzYearFilter.anyYear,
            fieldLabel = title,
            hint = T.plebzYearFilter.hint(maxYear.toString()),
            resetLabel = T.plebzYearFilter.anyYear,
            icon = icon,
            fieldValue = if (current > 0) current.toString() else "",
            reset = {
                write(setting, 0)
                null
            },
            check = check,
        ) { text ->
            val year = text.trim().toIntOrNull() ?: 0
            if (year != current) write(setting, year)
            null
        }
    }

    private fun rangeLabel(range: PlebzYearRange): String = if (range.isEmpty) {
        T.plebzYearFilter.anyYear
    } else {
        T.plebzYearFilter.rangeLabel(range.from?.toString() ?: T.plebzYearFilter.anyYear, range.to?.toString() ?: T.plebzYearFilter.anyYear)
    }

    companion object {
        const val MOVIES = "year_movies"
        const val SHOWS = "year_shows"
        const val FROM = "_from"
        const val TO = "_to"
        const val BEYOND = "year_beyond_libraries"
    }
}
