package com.edde746.plezy.presentation.detail

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.catalog.plex.CatalogPersonCredit
import com.edde746.plezy.catalog.plex.PlexCatalogPerson
import com.edde746.plezy.catalog.plex.PlexCatalogSource
import com.edde746.plezy.format.DateLength
import com.edde746.plezy.format.formatDate
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.ServerId
import com.edde746.plezy.presentation.browse.CardOptions
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.browse.toCardUi
import com.edde746.plezy.presentation.explore.toCatalogCard
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.presentation.search.itemRoute
import com.edde746.plezy.servers.childScope
import com.edde746.plezy.strings.T
import com.edde746.plezy.strings.isolate
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/*
 * Plebz: the Plex person page (Route.PlexPerson), Plebz 2.x's person stage: who someone is (Plex Discover's record)
 * and everything they made, the titles in the user's libraries first, then the rest of their Discover filmography.
 */

/** The kinds a person's titles are filtered by; [APPEARANCES] holds guest appearances, which the others leave out. */
enum class PersonTitleTab { ALL, MOVIES, SHOWS, APPEARANCES }

/** Whether a person's titles are in the user's libraries. */
enum class PersonAvailability { ALL, AVAILABLE, MISSING }

/**
 * One title on the person page: [id] its card's id, [role] the part or job, [owned] the library copy when the user has
 * it (else [catalog], the title as Explore opens it).
 */
data class PersonTitleUi(
    val id: String,
    val kind: MediaKind,
    val appearance: Boolean,
    val role: String?,
    val owned: MediaCardUi? = null,
    val catalog: MediaItem? = null,
) {
    /** In [tab]: everything under All, an appearance under Appearances, anything else under its kind. */
    fun inTab(tab: PersonTitleTab): Boolean = when (tab) {
        PersonTitleTab.ALL -> true
        PersonTitleTab.MOVIES -> !appearance && kind == MediaKind.MOVIE
        PersonTitleTab.SHOWS -> !appearance && kind == MediaKind.SHOW
        PersonTitleTab.APPEARANCES -> appearance
    }

    /** The poster card, its second line the role (else what the card says there). */
    fun card(posterPx: Int, now: kotlin.time.Instant): MediaCardUi? {
        val card = owned ?: catalog?.toCatalogCard(now, posterPx, 0) ?: return null
        return card.copy(caption = role ?: card.caption)
    }
}

/**
 * The Plex person page.
 *
 * @param departments what they work as ("Schauspiel · Produktion").
 * @param lifeLine born on and where, died ("* 30. Januar 1956 in Holyoke"), for the compact header.
 * @param roleLine the part they play in the title they were opened from ("als Aunt Lydia in „The Testaments“").
 * @param facts the fact card: born, died, birthplace, known for, titles on Plex, titles in the libraries.
 * @param owned their titles in the user's libraries, one per title, newest first.
 * @param others the rest of their Discover filmography, newest first, appearances last.
 */
data class PlexPersonUiState(
    val name: String,
    val image: Artwork?,
    val departments: String?,
    val lifeLine: String?,
    val roleLine: String?,
    val biography: String?,
    val facts: List<InfoRowUi>,
    val owned: List<PersonTitleUi>,
    val others: List<PersonTitleUi>,
    val load: SectionLoad,
    val error: String?,
    val settled: Boolean,
) {
    fun owned(tab: PersonTitleTab, availability: PersonAvailability): List<PersonTitleUi> =
        if (availability == PersonAvailability.MISSING) emptyList() else owned.filter { it.inTab(tab) }

    fun others(tab: PersonTitleTab, availability: PersonAvailability): List<PersonTitleUi> =
        if (availability == PersonAvailability.AVAILABLE) emptyList() else others.filter { it.inTab(tab) }

    fun count(tab: PersonTitleTab, availability: PersonAvailability): Int = owned(tab, availability).size + others(tab, availability).size

    /** The kinds worth offering: All always, the others where the person has a title of them. */
    val tabs: List<PersonTitleTab>
        get() = PersonTitleTab.entries.filter { it == PersonTitleTab.ALL || count(it, PersonAvailability.ALL) > 0 }

    /** The availability filter only where there is something on both sides. */
    val offersAvailability: Boolean get() = owned.isNotEmpty() && others.isNotEmpty()
}

/**
 * Loads a person's Plex page: their Discover record and filmography ([plexSource]; the person found by name when the
 * route carries no id) beside their titles on the user's servers ([findOwned]), and keeps it. A server title opens its
 * detail, any other its Explore detail ([routeFor]). Call everything on the main thread; [close] ends it.
 */
class PlexPersonStore(
    private val route: Route.PlexPerson,
    private val plexSource: () -> PlexCatalogSource?,
    private val findOwned: suspend (name: String) -> List<MediaItem>,
    private val clientFor: (ServerId) -> MediaBackend?,
    private val cardOptions: () -> CardOptions,
    parentScope: CoroutineScope,
) {
    private val scope = parentScope.childScope()
    private var person: PlexCatalogPerson? = null
    private var owned: List<Pair<MediaItem, CatalogPersonCredit?>> = emptyList()
    private var others: List<CatalogPersonCredit> = emptyList()
    private var load = SectionLoad.LOADING
    private var error: String? = null
    private var settled = false
    private var job: Job? = null
    private val mutableState = MutableStateFlow(state())

    val state: StateFlow<PlexPersonUiState> = mutableState.asStateFlow()

    init {
        fetch()
    }

    /** Loads the page again after it failed. */
    fun retry() {
        if (load == SectionLoad.ERROR) fetch()
    }

    /** Where the card [cardId] goes: a library title its detail, any other its Explore detail. */
    fun routeFor(cardId: String): Route? {
        owned.firstOrNull { it.first.globalKey == cardId }?.first?.let { item ->
            val server = item.serverId ?: return null
            return itemRoute(item, ServerId(server))
        }
        return others.firstOrNull { it.item.toMediaItem().id == cardId }?.let { Route.CatalogDetail(it.item) }
    }

    fun close() = scope.cancel()

    private fun fetch() {
        if (job?.isActive == true) return
        load = SectionLoad.LOADING
        error = null
        publish()
        job = scope.launch {
            var discoverFailed = false
            val ownedLoad = async {
                try {
                    findOwned(route.name)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, e) { "Library titles failed" }
                    emptyList()
                }
            }
            var credits = emptyList<CatalogPersonCredit>()
            val source = plexSource()
            if (source != null) {
                try {
                    val id = route.discoverId ?: source.findPersonId(route.name)
                    if (id != null) {
                        coroutineScope {
                            val record = async {
                                try {
                                    source.fetchPerson(id)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Log.w(TAG, e) { "Discover record failed" }
                                    null
                                }
                            }
                            credits = source.fetchPersonCredits(id)
                            person = record.await()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, e) { "Discover filmography failed" }
                    discoverFailed = true
                }
            }
            val split = splitPersonTitles(ownedLoad.await(), credits)
            owned = split.owned
            others = split.others
            load = when {
                owned.isEmpty() && others.isEmpty() && discoverFailed -> SectionLoad.ERROR
                owned.isEmpty() && others.isEmpty() -> SectionLoad.EMPTY
                else -> SectionLoad.CONTENT
            }
            if (load == SectionLoad.ERROR) error = T.errors.unableToLoad(isolate(route.name))
            settled = true
            publish()
        }
    }

    private fun publish() {
        mutableState.value = state()
    }

    private fun state(): PlexPersonUiState {
        val person = person
        val details = person?.details
        val options = cardOptions()
        val ownedUi = owned.map { (item, credit) ->
            val client = item.serverId?.let { clientFor(ServerId(it)) }
            PersonTitleUi(
                id = item.globalKey,
                kind = item.kind,
                appearance = credit?.isAppearance == true,
                role = credit?.role,
                owned = item.toCardUi(client, options),
            )
        }
        val othersUi = others.map { credit ->
            val standIn = credit.item.toMediaItem()
            PersonTitleUi(standIn.id, credit.item.kind, credit.isAppearance, credit.role, catalog = standIn)
        }
        val onPlex = others.size + owned.count { it.second != null }
        val facts = buildList {
            // As Plebz 2.x's fact card: the dates alone, without an age.
            details?.birthDate?.let { add(InfoRowUi(T.discover.person.born, formatDate(it.toString(), DateLength.LONG))) }
            details?.deathDate?.let { add(InfoRowUi(T.discover.person.died, formatDate(it.toString(), DateLength.LONG))) }
            details?.birthPlace?.takeIf { it.isNotBlank() }?.let { add(InfoRowUi(T.discover.person.birthplace, it)) }
            person?.knownFor?.let { add(InfoRowUi(T.discover.person.knownFor, departmentLabel(it) ?: it)) }
            if (onPlex > 0) add(InfoRowUi(T.discover.person.titlesOnPlex, onPlex.toString()))
            if (owned.isNotEmpty()) add(InfoRowUi(T.discover.person.inLibraries, T.discover.titleCount(owned.size, owned.size.toString())))
        }
        return PlexPersonUiState(
            name = person?.name ?: route.name,
            image = Artwork.fixed(person?.thumbUrl ?: route.imageUrl),
            departments = person?.departments?.mapNotNull(::departmentLabel)?.distinct()?.takeIf { it.isNotEmpty() }?.joinToString("  ·  "),
            lifeLine = details?.let(::lifeLine),
            roleLine = roleLine(route.characterName, route.sourceTitle),
            biography = details?.biography?.takeIf { it.isNotBlank() },
            facts = facts,
            owned = ownedUi,
            others = othersUi,
            load = load,
            error = error,
            settled = settled,
        )
    }

    private companion object {
        const val TAG = "PlexPerson"
    }
}

/**
 * [owned], the person's titles on the user's servers, and [credits], their Discover filmography, as the page's two
 * sections: the library titles, one per title however many servers hold it, newest first, each with the credit it
 * answers for; and the credits none of them answers for, newest first, guest appearances after the work proper. A
 * Plex copy names its Discover entry in its guid and is matched by id; other copies by kind, title (or original title)
 * and a year that may be one out.
 */
internal fun splitPersonTitles(
    owned: List<MediaItem>,
    credits: List<CatalogPersonCredit>,
): PersonTitleSplit {
    fun creditFor(copy: MediaItem): CatalogPersonCredit? {
        val guid = copy.guid
        if (guid != null && guid.startsWith("plex://")) {
            val tail = guid.substringAfterLast('/')
            credits.firstOrNull { it.item.ids.plex == tail }?.let { return it }
        }
        val titles = setOf(titleKey(copy.title), titleKey(copy.originalTitle)) - ""
        return credits.firstOrNull { credit ->
            credit.item.kind == copy.kind && titleKey(credit.item.title) in titles && yearsAgree(credit.item.year, copy.year)
        }
    }

    val matched = HashSet<String>()
    val seen = HashSet<String>()
    val ownedTitles = ArrayList<Pair<MediaItem, CatalogPersonCredit?>>()
    for (copy in owned) {
        if (copy.kind != MediaKind.MOVIE && copy.kind != MediaKind.SHOW) continue
        val credit = creditFor(copy)
        if (credit != null) matched += credit.item.identityKey
        val key = credit?.item?.identityKey ?: "${copy.kind.id}|${titleKey(copy.title)}|${copy.year ?: 0}"
        if (seen.add(key)) ownedTitles += copy to credit
    }
    val rest = credits.filter { it.item.identityKey !in matched }
    return PersonTitleSplit(
        owned = ownedTitles.sortedByDescending { it.first.year ?: 0 },
        others = rest.filter { !it.isAppearance }.sortedByDescending { it.item.year ?: 0 } +
            rest.filter { it.isAppearance }.sortedByDescending { it.item.year ?: 0 },
    )
}

/** [splitPersonTitles]' answer. */
internal data class PersonTitleSplit(
    val owned: List<Pair<MediaItem, CatalogPersonCredit?>>,
    val others: List<CatalogPersonCredit>,
)

private val NON_WORD = Regex("[^\\p{L}\\p{N}]")

private fun titleKey(title: String?): String = title.orEmpty().lowercase().replace(NON_WORD, "")

/** Release and library years disagree across new-year boundaries; a missing year says nothing against the match. */
private fun yearsAgree(a: Int?, b: Int?): Boolean = a == null || b == null || kotlin.math.abs(a - b) <= 1

/** Discover's department or credit type in words; null for one the page doesn't name. */
internal fun departmentLabel(department: String): String? = when (department.lowercase()) {
    "actor", "acting" -> T.discover.person.acting
    "director", "directing" -> T.discover.person.directing
    "producer", "production" -> T.discover.person.production
    "writer", "writing" -> T.discover.person.writing
    else -> null
}

private fun lifeLine(details: com.edde746.plezy.model.MediaPersonDetails): String? {
    val born = details.birthDate?.let { formatDate(it.toString(), DateLength.LONG) }
    val place = details.birthPlace?.takeIf { it.isNotBlank() }
    val parts = listOfNotNull(
        when {
            born != null && place != null -> T.discover.person.bornIn(born, place)
            born != null -> T.discover.person.bornOn(born)
            place != null -> "* $place"
            else -> null
        },
        details.deathDate?.let { "† ${formatDate(it.toString(), DateLength.LONG)}" },
    )
    return parts.takeIf { it.isNotEmpty() }?.joinToString("   ")
}

internal fun roleLine(role: String?, title: String?): String? {
    val part = role?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val source = title?.trim()?.takeIf { it.isNotEmpty() }
    return if (source == null) T.discover.person.asRole(part) else T.discover.person.asRoleIn(part, source)
}

