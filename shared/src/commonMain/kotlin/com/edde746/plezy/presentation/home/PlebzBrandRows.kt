package com.edde746.plezy.presentation.home

import com.edde746.plezy.log.Log
import com.edde746.plezy.model.LibraryPage
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.MediaLibrary
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * Plebz: the streaming services the home screen can give a row of their own (Plebz 2.x's `StreamingBrand`): every
 * title of theirs on one of the viewer's servers. "Theirs" is what the servers say: a series names the network it was
 * made for (Plex's `network`, Jellyfin's studios), a film its studio. So a row means *made by*, not *on offer at*.
 *
 * New ones go at the end: the stored layout names them by [shortcut], and [PlebzBrandLayout.decode] appends whatever a
 * stored layout does not know.
 */
enum class PlebzStreamingBrand(val shortcut: String, val displayName: String, val names: List<String>, val shownByDefault: Boolean = false) {
    NETFLIX("netflix", "Netflix", listOf("Netflix", "Netflix Animation", "Netflix Studios"), shownByDefault = true),
    PRIME(
        "prime", "Prime Video",
        listOf("Prime Video", "Amazon Prime Video", "Amazon", "Amazon Studios", "Amazon MGM Studios", "Amazon Freevee", "Freevee"),
        shownByDefault = true,
    ),
    DISNEY("disney", "Disney+", listOf("Disney+", "Disney Plus"), shownByDefault = true),
    HBO("hbo", "HBO Max", listOf("HBO", "HBO Max", "Max", "HBO Films", "HBO Documentary Films"), shownByDefault = true),
    APPLE("apple", "Apple TV", listOf("Apple TV", "Apple TV+", "Apple Original Films", "Apple Studios"), shownByDefault = true),
    PARAMOUNT("paramount", "Paramount+", listOf("Paramount+", "Paramount Plus", "Paramount+ with Showtime")),
    SKY(
        "sky", "Sky",
        listOf(
            "Sky", "Sky Atlantic", "Sky One", "Sky 1", "Sky Max", "Sky Showcase", "Sky Deutschland", "Sky Studios", "Sky Cinema",
            "Sky Comedy", "Sky Crime", "Sky Witness", "Sky Documentaries",
        ),
    ),
    MAGENTA("magenta", "MagentaTV", listOf("MagentaTV", "Magenta TV")),
    RTL_PLUS("rtlplus", "RTL+", listOf("RTL+", "RTL Plus", "TVNOW", "TV Now")),
    JOYN("joyn", "Joyn", listOf("Joyn", "Joyn Plus+", "Joyn PLUS+")),
    HULU("hulu", "Hulu", listOf("Hulu")),
    PEACOCK("peacock", "Peacock", listOf("Peacock")),
    CRUNCHYROLL("crunchyroll", "Crunchyroll", listOf("Crunchyroll")),
    ;

    companion object {
        fun fromShortcut(shortcut: String): PlebzStreamingBrand? = entries.firstOrNull { it.shortcut == shortcut }

        /** The brand a server's studio or network name stands for: a name must match whole ("Disney Channel" is not Disney+). */
        fun matching(serverName: String): PlebzStreamingBrand? {
            val wanted = normalizeBrandName(serverName)
            return if (wanted.isEmpty()) null else byName[wanted]
        }

        private val byName: Map<String, PlebzStreamingBrand> by lazy {
            entries.flatMap { brand -> brand.names.map { normalizeBrandName(it) to brand } }.toMap()
        }
    }
}

/** Letters and digits only, with `+` and `&` spelled out: "Apple TV+" and "apple tv plus" are one name, "Apple TV" another. */
fun normalizeBrandName(name: String): String =
    name.lowercase().replace("+", "plus").replace("&", "and").filter { it in 'a'..'z' || it in '0'..'9' }

/** Plebz: which brand rows the home screen shows and in which order, arranged as the Sport page's leagues. */
data class PlebzBrandLayout(val order: List<PlebzStreamingBrand>, val hidden: Set<PlebzStreamingBrand>) {
    /** The ones on show, in order. Never empty: the last one cannot be hidden, and a layout hiding all shows the first. */
    val visible: List<PlebzStreamingBrand> get() = order.filterNot { it in hidden }.ifEmpty { listOf(order.first()) }

    fun isHidden(brand: PlebzStreamingBrand): Boolean = brand !in visible

    fun withOrder(order: List<PlebzStreamingBrand>): PlebzBrandLayout = copy(order = order)

    /** [brand] hidden or shown; hiding the last one on show is refused. */
    fun withHidden(brand: PlebzStreamingBrand, hide: Boolean): PlebzBrandLayout {
        if (hide && visible == listOf(brand)) return this
        return copy(hidden = if (hide) hidden + brand else hidden - brand)
    }

    /** `netflix,prime,-sky,…`: the order, a minus before each hidden one. */
    fun encode(): String = order.joinToString(",") { (if (it in hidden) "-" else "") + it.shortcut }

    companion object {
        val STANDARD: PlebzBrandLayout = decode("")

        fun decode(stored: String): PlebzBrandLayout {
            val order = mutableListOf<PlebzStreamingBrand>()
            val hidden = HashSet<PlebzStreamingBrand>()
            for (raw in stored.split(',')) {
                val entry = raw.trim()
                if (entry.isEmpty()) continue
                val hide = entry.startsWith('-')
                val brand = PlebzStreamingBrand.fromShortcut(entry.removePrefix("-")) ?: continue
                if (brand in order) continue
                order += brand
                if (hide) hidden += brand
            }
            for (brand in PlebzStreamingBrand.entries) {
                if (brand in order) continue
                order += brand
                if (!brand.shownByDefault) hidden += brand
            }
            return PlebzBrandLayout(order, hidden)
        }
    }
}

/** A studio or network a library lists: the field it is filtered on, the value's id there, and its name. */
data class PlebzBrandTag(val field: String, val id: String, val name: String)

/** One brand's row: what it shows, and whether "Alle" has more behind it. */
data class PlebzBrandRow(val brand: PlebzStreamingBrand, val items: List<MediaItem>, val more: Boolean)

/**
 * Plebz: the home screen's brand rows (Plebz 2.x's `BrandRowsService`): per streaming service, the titles of the
 * viewer's own libraries that name it as their network or studio. Two steps per library: which of its studios and
 * networks stand for which brand ([tags], kept for [TAG_LIFETIME]), then per brand a handful of its titles in the
 * server's random order ([page]). The servers filter, so a brand costs one request per library and field that has it.
 */
class PlebzBrandRows(
    /** Every studio and network [MediaLibrary] lists; throws when it could not be read (tried again next pass). */
    private val tags: suspend (MediaLibrary) -> List<PlebzBrandTag>,
    /** A page of a library's titles whose [field] is any of the ids, at random or by title. */
    private val page: suspend (library: MediaLibrary, field: String, ids: List<String>, offset: Int, limit: Int, random: Boolean) -> LibraryPage<MediaItem>,
    private val now: () -> Instant = { Clock.System.now() },
) {
    private class Filter(val field: String, val ids: List<String>)

    private class Cached(val at: Instant, val filters: Map<PlebzStreamingBrand, List<Filter>>)

    private val cache = HashMap<String, Cached>()
    private val permits = Semaphore(CONCURRENCY)

    /** The rows for [brands], in that order; a brand with nothing on any server is left out. */
    suspend fun rows(libraries: List<MediaLibrary>, brands: List<PlebzStreamingBrand>): List<PlebzBrandRow> = coroutineScope {
        val eligible = libraries.filter(::holdsVideo).take(MAX_LIBRARIES)
        if (eligible.isEmpty() || brands.isEmpty()) return@coroutineScope emptyList()
        val filters = eligible.map { library -> async { filtersFor(library) } }.awaitAll()
        class Request(val brand: PlebzStreamingBrand, val library: MediaLibrary, val filter: Filter)
        val requests = brands.flatMap { brand ->
            eligible.indices.flatMap { index -> filters[index][brand].orEmpty().map { Request(brand, eligible[index], it) } }
        }
        val samples = requests.map { request -> async { safePage(request.library, request.filter, 0, SAMPLE_SIZE, random = true) } }.awaitAll()
        val rows = brands.mapNotNull { brand ->
            val pages = requests.indices.filter { requests[it].brand == brand }.map { samples[it] }
            val merged = merged(pages.map { it.items })
            if (merged.isEmpty()) return@mapNotNull null
            val more = merged.size > ROW_LIMIT || pages.any { it.totalCount > it.items.size }
            PlebzBrandRow(brand, merged.take(ROW_LIMIT), more)
        }
        Log.d(TAG) { "Brand rows: ${eligible.size} libraries, ${requests.size} requests → ${rows.joinToString(" ") { "${it.brand.shortcut}=${it.items.size}" }.ifEmpty { "nothing" }}" }
        rows
    }

    /** Everything [brand] has across [libraries], by title: what "Alle" opens. */
    suspend fun all(brand: PlebzStreamingBrand, libraries: List<MediaLibrary>): List<MediaItem> = coroutineScope {
        val eligible = libraries.filter(::holdsVideo).take(MAX_LIBRARIES)
        val filters = eligible.map { library -> async { filtersFor(library) } }.awaitAll()
        val lists = eligible.indices.flatMap { index ->
            filters[index][brand].orEmpty().map { filter -> async { everything(eligible[index], filter) } }
        }.awaitAll()
        merged(lists).sortedBy { it.title.orEmpty().lowercase() }
    }

    private suspend fun filtersFor(library: MediaLibrary): Map<PlebzStreamingBrand, List<Filter>> {
        cache[library.globalKey]?.takeIf { now() - it.at < TAG_LIFETIME }?.let { return it.filters }
        val listed = try {
            permits.withPermit { tags(library) }
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.d(TAG, e) { "Brand rows: no studio listing in ${library.title}" }
            return emptyMap()
        }
        val found = LinkedHashMap<PlebzStreamingBrand, MutableMap<String, MutableList<String>>>()
        for (tag in listed) {
            val brand = PlebzStreamingBrand.matching(tag.name) ?: continue
            found.getOrPut(brand) { LinkedHashMap() }.getOrPut(tag.field) { mutableListOf() } += tag.id
        }
        val filters = found.mapValues { (_, byField) -> byField.map { (field, ids) -> Filter(field, ids) } }
        cache[library.globalKey] = Cached(now(), filters)
        return filters
    }

    private suspend fun safePage(library: MediaLibrary, filter: Filter, offset: Int, limit: Int, random: Boolean): LibraryPage<MediaItem> = try {
        permits.withPermit { page(library, filter.field, filter.ids, offset, limit, random) }
    } catch (e: Throwable) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        Log.d(TAG, e) { "Brand rows: ${filter.field} query failed in ${library.title}" }
        LibraryPage(emptyList(), 0, offset)
    }

    private suspend fun everything(library: MediaLibrary, filter: Filter): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        while (items.size < ALL_LIMIT) {
            val next = safePage(library, filter, items.size, ALL_PAGE_SIZE, random = false)
            items += next.items
            if (next.items.size < ALL_PAGE_SIZE || items.size >= next.totalCount) break
        }
        return items
    }

    companion object {
        private const val TAG = "BrandRows"

        /** Titles a row shows. */
        const val ROW_LIMIT = 20

        /** Titles asked of each library per brand: the row's worth, plus room for another server's copies. */
        const val SAMPLE_SIZE = 30

        /** Libraries consulted at most: the rows are a courtesy pass after the page is up. */
        const val MAX_LIBRARIES = 12

        /** Requests in flight at once: a weak TV box shares its connection with the page's artwork. */
        const val CONCURRENCY = 4

        const val ALL_PAGE_SIZE = 100
        const val ALL_LIMIT = 1000

        /** A library's studio listing is read again after this long. */
        val TAG_LIFETIME = 6.hours

        /** Films and series; a Jellyfin library of mixed content has no kind and is asked for both. */
        fun holdsVideo(library: MediaLibrary): Boolean =
            library.kind == MediaKind.MOVIE || library.kind == MediaKind.SHOW || library.kind == MediaKind.UNKNOWN

        /** One title per copy key, the best copy, read across [lists] in turn so one big library does not fill a row. */
        fun merged(lists: List<List<MediaItem>>): List<MediaItem> {
            val order = mutableListOf<String>()
            val copies = HashMap<String, MutableList<MediaItem>>()
            val longest = lists.maxOfOrNull { it.size } ?: 0
            for (round in 0 until longest) {
                for (items in lists) {
                    val item = items.getOrNull(round) ?: continue
                    if (!item.isTitle) continue
                    val key = PlebzRecommendations.copyKeyOf(item)
                    val known = copies[key]
                    if (known == null) {
                        order += key
                        copies[key] = mutableListOf(item)
                    } else if (known.none { it.globalKey == item.globalKey }) {
                        known += item
                    }
                }
            }
            return order.map { key -> copies.getValue(key).sortedWith(PlebzCopyOrder).first() }
        }
    }
}
