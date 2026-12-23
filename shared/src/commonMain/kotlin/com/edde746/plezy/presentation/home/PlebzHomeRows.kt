package com.edde746.plezy.presentation.home

import com.edde746.plezy.log.Log
import com.edde746.plezy.format.localToday
import com.edde746.plezy.model.BackendKind
import com.edde746.plezy.model.CalendarDate
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaLibrary
import com.edde746.plezy.settings.BrandRowsPosition
import com.edde746.plezy.settings.RecommendationsSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Plebz: the home screen's own rows as last read: recommendations, friends' titles, the season's row, brand rows and where those stand. */
data class PlebzHomeExtras(
    val recommendations: List<MediaItem> = emptyList(),
    val friends: List<PlebzFriendTitle> = emptyList(),
    val brands: List<PlebzBrandRow> = emptyList(),
    val season: PlebzSeasonPick? = null,
    val position: BrandRowsPosition = BrandRowsPosition.AFTER_RECOMMENDATIONS,
)

/** Plebz: the switches and arrangement of the home screen's own rows. */
data class PlebzHomeRowSettings(
    val recommendations: Flow<Boolean>,
    val source: Flow<RecommendationsSource>,
    val brands: Flow<Boolean>,
    val brandLayout: Flow<String>,
    val position: Flow<BrandRowsPosition>,
    val friends: Flow<Boolean>,
    val season: Flow<Boolean> = flowOf(false),
)

/**
 * Plebz: loads the home screen's own rows (Plebz 2.x's discover provider passes) while their switches are on and the
 * app shows ([visible]). The recommendations read again when the libraries or Continue Watching ([underWay]) change and
 * every [PlebzRecommendations.ROTATION_PERIOD]; the brand rows when the libraries or their arrangement change; the
 * friends' titles every [FRIENDS_RELOAD] while there is a Plex account ([friendsFeed]); the season's row when the day,
 * the libraries or Continue Watching change. A switch turned off empties its
 * row at once. A failure is silence: the row stays as it was.
 *
 * What the viewer said about the recommendations ([moreLikeThis], [lessLikeThis]) is the active profile's
 * ([loadFeedback], [saveFeedback]; [feedbackScope] names the profile, its change reads the row again) and counts from
 * the next reading on, as in Plebz 2.x: "Mehr davon" leaves the row as it is, "Weniger davon" takes the title off at
 * once, [resetFeedback] forgets both and reads the row again.
 */
@OptIn(FlowPreview::class)
class PlebzHomeRows(
    libraries: Flow<List<MediaLibrary>>,
    underWay: Flow<List<MediaItem>>,
    settings: PlebzHomeRowSettings,
    visible: Flow<Boolean>,
    private val recommendations: PlebzRecommendations,
    val brandRows: PlebzBrandRows,
    friendsFeed: Flow<PlebzFriendsFeed?>,
    scope: CoroutineScope,
    private val now: () -> Instant = { Clock.System.now() },
    private val loadFeedback: suspend () -> PlebzRecommendationFeedback = { PlebzRecommendationFeedback() },
    private val saveFeedback: suspend (PlebzRecommendationFeedback) -> Unit = {},
    feedbackScope: Flow<String?> = flowOf(null),
    private val seasonRow: PlebzSeasonRow? = null,
    private val today: () -> CalendarDate = { localToday() },
) {
    private val mutableExtras = MutableStateFlow(PlebzHomeExtras())

    /** Bumped by [resetFeedback]: the row reads again at once. */
    private val reload = MutableStateFlow(0)

    /** One feedback write at a time: two quick picks must not lose one. */
    private val feedbackLock = Mutex()
    val extras: StateFlow<PlebzHomeExtras> = mutableExtras.asStateFlow()

    /** The libraries the brand rows were last read from ("Alle" reads them again). */
    var brandLibraries: List<MediaLibrary> = emptyList()
        private set

    private val libraryList = libraries.distinctUntilChanged { a, b -> a.map { it.globalKey } == b.map { it.globalKey } }

    init {
        scope.launch { settings.position.distinctUntilChanged().collect { position -> mutableExtras.update { it.copy(position = position) } } }

        val rotation = flow {
            while (true) {
                val at = now()
                emit(PlebzRecommendations.rotationAt(at))
                val next = (PlebzRecommendations.rotationAt(at) + 1) * PlebzRecommendations.ROTATION_PERIOD.inWholeMilliseconds
                delay((next - at.toEpochMilliseconds()).coerceAtLeast(1_000))
            }
        }.distinctUntilChanged()
        val underWayKeys = underWay.distinctUntilChanged { a, b -> a.map { it.globalKey } == b.map { it.globalKey } }
        scope.launch {
            val passes = combine(settings.recommendations.distinctUntilChanged(), settings.source.distinctUntilChanged(), libraryList, underWayKeys, rotation) { on, source, libs, deck, turn ->
                RecommendationPass(on, source, libs, deck, turn)
            }
            // Plebz: a reset or another profile reads the row again; the feedback itself is read per pass, so a pick
            // counts from the next reading on.
            combine(passes, reload, feedbackScope.distinctUntilChanged()) { pass, _, _ -> pass }.debounce(1.seconds).collectLatest { pass ->
                if (!pass.on) {
                    mutableExtras.update { it.copy(recommendations = emptyList()) }
                    return@collectLatest
                }
                val at = now()
                val feedback = guarded("recommendation feedback") { loadFeedback() } ?: PlebzRecommendationFeedback()
                val items = guarded("recommendations") {
                    recommendations.recommend(
                        libraries = pass.libraries.filter { it.backend in pass.source.backends },
                        // Whatever is one row above does not belong one row below, nor its copies; what is under way
                        // is what the viewer is into.
                        excludeKeys = pass.underWay.mapTo(HashSet()) { it.globalKey },
                        excludeItems = pass.underWay,
                        underWay = pass.underWay,
                        liked = feedback.likedItems(),
                        disliked = feedback.dislikedKeys(at),
                        heldBack = feedback.heldBackKeys(at),
                        rotation = pass.rotation,
                    )
                } ?: return@collectLatest
                mutableExtras.update { it.copy(recommendations = items) }
            }
        }

        scope.launch {
            combine(settings.brands.distinctUntilChanged(), settings.brandLayout.distinctUntilChanged(), libraryList) { on, layout, libs -> Triple(on, layout, libs) }
                .debounce(1.seconds)
                .collectLatest { (on, layout, libs) ->
                    if (!on) {
                        mutableExtras.update { it.copy(brands = emptyList()) }
                        return@collectLatest
                    }
                    brandLibraries = libs
                    val rows = guarded("brand rows") { brandRows.rows(libs, PlebzBrandLayout.decode(layout).visible) } ?: return@collectLatest
                    mutableExtras.update { it.copy(brands = rows) }
                }
        }

        if (seasonRow != null) {
            // Looked at again every so often rather than slept until midnight: a box in standby sleeps through it.
            val day = flow {
                while (true) {
                    emit(today())
                    delay(DAY_CHECK)
                }
            }.distinctUntilChanged()
            scope.launch {
                combine(settings.season.distinctUntilChanged(), libraryList, underWayKeys, day) { on, libs, deck, date -> SeasonPass(PlebzSeason.on(date).takeIf { on }, libs, deck, date) }
                    // After the page's own rows: this one asks title by title.
                    .debounce(SEASON_REST)
                    .collectLatest { pass ->
                        if (pass.season == null) {
                            mutableExtras.update { it.copy(season = null) }
                            return@collectLatest
                        }
                        val picked = guarded("the season's row") {
                            seasonRow.pick(pass.season, pass.date, pass.libraries, pass.underWay) { first ->
                                // Only a row that isn't there yet: one that is keeps its titles until the new ones are complete.
                                mutableExtras.update { if (it.season?.season == first.season && it.season.items.isNotEmpty()) it else it.copy(season = first) }
                            }
                        } ?: return@collectLatest
                        mutableExtras.update { it.copy(season = picked) }
                        delay(LEARN_REST)
                        guarded("the season's titles") { seasonRow.learn(pass.season, pass.date, pass.libraries) }
                    }
            }
        }

        scope.launch {
            combine(settings.friends.distinctUntilChanged(), friendsFeed.distinctUntilChanged(), visible.distinctUntilChanged()) { on, feed, shown -> Triple(on, feed, shown) }
                .collectLatest { (on, feed, shown) ->
                    if (!on || feed == null) {
                        mutableExtras.update { it.copy(friends = emptyList()) }
                        return@collectLatest
                    }
                    if (!shown) return@collectLatest
                    while (true) {
                        guarded("friends") { feed.titles() }?.let { titles -> mutableExtras.update { it.copy(friends = titles) } }
                        delay(FRIENDS_RELOAD)
                    }
                }
        }
    }

    /** "Mehr davon": [item] seeds the next reading, and what is like it counts double; the row stays as it is. */
    suspend fun moreLikeThis(item: MediaItem) {
        feedbackLock.withLock { saveFeedback(loadFeedback().liking(item, now())) }
    }

    /**
     * "Weniger davon": [item] leaves the row at once and stays out of it for
     * [PlebzRecommendationFeedback.DISLIKE_LIFETIME]; what its server calls like it is held back.
     */
    suspend fun lessLikeThis(item: MediaItem) {
        val key = PlebzRecommendations.copyKeyOf(item)
        mutableExtras.update { extras -> extras.copy(recommendations = extras.recommendations.filterNot { PlebzRecommendations.copyKeyOf(it) == key }) }
        val related = recommendations.relatedKeys(item)
        feedbackLock.withLock { saveFeedback(loadFeedback().disliking(item, related, now())) }
    }

    /** The recommendations' menu entries, as Home's store offers them. */
    val feedbackActions: PlebzRecommendationFeedbackActions = object : PlebzRecommendationFeedbackActions {
        override suspend fun more(item: MediaItem) = moreLikeThis(item)

        override suspend fun less(item: MediaItem) = lessLikeThis(item)
    }

    /** "Empfehlungen zurücksetzen": forgets every "Mehr davon" and "Weniger davon" and reads the row again. */
    suspend fun resetFeedback() {
        feedbackLock.withLock { saveFeedback(PlebzRecommendationFeedback()) }
        reload.update { it + 1 }
    }

    private class RecommendationPass(val on: Boolean, val source: RecommendationsSource, val libraries: List<MediaLibrary>, val underWay: List<MediaItem>, val rotation: Long)

    private class SeasonPass(val season: PlebzSeason?, val libraries: List<MediaLibrary>, val underWay: List<MediaItem>, val date: CalendarDate)

    private suspend fun <T> guarded(what: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: Throwable) {
        if (e is CancellationException) throw e
        Log.d(TAG, e) { "Home rows: $what failed" }
        null
    }

    companion object {
        private const val TAG = "HomeRows"

        /** How long the friends' titles hold before they are read again. */
        val FRIENDS_RELOAD = 10.minutes

        /** How often the season's row looks whether a new day has begun. */
        val DAY_CHECK = 10.minutes

        /** How long the libraries rest before the season's row asks them. */
        val SEASON_REST = 3.seconds

        /** How long after the row the rest of the season's titles are asked for. */
        val LEARN_REST = 20.seconds

        const val RECOMMENDATIONS_ID = "plebz:recommendations"
        const val FRIENDS_ID = "plebz:friends"
        const val SEASON_ID = "plebz:season"
        const val BRAND_PREFIX = "plebz:brand:"

        /** The brand a brand row's id stands for, or null for any other row. */
        fun brandOf(hubId: String): PlebzStreamingBrand? =
            hubId.takeIf { it.startsWith(BRAND_PREFIX) }?.let { PlebzStreamingBrand.fromShortcut(it.removePrefix(BRAND_PREFIX)) }
    }
}

/** The backends a recommendation source draws on. */
val RecommendationsSource.backends: Set<BackendKind>
    get() = when (this) {
        RecommendationsSource.ALL -> BackendKind.entries.toSet()
        RecommendationsSource.PLEX -> setOf(BackendKind.PLEX)
        RecommendationsSource.JELLYFIN -> setOf(BackendKind.JELLYFIN)
        RecommendationsSource.EMBY -> setOf(BackendKind.EMBY)
    }

/**
 * Plebz: the home screen's rows in order: Plebz's own rows ([extras], already as rows: recommendations, friends, the
 * season's, then the brand rows) placed among the servers' [hubs] as [PlebzHomeExtras.position] says.
 */
fun <H> plebzHomeOrder(position: BrandRowsPosition, recommendations: H?, friends: H?, brands: List<H>, hubs: List<H>, season: H? = null): List<H> {
    val own = listOfNotNull(recommendations, friends, season)
    return when (position) {
        BrandRowsPosition.TOP -> brands + own + hubs
        BrandRowsPosition.AFTER_RECOMMENDATIONS -> own + brands + hubs
        BrandRowsPosition.BOTTOM -> own + hubs + brands
    }
}
