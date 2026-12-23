package com.edde746.plezy.presentation.trailerstage

import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.presentation.libraries.PlebzYearRange
import com.edde746.plezy.presentation.settings.LinkTrailing
import com.edde746.plezy.presentation.settings.RowPageStore
import com.edde746.plezy.presentation.settings.SettingCheckOption
import com.edde746.plezy.presentation.settings.SettingIcon
import com.edde746.plezy.presentation.settings.SettingsEmptyState
import com.edde746.plezy.presentation.settings.SettingsGroup
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Plebz: the trailer stage's "What are you in the mood for today?" (Plebz 2.x's setup screen) as a page of setting rows,
 * so it looks and walks as Settings does: the kind, the genres (every genre any eligible library knows, loaded behind
 * the drawn page), the years from and to, whether titles already seen come too, and Start. Every question may be left
 * open. Nothing here is stored: the answer is this evening's mood, kept for the app's run by the stage
 * ([PlebzTrailerStageStore]).
 *
 * [libraries] are the eligible libraries without their genres, as they come; [onStart] gets the answer and the libraries
 * with their genres where they were read in time.
 */
internal class PlebzTrailerStageSetup(
    settings: DeviceSettingsRepository,
    libraries: Flow<List<TrailerStageLibrary>>,
    initial: TrailerStageSelection,
    private val maxYear: () -> Int,
    parentScope: CoroutineScope,
    private val onStart: (TrailerStageSelection, List<TrailerStageLibrary>) -> Unit,
) : RowPageStore(settings, parentScope, { T.trailerStage.title }) {
    /** The answer so far. */
    var selection: TrailerStageSelection = initial
        private set

    /** The libraries as they came, before their genres; null until the first list. */
    private var bare: List<TrailerStageLibrary>? = null

    /** The same with their genres; null while they are read. */
    private var withGenres: List<TrailerStageLibrary>? = null
    private var genresJob: Job? = null

    /** A start asked for before the libraries came ([startWhenReady]). */
    private var startPending = false

    init {
        start(emptyList())
        follow(libraries) { list ->
            bare = list
            withGenres = null
            genresJob?.cancel()
            genresJob = scope.launch {
                val read = TrailerStageQueue.withGenres(list)
                withGenres = read
                publish()
            }
            if (startPending && list.isNotEmpty()) {
                startPending = false
                onStart(selection, list)
            }
        }
    }

    override val loading: Boolean get() = bare == null

    /** Starts the stage with the answer given before (this run's), as soon as there are libraries. */
    fun startWhenReady() {
        val list = bare
        if (list.isNullOrEmpty()) startPending = true else onStart(selection, withGenres ?: list)
    }

    override fun empty(): SettingsEmptyState? =
        if (bare?.isEmpty() == true) SettingsEmptyState(T.trailerStage.title, T.trailerStage.noLibraries, SettingIcon.MOVIE) else null

    /**
     * Every genre a library of the chosen kind knows, once under its one name across languages ([PlebzGenreNames]:
     * "Krimi" and "Crime" are one row), alphabetically.
     */
    private fun genreOptions(kind: TrailerStageKind): List<String> = withGenres.orEmpty()
        .filter { kind.accepts(it.kind) }
        .flatMap { it.genres.keys }
        .map(PlebzGenreNames::label)
        .filter { it.isNotEmpty() }
        .distinct()
        .sortedBy { it.lowercase() }

    override fun build(rows: Rows): List<SettingsGroup> {
        val list = bare ?: return emptyList()
        if (list.isEmpty()) return emptyList()
        val chosen = selection
        val genres = genreOptions(chosen.kind)
        val genreLabel = if (chosen.genres.isEmpty()) T.trailerStage.anything else chosen.genres.sortedBy { it.lowercase() }.joinToString(", ")
        val genreRow = when {
            withGenres == null -> rows.link(GENRES, T.trailerStage.genres, T.trailerStage.genresLoading, SettingIcon.LABEL, LinkTrailing.NONE, busy = true) {}
            genres.isEmpty() -> rows.link(GENRES, T.trailerStage.genres, T.trailerStage.noGenres, SettingIcon.LABEL, LinkTrailing.NONE) {}
            else -> rows.checklist(
                GENRES, T.trailerStage.genres, genreLabel, T.trailerStage.genresMain,
                genres.map { SettingCheckOption(it, it, it in chosen.genres) }, SettingIcon.LABEL,
            ) { checked ->
                // A genre is wanted or left out, never both.
                val picked = checked.toSet()
                change(chosen.copy(genres = picked, excludedGenres = chosen.excludedGenres - picked))
            }
        }
        // Plebz: genres to leave out (the user's call 2026-12-20): "Krimi, but no animation".
        val excludedRow = if (withGenres == null || genres.isEmpty()) {
            null
        } else {
            rows.checklist(
                EXCLUDED_GENRES, T.trailerStage.excludedGenres,
                if (chosen.excludedGenres.isEmpty()) T.trailerStage.excludedNone else chosen.excludedGenres.sortedBy { it.lowercase() }.joinToString(", "),
                T.trailerStage.excludedGenresDescription,
                genres.map { SettingCheckOption(it, it, it in chosen.excludedGenres) }, SettingIcon.VISIBILITY_OFF,
            ) { checked ->
                val left = checked.toSet()
                change(chosen.copy(excludedGenres = left, genres = chosen.genres - left))
            }
        }
        return listOf(
            SettingsGroup(
                "mood",
                T.trailerStage.mood,
                listOf(
                    rows.choice(
                        KIND, T.trailerStage.kind,
                        choices(TrailerStageKind.entries.toList(), ::kindLabel),
                        chosen.kind, SettingIcon.MOVIE,
                    ) { kind -> change(withKind(chosen, kind)) },
                    genreRow,
                    *listOfNotNull(excludedRow).toTypedArray(),
                    year(rows, YEAR_FROM, T.trailerStage.yearFrom, chosen.years.from) { chosen.copy(years = PlebzYearRange.of(it, chosen.years.to ?: 0)) },
                    year(rows, YEAR_TO, T.trailerStage.yearTo, chosen.years.to) { chosen.copy(years = PlebzYearRange.of(chosen.years.from ?: 0, it)) },
                    rows.toggle(
                        WATCHED, chosen.includeWatched, T.trailerStage.includeWatched, T.trailerStage.includeWatchedDescription,
                        SettingIcon.VISIBILITY,
                    ) { change(chosen.copy(includeWatched = it)) },
                ),
            ),
            SettingsGroup(
                "start",
                null,
                listOf(
                    rows.link(
                        START, T.trailerStage.start, startCaption(chosen), SettingIcon.PLAY_ARROW, LinkTrailing.NONE,
                        accent = true, subtitleLines = 2,
                    ) { onStart(chosen, withGenres ?: list) },
                ),
            ),
        )
    }

    /**
     * [selection] with [kind]: the genres only it still offers, as Plebz 2.x drops them, since a series genre left over
     * from the answer before would quietly filter every film away.
     */
    private fun withKind(selection: TrailerStageSelection, kind: TrailerStageKind): TrailerStageSelection {
        val offered = genreOptions(kind).toSet()
        if (withGenres == null) return selection.copy(kind = kind)
        return selection.copy(
            kind = kind,
            genres = selection.genres.filterTo(LinkedHashSet()) { it in offered },
            excludedGenres = selection.excludedGenres.filterTo(LinkedHashSet()) { it in offered },
        )
    }

    private fun change(next: TrailerStageSelection) {
        selection = next
        publish()
    }

    /** A year typed in a dialog; empty leaves that end open, the reset action empties it. */
    private fun year(rows: Rows, id: String, title: String, current: Int?, with: (Int) -> TrailerStageSelection) = rows.text(
        id = id,
        title = title,
        caption = null,
        value = current?.toString() ?: T.trailerStage.anything,
        fieldLabel = title,
        hint = T.plebzYearFilter.hint(maxYear().toString()),
        resetLabel = T.trailerStage.anything,
        icon = SettingIcon.SCHEDULE,
        fieldValue = current?.toString().orEmpty(),
        reset = {
            change(with(0))
            null
        },
        check = { text ->
            val typed = text.trim()
            val year = typed.toIntOrNull()
            if (typed.isEmpty() || (year != null && year in PlebzYearRange.LOWEST_YEAR..maxYear())) null else T.plebzYearFilter.invalid(maxYear().toString())
        },
    ) { text ->
        change(with(text.trim().toIntOrNull() ?: 0))
        null
    }

    companion object {
        const val KIND = "trailer_kind"
        const val GENRES = "trailer_genres"
        const val EXCLUDED_GENRES = "trailer_excluded_genres"
        const val YEAR_FROM = "trailer_year_from"
        const val YEAR_TO = "trailer_year_to"
        const val WATCHED = "trailer_watched"
        const val START = "trailer_start"

        fun kindLabel(kind: TrailerStageKind): String = when (kind) {
            TrailerStageKind.ANY -> T.trailerStage.kindAny
            TrailerStageKind.MOVIE -> T.trailerStage.kindMovie
            TrailerStageKind.SHOW -> T.trailerStage.kindShow
        }

        /** What Start will play: everything, everything unseen, or what fits the answer, in random order. */
        fun startCaption(selection: TrailerStageSelection): String = when {
            !selection.isWideOpen -> T.trailerStage.startNarrowed
            selection.includeWatched -> T.trailerStage.startAnything
            else -> T.trailerStage.startUnseen
        }
    }
}
