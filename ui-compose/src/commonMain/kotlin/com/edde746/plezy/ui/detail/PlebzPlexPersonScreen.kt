package com.edde746.plezy.ui.detail

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.browse.PlaceholderKind
import com.edde746.plezy.presentation.detail.InfoRowUi
import com.edde746.plezy.presentation.detail.PagedGridUi
import com.edde746.plezy.presentation.detail.PersonAvailability
import com.edde746.plezy.presentation.detail.PersonTitleTab
import com.edde746.plezy.presentation.detail.PersonTitleUi
import com.edde746.plezy.presentation.detail.PlexPersonUiState
import com.edde746.plezy.presentation.detail.SectionLoad
import com.edde746.plezy.presentation.layout.CardShape
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.presentation.navigation.TopLevelDestination
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ArtworkPlaceholder
import com.edde746.plezy.ui.components.EmptyState
import com.edde746.plezy.ui.components.ErrorState
import com.edde746.plezy.ui.components.LoadingState
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.components.PosterCard
import com.edde746.plezy.ui.components.TextSheet
import com.edde746.plezy.ui.components.rowCardWidth
import com.edde746.plezy.ui.icons.PlebzGlyphs
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.image.effectMillis
import com.edde746.plezy.ui.navigation.PlebzHidePlace
import com.edde746.plezy.ui.navigation.LocalPlebzPlaces
import androidx.compose.ui.focus.FocusEnterExitScope
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import com.edde746.plezy.ui.adaptive.plebzTvArrangement
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalAppearance
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.PlezyColors
import dev.edde746.focus.RestoreFocus
import dev.edde746.focus.overlayOpener
import dev.edde746.focus.rememberFocus
import dev.edde746.focus.rememberFocusMemory
import kotlin.time.Clock

/*
 * Plebz: the Plex person page (Route.PlexPerson), Plebz 2.x's person stage in the Clean Material 3 look. On TV: the
 * stage (round portrait, name, departments, the part they play here, three lines of biography; the fact card and the
 * Biography button at the right), the kind filters (All · Movies · Shows · Appearances) beside the availability filters
 * (Everything · Available · Not available), then six posters a row, "In your libraries" before "More titles on Plex",
 * the role under each. Entering the posters shrinks the stage to one line; Up to the filters brings it back. Elsewhere
 * the library person page's header over the same titles.
 */

/** What the Plex person page asks of its store and the app. */
class PlexPersonIntents(
    val back: () -> Unit,
    val retry: () -> Unit,
    val open: (MediaCardUi) -> Unit,
    val goHome: () -> Unit,
)

/** A person's Plex page ([route]) over [app]'s store. */
@Composable
fun PlexPersonScreen(app: AppSession, route: Route.PlexPerson, modifier: Modifier = Modifier) {
    val store = remember(app, route) { app.plexPerson(route) } ?: return
    val state by store.state.collectAsState()
    val intents = remember(store) {
        PlexPersonIntents(
            back = { app.navigator.back() },
            retry = store::retry,
            open = { card -> store.routeFor(card.id)?.let(app.navigator::navigate) },
            goHome = { app.navigator.select(TopLevelDestination.HOME) },
        )
    }
    if (LocalAppearance.current.tv && plebzTvArrangement) {
        PlebzPlexPersonTvPage(state, intents, modifier)
    } else {
        PlexPersonPhonePage(state, intents, modifier)
    }
}

/** Phones and tablets: the library person page's header over every title, the library ones first. */
@Composable
private fun PlexPersonPhonePage(state: PlexPersonUiState, intents: PlexPersonIntents, modifier: Modifier) {
    val memory = rememberFocusMemory()
    val gridState = rememberLazyGridState()
    val posterPx = with(LocalDensity.current) { rowCardWidth(CardShape.POSTER).roundToPx() }
    val grid = remember(state, posterPx) {
        val now = Clock.System.now()
        val cards = (state.owned + state.others).mapNotNull { it.card(posterPx, now) }
        PagedGridUi(state.load, state.error, cards, cards.size)
    }
    val subtitle = listOfNotNull(state.roleLine, state.departments).joinToString("  ·  ").takeIf { it.isNotEmpty() }
    val count = state.owned.size + state.others.size
    PagedGridScreen(
        state.name,
        grid,
        state.settled,
        CardShape.POSTER,
        T.discover.person.noTitles,
        memory,
        gridState,
        onBack = intents.back,
        onEnsureLoaded = {},
        onRetry = intents.retry,
        onOpen = intents.open,
        modifier = modifier.layoutProbe("plexPerson", reportsFocus = false),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
            PersonHeader(
                state.name,
                state.image,
                subtitle,
                if (state.settled) T.discover.titleCount(count, count.toString()) else null,
                state.facts,
                state.biography,
                memory,
            )
        }
    }
    RestoreFocus(memory, ready = grid.items.isNotEmpty(), fallback = firstCardKey(grid))
}

@Composable
internal fun PlebzPlexPersonTvPage(state: PlexPersonUiState, intents: PlexPersonIntents, modifier: Modifier) {
    val colors = LocalPlezyColors.current
    val memory = rememberFocusMemory()
    val requesters = remember(memory) { mutableMapOf<String, FocusRequester>() }
    val requesterFor: (String) -> FocusRequester = remember(requesters) { { key -> requesters.getOrPut(key) { FocusRequester() } } }

    var tab by rememberSaveable { mutableStateOf(PersonTitleTab.ALL) }
    var availability by rememberSaveable { mutableStateOf(PersonAvailability.ALL) }
    var gridFocused by remember { mutableStateOf(false) }
    var bioSheetOpen by rememberSaveable { mutableStateOf(false) }
    val gridState = rememberLazyGridState()

    val posterPx = with(LocalDensity.current) { POSTER_WIDTH.roundToPx() }
    val now = remember(state) { Clock.System.now() }
    val owned = remember(state, tab, availability, posterPx) { state.owned(tab, availability).cards(posterPx, now) }
    val others = remember(state, tab, availability, posterPx) { state.others(tab, availability).cards(posterPx, now) }
    val hasBio = !state.biography.isNullOrBlank()
    val hasCards = owned.isNotEmpty() || others.isNotEmpty()
    val raised = gridFocused && hasCards
    val firstCardKey = (owned.firstOrNull() ?: others.firstOrNull())?.let { cardKey(it.id) }
    val tabs = state.tabs
    val availabilities = if (state.offersAvailability) PersonAvailability.entries else emptyList()

    LaunchedEffect(raised) {
        if (!raised && gridState.firstVisibleItemIndex > 0) gridState.animateScrollToItem(0)
    }

    PlebzHidePlace(true)
    // Plebz: Left off the stage's start (biography, filters) opens the navigation island, as off the detail pages'
    // action row; the grid below stays, as their sections do.
    val backward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) FocusDirection.Left else FocusDirection.Right
    val openNavigation = LocalPlebzPlaces.current?.openNavigation
    fun FocusEnterExitScope.toNavigation() {
        cancelFocusChange()
        openNavigation?.invoke()
    }
    Box(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .testTag("plebz.plexPerson")
            .layoutProbe("plexPerson", reportsFocus = false),
    ) {
        if (!state.settled) {
            Column(Modifier.fillMaxSize()) {
                PersonStage(state, hasBio = false, onOpenBio = {}, bioModifier = Modifier)
                LoadingState(Modifier.weight(1f))
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                val fade = effectMillis(HEADER_FADE_MS)
                AnimatedContent(
                    targetState = raised,
                    transitionSpec = { fadeIn(tween(fade)) togetherWith fadeOut(tween(fade)) },
                    label = "plebzPlexPersonHeader",
                ) { compact ->
                    if (compact) {
                        PersonCompactHeader(state)
                    } else {
                        PersonStage(
                            state,
                            hasBio = hasBio,
                            onOpenBio = { bioSheetOpen = true },
                            bioModifier = Modifier
                                .overlayOpener()
                                .rememberFocus(memory, BIO_KEY, requesterFor(BIO_KEY))
                                .focusProperties {
                                    onExit = {
                                        when (requestedFocusDirection) {
                                            FocusDirection.Up -> if (!memory.focus(HOME_KEY)) cancelFocusChange()
                                            FocusDirection.Down -> if (!memory.focus(tabKey(tab))) cancelFocusChange()
                                            backward -> toNavigation()
                                            else -> Unit
                                        }
                                    }
                                }
                                // Plebz: a group of its own, so the exits above are asked (a lone target has none).
                                .focusGroup(),
                        )
                    }
                }

                Spacer(Modifier.height(if (raised) 12.dp else 20.dp))

                // The two filter strips side by side: the kinds, and whether the titles are in the libraries.
                Row(
                    Modifier
                        .padding(start = STAGE_SIDE - 4.dp, end = STAGE_SIDE)
                        // Before focusGroup, so the rule is the group's: Down from any filter goes to the first poster.
                        .focusProperties {
                            onExit = {
                                when (requestedFocusDirection) {
                                    FocusDirection.Up -> {
                                        val target = if (hasBio && !raised) BIO_KEY else HOME_KEY
                                        if (!memory.focus(target)) cancelFocusChange()
                                    }
                                    FocusDirection.Down -> if (firstCardKey == null || !memory.focus(firstCardKey)) cancelFocusChange()
                                    backward -> toNavigation()
                                    else -> Unit
                                }
                            }
                        }
                        .focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (kind in tabs) {
                        com.edde746.plezy.ui.libraries.PlebzTabPill(
                            label = tabLabel(kind),
                            count = state.count(kind, availability),
                            current = tab == kind,
                            onClick = { tab = kind },
                            modifier = Modifier
                                .rememberFocus(memory, tabKey(kind), requesterFor(tabKey(kind)))
                                .layoutProbe("plexPerson.tab.${kind.name.lowercase()}"),
                        )
                    }
                    if (availabilities.isNotEmpty()) Spacer(Modifier.width(18.dp))
                    for (kind in availabilities) {
                        com.edde746.plezy.ui.libraries.PlebzTabPill(
                            label = availabilityLabel(kind),
                            count = state.count(tab, kind),
                            current = availability == kind,
                            onClick = { availability = kind },
                            modifier = Modifier
                                .rememberFocus(memory, availabilityKey(kind), requesterFor(availabilityKey(kind)))
                                .layoutProbe("plexPerson.availability.${kind.name.lowercase()}"),
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        // As Plebz 2.x: Up from the first row goes to the chosen filter, never across to the stage.
                        .focusProperties {
                            onExit = {
                                when (requestedFocusDirection) {
                                    FocusDirection.Up -> if (!memory.focus(tabKey(tab))) cancelFocusChange()
                                    // As the detail pages' sections: Left off the grid's start stays.
                                    backward -> cancelFocusChange()
                                    else -> Unit
                                }
                            }
                        }
                        .focusGroup()
                        .onFocusChanged { gridFocused = it.hasFocus },
                ) {
                    when {
                        state.load == SectionLoad.ERROR -> ErrorState(state.error.orEmpty(), onRetry = intents.retry)
                        !hasCards -> EmptyState(T.discover.person.noTitles, icon = PlezyIcons.Explore)
                        else -> LazyVerticalGrid(
                            columns = GridCells.Fixed(STAGE_COLUMNS),
                            state = gridState,
                            contentPadding = PaddingValues(start = STAGE_SIDE - 4.dp, end = STAGE_SIDE - 4.dp, top = 4.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(POSTER_GAP),
                            verticalArrangement = Arrangement.spacedBy(POSTER_GAP),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            section(T.discover.person.inLibraries, owned, intents, memory, requesterFor, "owned")
                            section(T.discover.person.otherTitles, others, intents, memory, requesterFor, "others")
                        }
                    }
                }
            }
        }

        // Top-left Home, as on the other detail stages.
        var homeFocused by remember { mutableStateOf(false) }
        PlezySurface(
            onClick = intents.goHome,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 28.dp, top = 20.dp)
                .size(40.dp)
                .rememberFocus(memory, HOME_KEY, requesterFor(HOME_KEY))
                .onFocusChanged { homeFocused = it.isFocused }
                .then(if (!homeFocused) Modifier.border(1.dp, colors.outline, CircleShape) else Modifier)
                .focusProperties {
                    onExit = {
                        when (requestedFocusDirection) {
                            FocusDirection.Down -> {
                                val target = if (hasBio && !raised) BIO_KEY else tabKey(tab)
                                if (!memory.focus(target)) cancelFocusChange()
                            }
                            FocusDirection.Up, FocusDirection.Left, FocusDirection.Right -> cancelFocusChange()
                            else -> Unit
                        }
                    }
                }
                // Plebz: a group of its own, so the exits above are asked (a lone target has none).
                .focusGroup()
                .semantics { contentDescription = T.common.home }
                .testTag("plebz.plexPerson.home"),
            shape = CircleShape,
            color = colors.surface.copy(alpha = 0.88f),
            contentColor = colors.text.copy(alpha = 0.88f),
            contentAlignment = Alignment.Center,
            grows = false,
            hitTarget = true,
        ) {
            Icon(PlebzGlyphs.House, contentDescription = null, Modifier.size(18.dp))
        }
    }

    val bioText = state.biography
    if (bioSheetOpen && !bioText.isNullOrBlank()) {
        TextSheet(title = state.name, text = bioText, probe = "plexPerson.biographySheet", onDismiss = { bioSheetOpen = false })
    }

    // As Plebz 2.x: the page opens on the filters, the whole stage in view.
    RestoreFocus(memory, ready = state.settled, fallback = tabKey(PersonTitleTab.ALL))
}

/** One section of the posters: its heading with the count, then its cards. */
private fun androidx.compose.foundation.lazy.grid.LazyGridScope.section(
    heading: String,
    cards: List<MediaCardUi>,
    intents: PlexPersonIntents,
    memory: dev.edde746.focus.FocusMemory,
    requesterFor: (String) -> FocusRequester,
    keyPrefix: String,
) {
    if (cards.isEmpty()) return
    item(key = "$keyPrefix/heading", span = { GridItemSpan(maxLineSpan) }) {
        val colors = LocalPlezyColors.current
        Text(
            buildAnnotatedString {
                append(heading)
                withStyle(SpanStyle(fontWeight = FontWeight.Normal, color = colors.textMuted)) { append("   ${cards.size}") }
            },
            Modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp),
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
            color = PlezyColors.Text,
            maxLines = 1,
        )
    }
    items(cards.size, key = { "$keyPrefix/${cards[it].id}" }) { index ->
        val card = cards[index]
        val key = cardKey(card.id)
        PosterCard(
            card,
            onClick = { intents.open(card) },
            modifier = Modifier.fillMaxWidth().rememberFocus(memory, key, requesterFor(key)),
            shape = CardShape.POSTER,
            width = POSTER_WIDTH,
            titleLines = 1,
        )
    }
}

/** The full stage: portrait and name with what they do, biography under; the fact card and Biography at the right. */
@Composable
private fun PersonStage(state: PlexPersonUiState, hasBio: Boolean, onOpenBio: () -> Unit, bioModifier: Modifier) {
    val colors = LocalPlezyColors.current
    Row(
        Modifier.fillMaxWidth().padding(start = STAGE_SIDE, end = STAGE_SIDE, top = 100.dp),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.Top) {
                PersonPortrait(state.image, 125.dp)
                Column(Modifier.weight(1f).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        state.name,
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 42.sp,
                            lineHeight = 1.05.em,
                            letterSpacing = (-0.02).em,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = PlezyColors.Text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    state.departments?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp), color = colors.textMuted, maxLines = 1)
                    }
                    state.roleLine?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                            color = com.edde746.plezy.ui.theme.LocalPlebzSignalAccent.current,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            state.biography?.takeIf { it.isNotBlank() }?.let { bio ->
                Spacer(Modifier.height(16.dp))
                Text(
                    bio,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, lineHeight = 1.5.em),
                    color = PlezyColors.Text.copy(alpha = 0.84f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (state.facts.isNotEmpty() || hasBio) {
            Column(Modifier.width(270.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                if (state.facts.isNotEmpty()) PersonFactCard(state.facts)
                if (hasBio) BiographyButton(onOpenBio, bioModifier)
            }
        }
    }
}

/** The stage shrunk to one line while the posters have focus: portrait, name, born when and where. */
@Composable
private fun PersonCompactHeader(state: PlexPersonUiState) {
    val colors = LocalPlezyColors.current
    Row(
        Modifier.fillMaxWidth().padding(start = STAGE_SIDE, end = STAGE_SIDE, top = 75.dp).testTag("plebz.plexPerson.compactHeader"),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PersonPortrait(state.image, 56.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                state.name,
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 1.05.em, fontWeight = FontWeight.Bold),
                color = PlezyColors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            (state.lifeLine ?: state.departments)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp), color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun PersonPortrait(artwork: Artwork?, size: Dp) {
    val colors = LocalPlezyColors.current
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.surfaceHigh)
            .border(1.dp, colors.outline, CircleShape)
            .padding(3.dp),
        contentAlignment = Alignment.Center,
    ) {
        RemoteImage(
            artwork,
            contentDescription = null,
            modifier = Modifier.fillMaxSize().clip(CircleShape),
            contentScale = ContentScale.Crop,
            blank = colors.surfaceHigh,
            error = { ArtworkPlaceholder(PlaceholderKind.PERSON) },
        )
    }
}

@Composable
private fun PersonFactCard(facts: List<InfoRowUi>) = com.edde746.plezy.ui.detail.PlebzFactIsland(facts, "plebz.plexPerson.factCard")

@Composable
private fun BiographyButton(onClick: () -> Unit, modifier: Modifier) {
    val colors = LocalPlezyColors.current
    var focused by remember { mutableStateOf(false) }
    PlezySurface(
        onClick = onClick,
        modifier = modifier
            .height(34.dp)
            .onFocusChanged { focused = it.isFocused }
            .testTag("plebz.plexPerson.biography"),
        shape = CircleShape,
        color = if (focused) colors.surfaceHigh else androidx.compose.ui.graphics.Color.Transparent,
        contentColor = if (focused) colors.text else colors.textMuted,
        contentAlignment = Alignment.Center,
        grows = false,
        hitTarget = true,
    ) {
        val ink = LocalContentColor.current
        Row(
            Modifier.padding(horizontal = 15.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(PlebzGlyphs.InfoCircle, contentDescription = null, Modifier.size(14.dp), tint = ink)
            Text(
                T.explore.detail.biography,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                color = ink,
                maxLines = 1,
            )
        }
    }
}

private fun List<PersonTitleUi>.cards(posterPx: Int, now: kotlin.time.Instant): List<MediaCardUi> = mapNotNull { it.card(posterPx, now) }

private fun tabLabel(tab: PersonTitleTab): String = when (tab) {
    PersonTitleTab.ALL -> T.libraries.groupings.all
    PersonTitleTab.MOVIES -> T.libraries.groupings.movies
    PersonTitleTab.SHOWS -> T.libraries.groupings.shows
    PersonTitleTab.APPEARANCES -> T.discover.person.appearances
}

private fun availabilityLabel(availability: PersonAvailability): String = when (availability) {
    PersonAvailability.ALL -> T.discover.person.availabilityAll
    PersonAvailability.AVAILABLE -> T.discover.person.available
    PersonAvailability.MISSING -> T.discover.person.missing
}

private fun tabKey(tab: PersonTitleTab) = "plexPerson:tab:${tab.name}"

private fun availabilityKey(availability: PersonAvailability) = "plexPerson:availability:${availability.name}"

private fun cardKey(id: String) = "plexPerson:card:$id"

/** The stage's edge, Plebz 2.x's 120 logical pixels on a 1920-wide screen. */
private val STAGE_SIDE = 60.dp
private val POSTER_WIDTH = 125.dp
private val POSTER_GAP = 15.dp
private const val STAGE_COLUMNS = 6
private const val HOME_KEY = "plexPerson:home"
private const val BIO_KEY = "plexPerson:bio"
private const val HEADER_FADE_MS = 200
