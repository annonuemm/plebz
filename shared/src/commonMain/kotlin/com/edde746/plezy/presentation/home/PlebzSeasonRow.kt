package com.edde746.plezy.presentation.home

import com.edde746.plezy.log.Log
import com.edde746.plezy.model.CalendarDate
import com.edde746.plezy.model.ExternalIds
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.MediaLibrary
import com.edde746.plezy.sport.daysFromCivil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlin.random.Random
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/** Plebz: the occasions the home screen has a row for; never two at once ([on]). */
enum class PlebzSeason(private val titles: String) {
    /** From the first Sunday of Advent to the 26th. */
    CHRISTMAS(PlebzSeasonTitles.CHRISTMAS),

    /** October. */
    HALLOWEEN(PlebzSeasonTitles.HALLOWEEN),

    /** The week up to the 14th of February. */
    VALENTINE(PlebzSeasonTitles.VALENTINE),

    /** The two weeks before Easter Sunday, to Easter Monday. */
    EASTER(PlebzSeasonTitles.EASTER),

    /** June to August: music films, concerts and music documentaries. */
    FESTIVAL(PlebzSeasonTitles.FESTIVAL),
    ;

    /** The hand-picked titles ([PlebzSeasonTitles]). */
    val catalog: List<PlebzSeasonTitle> by lazy { titles.lineSequence().filter { it.isNotBlank() }.map(PlebzSeasonTitle::parse).toList() }

    companion object {
        /** The season [date] falls in, or null. */
        fun on(date: CalendarDate): PlebzSeason? {
            val day = date.epochDay
            val easter = easterSunday(date.year).epochDay
            return when {
                day in firstAdvent(date.year)..daysFromCivil(date.year, 12, 26) -> CHRISTMAS
                date.month == 10 -> HALLOWEEN
                date.month == 2 && date.day in 7..14 -> VALENTINE
                day in easter - 14..easter + 1 -> EASTER
                date.month in 6..8 -> FESTIVAL
                else -> null
            }
        }

        /** The fourth Sunday before the 25th of December, in days since 1970. */
        internal fun firstAdvent(year: Int): Long {
            val eve = daysFromCivil(year, 12, 24)
            // 1970-01-01 was a Thursday: 0 is Sunday.
            return eve - (eve + 4).mod(7) - 21
        }

        /** The Gregorian Easter Sunday (Meeus, Jones and Butcher). */
        internal fun easterSunday(year: Int): CalendarDate {
            val a = year % 19
            val b = year / 100
            val c = year % 100
            val h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
            val l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7
            val m = (a + 11 * h + 22 * l) / 451
            val n = h + l - 7 * m + 114
            return CalendarDate(year, n / 31, n % 31 + 1)
        }
    }
}

/** Days since 1970. */
internal val CalendarDate.epochDay: Long get() = daysFromCivil(year, month, day)

/** One title a season's row may show. [names] are what a server may call it: the title as catalogues have it, and the German one. */
data class PlebzSeasonTitle(val kind: MediaKind, val year: Int?, val ids: ExternalIds, val names: List<String>) {
    val key: String get() = ids.imdb ?: "$kind:${ids.tmdb}"

    /** What films that belong together share: the first two words, both longer than an article ("Harry Potter"). */
    internal val saga: String? get() = names.first().split(' ').take(2).takeIf { words -> words.size == 2 && words.all { it.length > 3 } }?.joinToString(" ")

    companion object {
        fun parse(line: String): PlebzSeasonTitle {
            val fields = line.split('|')
            return PlebzSeasonTitle(
                kind = if (fields[0] == "s") MediaKind.SHOW else MediaKind.MOVIE,
                year = fields[1].toInt(),
                ids = ExternalIds(imdb = "tt" + fields[2], tmdb = fields[3].toIntOrNull()),
                names = fields.drop(4),
            )
        }
    }
}

/** A copy of a title on a server, by its ids. */
@Serializable
data class PlebzSeasonCopy(val server: String, val item: String, val library: String? = null)

/** Where a title was found when it was asked for [at] (epoch seconds); no [copies] when it was nowhere. */
@Serializable
data class PlebzSeasonFound(val at: Long, val copies: List<PlebzSeasonCopy>)

/** What [PlebzSeasonRow] found, over restarts: ids only, no titles and no addresses. */
interface PlebzSeasonMemory {
    suspend fun load(): Map<String, PlebzSeasonFound>

    suspend fun save(found: Map<String, PlebzSeasonFound>)

    object None : PlebzSeasonMemory {
        override suspend fun load(): Map<String, PlebzSeasonFound> = emptyMap()

        override suspend fun save(found: Map<String, PlebzSeasonFound>) = Unit
    }
}

/** [PlebzSeasonMemory] as a file in the app's own [directory]. */
class FilePlebzSeasonMemory(private val directory: String) : PlebzSeasonMemory {
    private val file get() = Path(directory, "season_row.json")
    private val serializer = MapSerializer(String.serializer(), PlebzSeasonFound.serializer())
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun load(): Map<String, PlebzSeasonFound> = withContext(Dispatchers.Default) {
        if (!SystemFileSystem.exists(file)) return@withContext emptyMap()
        json.decodeFromString(serializer, SystemFileSystem.source(file).buffered().use { it.readString() })
    }

    override suspend fun save(found: Map<String, PlebzSeasonFound>) = withContext(Dispatchers.Default) {
        SystemFileSystem.createDirectories(Path(directory))
        val temp = Path(directory, "season_row.json.tmp")
        SystemFileSystem.sink(temp).buffered().use { it.writeString(json.encodeToString(serializer, found)) }
        SystemFileSystem.atomicMove(temp, file)
    }
}

/** The season's row as last read; [items] may be empty. */
data class PlebzSeasonPick(val season: PlebzSeason, val items: List<MediaItem>)

/**
 * Plebz: the season's row: films and series for the occasion out of the viewer's own libraries, in place of the rows Plex
 * puts together itself ([isPlexCurated]), which list whatever carries the keyword. What qualifies is a hand-picked list
 * ([PlebzSeason.catalog]) and, for films newer than the app, what [news] calls well rated by many; stars alone do not
 * tell (a television film nobody knows has its 6.9 too). Classics, later favourites, new titles and series take turns,
 * and every day brings the next ones ([arranged]).
 *
 * A server is asked title by title ([find]), a few at a time, which takes a while; so the row shows as soon as it fills a
 * screen, and where a title was found, or that it wasn't, is remembered ([memory]). [learn] asks for the rest of the list
 * in the background, and from then on a day's row is only read ([read]).
 */
class PlebzSeasonRow(
    /** Every copy of a title on the viewer's servers, best first; null when a server could not answer. */
    private val find: suspend (PlebzSeasonTitle) -> List<MediaItem>?,
    /** The item of a remembered copy; null when it is gone. */
    private val read: suspend (PlebzSeasonCopy) -> MediaItem?,
    /** Films for the season released since the date that many rated well; empty without a catalogue to ask. */
    private val news: suspend (PlebzSeason, since: CalendarDate, until: CalendarDate) -> List<PlebzSeasonTitle> = { _, _, _ -> emptyList() },
    private val memory: PlebzSeasonMemory = PlebzSeasonMemory.None,
    private val now: () -> Long,
) {
    private var foundIn: Set<String> = emptySet()
    private val items = HashMap<String, List<MediaItem>>()
    private var known: HashMap<String, PlebzSeasonFound>? = null
    private var unsaved = 0
    private var latest: Triple<PlebzSeason, CalendarDate, List<PlebzSeasonTitle>>? = null

    /**
     * The row for [season] on [date] out of [libraries]; titles [underWay] (Continue Watching) and those seen lately stay
     * out. [early] takes the first [EARLY] titles as soon as they are found, unless the whole row comes at once.
     */
    suspend fun pick(
        season: PlebzSeason,
        date: CalendarDate,
        libraries: List<MediaLibrary>,
        underWay: List<MediaItem> = emptyList(),
        early: (PlebzSeasonPick) -> Unit = {},
    ): PlebzSeasonPick {
        enter(libraries)
        if (foundIn.isEmpty()) return PlebzSeasonPick(season, emptyList())
        val titles = newsFor(season, date)
        val missing = (season.catalog + titles).mapNotNullTo(HashSet()) { title -> title.key.takeIf { known()[slot(title)]?.copies?.isEmpty() == true } }
        val order = arranged(season.catalog, titles, date, missing)
        val onDeck = underWay.flatMapTo(HashSet()) { listOfNotNull(PlebzRecommendations.copyKeyOf(it), it.grandparentId?.let { show -> "${it.serverId}:$show" }) }
        val seenSince = now() - SEEN_LATELY.inWholeSeconds
        val picked = mutableListOf<MediaItem>()
        val keys = HashSet<String>()
        val turns = Semaphore(CONCURRENCY)
        var toldEarly = false
        for (batch in order.chunked(BATCH)) {
            val answers = coroutineScope { batch.map { title -> async { turns.withPermit { copiesOf(title) } } }.awaitAll() }
            for (copies in answers) {
                val copy = copies.firstOrNull() ?: continue
                val key = PlebzRecommendations.copyKeyOf(copy)
                if (key in onDeck || copy.globalKey in onDeck || copies.any { (it.lastViewedAt ?: 0) > seenSince }) continue
                if (keys.add(key)) picked += copy
            }
            if (picked.size >= ROW_LIMIT) break
            if (!toldEarly && picked.size >= EARLY) {
                toldEarly = true
                early(PlebzSeasonPick(season, picked.toList()))
            }
        }
        save()
        return PlebzSeasonPick(season, picked.take(ROW_LIMIT))
    }

    /** Asks for the season's titles not yet known, and again for those asked for too long ago, gently. */
    suspend fun learn(season: PlebzSeason, date: CalendarDate, libraries: List<MediaLibrary>) {
        enter(libraries)
        if (foundIn.isEmpty()) return
        val due = (season.catalog + newsFor(season, date)).distinctBy { it.key }.filter { title ->
            val found = known().get(slot(title)) ?: return@filter true
            now() - found.at > (if (found.copies.isEmpty()) MISSING_FOR else FOUND_FOR).inWholeSeconds
        }
        for (batch in due.chunked(LEARN_CONCURRENCY)) {
            coroutineScope { batch.map { title -> async { ask(title) } }.awaitAll() }
            if (unsaved >= SAVE_EVERY) save()
        }
        save()
    }

    private suspend fun enter(libraries: List<MediaLibrary>) {
        val shown = libraries.mapTo(HashSet()) { it.globalKey }
        if (shown == foundIn) return
        items.clear()
        foundIn = shown
        known()
    }

    /** The visible copies of [title], best first; of a remembered one only the best. */
    private suspend fun copiesOf(title: PlebzSeasonTitle): List<MediaItem> {
        items[title.key]?.let { return it }
        val found = known()[slot(title)]?.takeIf { now() - it.at < KEPT.inWholeSeconds } ?: return ask(title)
        val best = found.copies.firstOrNull() ?: return emptyList()
        val item = guarded { read(best) } ?: return ask(title)
        return listOf(if (item.libraryId == null) item.copy(libraryId = best.library) else item).also { items[title.key] = it }
    }

    private suspend fun ask(title: PlebzSeasonTitle): List<MediaItem> {
        val copies = guarded { find(title) }?.filter { it.libraryGlobalKey in foundIn } ?: return emptyList()
        items[title.key] = copies
        known()[slot(title)] = PlebzSeasonFound(now(), copies.mapNotNull { PlebzSeasonCopy(it.serverId ?: return@mapNotNull null, it.id, it.libraryId) })
        unsaved++
        return copies
    }

    private suspend fun known(): HashMap<String, PlebzSeasonFound> =
        known ?: HashMap(guarded { memory.load() }.orEmpty()).also { if (known == null) known = it }.let { known!! }

    private suspend fun save() {
        if (unsaved == 0) return
        val fresh = known().filterValues { now() - it.at < KEPT.inWholeSeconds }
        unsaved = 0
        guarded { memory.save(fresh) }
    }

    /** What is found hangs on the libraries that count, and so on the profile. */
    private fun slot(title: PlebzSeasonTitle): String = "${foundIn.hashCode().toUInt().toString(16)}:${title.key}"

    private suspend fun newsFor(season: PlebzSeason, date: CalendarDate): List<PlebzSeasonTitle> {
        latest?.let { (of, on, titles) -> if (of == season && on == date) return titles }
        // A catalogue that keeps the row waiting is left out today.
        val titles = guarded { withTimeoutOrNull(NEWS_WAIT) { news(season, CalendarDate(date.year - NEW_YEARS, 1, 1), date) } } ?: return emptyList()
        latest = Triple(season, date, titles)
        return titles
    }

    private suspend fun <T> guarded(block: suspend () -> T): T? = try {
        block()
    } catch (e: Throwable) {
        if (e is CancellationException) throw e
        Log.d(TAG, e) { "Season row: a lookup failed" }
        null
    }

    companion object {
        private const val TAG = "SeasonRow"

        /** Titles the row shows. */
        const val ROW_LIMIT = 20

        /** The row shows with this many: a TV's width. */
        const val EARLY = 8

        /** Titles looked up at once: a weak TV box shares its connection with the page's artwork. */
        const val CONCURRENCY = 4
        private const val BATCH = 8
        private const val LEARN_CONCURRENCY = 2
        private const val SAVE_EVERY = 20

        /** A title seen this recently stays out: the row is there to find the next one. */
        val SEEN_LATELY = 30.days

        /** How long what is remembered counts; [learn] asks again earlier, for a title that wasn't there sooner than for one that was. */
        val KEPT = 21.days
        val FOUND_FOR = 10.days
        val MISSING_FOR = 3.days

        private val NEWS_WAIT = 5.seconds

        /** New is what came out this year or in the two before. */
        const val NEW_YEARS = 2

        /** Films before this year are the classics. */
        const val CLASSICS_BEFORE = 2000

        /**
         * Classics, later favourites, new titles and series in turn, without those in [missing] (their keys). Each kind is
         * shuffled once a year and moves on by a row's share every day, so that a title returns only after the others had
         * their turn. Of films that belong together ("Harry Potter") one comes first, the others last.
         */
        internal fun arranged(catalog: List<PlebzSeasonTitle>, news: List<PlebzSeasonTitle>, date: CalendarDate, missing: Set<String> = emptySet()): List<PlebzSeasonTitle> {
            val random = Random(date.year)
            val known = catalog.mapNotNullTo(HashSet()) { it.ids.tmdb }
            val all = catalog + news.filter { it.ids.tmdb !in known }
            val (recent, older) = all.partition { (it.year ?: 0) >= date.year - NEW_YEARS }
            val (series, films) = older.partition { it.kind == MediaKind.SHOW }
            val (classics, favourites) = films.partition { (it.year ?: 0) < CLASSICS_BEFORE }
            val pools = listOf(classics, favourites, recent, series).map { pool ->
                val here = pool.shuffled(random).filterNot { it.key in missing }
                val start = if (here.isEmpty()) 0 else (date.epochDay * (ROW_LIMIT / POOLS)).mod(here.size)
                here.drop(start) + here.take(start)
            }
            val turns = buildList { for (turn in 0 until pools.maxOf { it.size }) pools.forEach { pool -> pool.getOrNull(turn)?.let(::add) } }
            val sagas = HashSet<String>()
            val (first, further) = turns.partition { title -> title.saga?.let(sagas::add) ?: true }
            return first + further
        }

        private const val POOLS = 4
    }
}

/**
 * Plebz: how a season's new films are asked for in TMDB's catalogue: by genre or keyword, rated at least [average] by at
 * least [votes]. The count keeps the unknown ones out.
 */
class PlebzSeasonNews private constructor(val genre: Int? = null, val keyword: Int? = null, val without: Int? = null, val votes: Int, val average: Double) {
    companion object {
        private const val HORROR_GENRE = 27

        // Without horror: "Terrifier 3" is set at Christmas too.
        private val CHRISTMAS = PlebzSeasonNews(keyword = 207317, without = HORROR_GENRE, votes = 100, average = 6.3)
        private val HORROR = PlebzSeasonNews(genre = HORROR_GENRE, votes = 500, average = 6.6)
        private val ROMANCE = PlebzSeasonNews(genre = 10749, votes = 300, average = 6.7)
        private val MUSIC = PlebzSeasonNews(genre = 10402, votes = 100, average = 6.8)

        /** Null for Easter, which has no new films worth a query. */
        fun of(season: PlebzSeason): PlebzSeasonNews? = when (season) {
            PlebzSeason.CHRISTMAS -> CHRISTMAS
            PlebzSeason.HALLOWEEN -> HORROR
            PlebzSeason.VALENTINE -> ROMANCE
            PlebzSeason.FESTIVAL -> MUSIC
            PlebzSeason.EASTER -> null
        }

        /** A catalogue's film; its [title] is in the app's language. */
        fun title(tmdb: Int, title: String, original: String?, year: Int?): PlebzSeasonTitle =
            PlebzSeasonTitle(MediaKind.MOVIE, year, ExternalIds(tmdb = tmdb), listOfNotNull(original, title).distinct())
    }
}
