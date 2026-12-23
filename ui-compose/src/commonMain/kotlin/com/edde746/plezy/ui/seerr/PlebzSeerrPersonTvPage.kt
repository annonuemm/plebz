package com.edde746.plezy.ui.seerr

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.presentation.browse.PlaceholderKind
import com.edde746.plezy.presentation.detail.InfoRowUi
import com.edde746.plezy.presentation.detail.SectionLoad
import com.edde746.plezy.presentation.explore.toCatalogCard
import com.edde746.plezy.presentation.layout.CardShape
import com.edde746.plezy.presentation.seerr.SeerrPersonUiState
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ArtworkPlaceholder
import com.edde746.plezy.ui.components.EmptyState
import com.edde746.plezy.ui.components.ErrorState
import com.edde746.plezy.ui.components.LoadingState
import com.edde746.plezy.ui.components.MediaGrid
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.components.TextSheet
import com.edde746.plezy.ui.components.rowCardWidth
import com.edde746.plezy.ui.icons.PlebzGlyphs
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.image.effectMillis
import com.edde746.plezy.ui.navigation.PlebzHidePlace
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.theme.PlezyColors
import dev.edde746.focus.RestoreFocus
import dev.edde746.focus.overlayOpener
import dev.edde746.focus.rememberFocus
import dev.edde746.focus.rememberFocusMemory
import kotlin.time.Clock

/*
 * Plebz: Person Detail TV Stage — ported from Plebz 2.x's CatalogPersonStage and styled in Clean Material 3
 * Expressive:
 * - Full stage header when focus sits on the top filters / biography button: circular portrait + display name +
 *   department + 3-line biography on the left, Fact Card (Born/Died/Birthplace) + Biography button on the right.
 * - Sleek 30 dp filter chips (All / Movies / Shows with counts).
 * - Poster grid underneath: entering the grid smoothly shrinks the header to a compact 1-line bar so the filmography
 *   grid claims maximum vertical space; moving UP to the filter strip restores the full stage.
 */

private enum class PersonFilter { ALL, MOVIES, SHOWS }

@Composable
internal fun PlebzSeerrPersonTvPage(
    state: SeerrPersonUiState,
    intents: SeerrPersonIntents,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPlezyColors.current
    val dimens = LocalPlezyDimens.current
    val side = dimens.screenPadding
    val memory = rememberFocusMemory()
    val requesters = remember(memory) { mutableMapOf<String, FocusRequester>() }
    val requesterFor: (String) -> FocusRequester = remember(requesters) {
        { key -> requesters.getOrPut(key) { FocusRequester() } }
    }

    var filter by rememberSaveable { mutableStateOf(PersonFilter.ALL) }
    var gridFocused by remember { mutableStateOf(false) }
    var bioSheetOpen by rememberSaveable { mutableStateOf(false) }
    val gridState = rememberLazyGridState()

    val movieCount = remember(state.titles) { state.titles.count { it.kind == MediaKind.MOVIE } }
    val showCount = remember(state.titles) { state.titles.count { it.kind == MediaKind.SHOW } }
    val filteredTitles = remember(state.titles, filter) {
        when (filter) {
            PersonFilter.ALL -> state.titles
            PersonFilter.MOVIES -> state.titles.filter { it.kind == MediaKind.MOVIE }
            PersonFilter.SHOWS -> state.titles.filter { it.kind == MediaKind.SHOW }
        }
    }
    val posterPx = with(LocalDensity.current) { rowCardWidth(CardShape.POSTER).roundToPx() }
    val now = remember(filteredTitles) { Clock.System.now() }
    val cards = remember(filteredTitles, posterPx) {
        filteredTitles.mapNotNull { it.toCatalogCard(now, posterPx, 0) }
    }
    val hasBio = !state.biography.isNullOrBlank()
    val raised = gridFocused && cards.isNotEmpty()
    val firstCardKey = cards.firstOrNull()?.let { "personCard/${it.id}" }

    LaunchedEffect(raised) {
        if (!raised && gridState.firstVisibleItemIndex > 0) {
            gridState.animateScrollToItem(0)
        }
    }

    PlebzHidePlace(true)
    Box(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .testTag("plebz.seerrPerson")
            .layoutProbe("seerrPerson", reportsFocus = false),
    ) {
        if (!state.settled && state.load == SectionLoad.LOADING) {
            LoadingState()
        } else {
            Column(Modifier.fillMaxSize()) {
                // Header: full stage vs compact bar when browsing the poster grid.
                val fade = effectMillis(HEADER_FADE_MS)
                AnimatedContent(
                    targetState = raised,
                    transitionSpec = { fadeIn(tween(fade)) togetherWith fadeOut(tween(fade)) },
                    label = "plebzPersonHeader",
                ) { compact ->
                    if (compact) {
                        PlebzPersonCompactHeader(
                            state = state,
                            modifier = Modifier.padding(start = side + 54.dp, end = side, top = 16.dp),
                        )
                    } else {
                        PlebzPersonFullHeader(
                            state = state,
                            hasBio = hasBio,
                            onOpenBio = { bioSheetOpen = true },
                            bioModifier = Modifier
                                .overlayOpener()
                                .rememberFocus(memory, BIO_KEY, requesterFor(BIO_KEY))
                                .focusProperties {
                                    onExit = {
                                        when (requestedFocusDirection) {
                                            FocusDirection.Up -> if (!memory.focus(HOME_KEY)) cancelFocusChange()
                                            FocusDirection.Down -> if (!memory.focus(filterKey(filter))) cancelFocusChange()
                                            else -> Unit
                                        }
                                    }
                                },
                            modifier = Modifier.padding(start = side, end = side, top = 66.dp),
                        )
                    }
                }

                Spacer(Modifier.height(if (raised) 14.dp else 18.dp))

                // Filter chips strip (All / Movies / Shows).
                val filters = buildList {
                    add(PersonFilter.ALL to "${T.libraries.groupings.all} (${state.titles.size})")
                    if (movieCount > 0) add(PersonFilter.MOVIES to "${T.libraries.groupings.movies} ($movieCount)")
                    if (showCount > 0) add(PersonFilter.SHOWS to "${T.libraries.groupings.shows} ($showCount)")
                }
                Row(
                    Modifier
                        .padding(horizontal = side)
                        .focusGroup()
                        .focusProperties {
                            onExit = {
                                when (requestedFocusDirection) {
                                    FocusDirection.Up -> {
                                        val target = if (hasBio && !raised) BIO_KEY else HOME_KEY
                                        if (!memory.focus(target)) cancelFocusChange()
                                    }
                                    FocusDirection.Down -> {
                                        if (firstCardKey == null || !memory.focus(firstCardKey)) cancelFocusChange()
                                    }
                                    else -> Unit
                                }
                            }
                        },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    filters.forEach { (kind, label) ->
                        com.edde746.plezy.ui.libraries.PlebzTabPill(
                            label = label,
                            current = filter == kind,
                            onClick = { filter = kind },
                            modifier = Modifier
                                .rememberFocus(memory, filterKey(kind), requesterFor(filterKey(kind)))
                                .layoutProbe("seerrPerson.filter.${kind.name.lowercase()}"),
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Poster grid / error / empty state.
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onFocusChanged { gridFocused = it.hasFocus },
                ) {
                    when {
                        state.load == SectionLoad.LOADING -> LoadingState()
                        state.load == SectionLoad.ERROR -> ErrorState(state.error.orEmpty(), onRetry = intents.retry)
                        cards.isEmpty() -> EmptyState(T.discover.noContentAvailable, icon = PlezyIcons.Explore)
                        else -> MediaGrid(
                            count = cards.size,
                            card = cards::getOrNull,
                            shape = CardShape.POSTER,
                            padding = PaddingValues(
                                start = side,
                                end = side,
                                top = 8.dp,
                                bottom = dimens.sectionSpacing,
                            ),
                            state = gridState,
                            onClick = intents.open,
                            cardModifier = { _, card ->
                                val key = "personCard/${card.id}"
                                Modifier.rememberFocus(memory, key, requesterFor(key))
                            },
                        )
                    }
                }
            }
        }

        // Top-left Home/Back button.
        var homeFocused by remember { mutableStateOf(false) }
        PlezySurface(
            onClick = { intents.goHome?.invoke() ?: intents.back() },
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = side, top = 14.dp)
                .size(40.dp)
                .rememberFocus(memory, HOME_KEY, requesterFor(HOME_KEY))
                .onFocusChanged { homeFocused = it.isFocused }
                .then(if (!homeFocused) Modifier.border(1.dp, colors.outline, CircleShape) else Modifier)
                .focusProperties {
                    onExit = {
                        when (requestedFocusDirection) {
                            FocusDirection.Down -> {
                                val target = if (hasBio && !raised) BIO_KEY else filterKey(filter)
                                if (!memory.focus(target)) cancelFocusChange()
                            }
                            FocusDirection.Up, FocusDirection.Left, FocusDirection.Right -> cancelFocusChange()
                            else -> Unit
                        }
                    }
                }
                .semantics { contentDescription = T.common.home }
                .testTag("plebz.seerrPerson.home"),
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
        TextSheet(
            title = state.name,
            text = bioText,
            probe = "seerrPerson.biographySheet",
            onDismiss = { bioSheetOpen = false },
        )
    }

    RestoreFocus(
        memory,
        ready = state.settled,
        fallback = filterKey(PersonFilter.ALL),
    )
}

@Composable
private fun PlebzPersonFullHeader(
    state: SeerrPersonUiState,
    hasBio: Boolean,
    onOpenBio: () -> Unit,
    bioModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPlezyColors.current
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlebzPersonPortrait(state.image, size = 104.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        state.name,
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 32.sp,
                            lineHeight = 1.06.em,
                            letterSpacing = (-0.025).em,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = PlezyColors.Text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = listOfNotNull(state.department, state.titleCount).joinToString(" · ")
                    if (subtitle.isNotEmpty()) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            state.biography?.takeIf { it.isNotBlank() }?.let { bio ->
                Text(
                    bio,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, lineHeight = 1.48.em),
                    color = PlezyColors.Text.copy(alpha = 0.80f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (state.facts.isNotEmpty() || hasBio) {
            Column(
                Modifier.widthIn(min = 240.dp, max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.facts.isNotEmpty()) {
                    PlebzPersonFactCard(state.facts)
                }
                if (hasBio) {
                    var focused by remember { mutableStateOf(false) }
                    PlezySurface(
                        onClick = onOpenBio,
                        modifier = bioModifier
                            .height(36.dp)
                            .onFocusChanged { focused = it.isFocused }
                            .then(if (!focused) Modifier.border(1.dp, colors.outline, CircleShape) else Modifier)
                            .testTag("plebz.seerrPerson.biography"),
                        shape = CircleShape,
                        color = colors.surfaceHigh,
                        contentColor = colors.text,
                        contentAlignment = Alignment.Center,
                        grows = false,
                        hitTarget = true,
                    ) {
                        val ink = LocalContentColor.current
                        Row(
                            Modifier.padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(PlebzGlyphs.InfoCircle, contentDescription = null, Modifier.size(16.dp), tint = ink)
                            Text(
                                T.explore.detail.biography,
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                                color = ink,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlebzPersonCompactHeader(
    state: SeerrPersonUiState,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPlezyColors.current
    Row(
        modifier.fillMaxWidth().testTag("plebz.seerrPerson.compactHeader"),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlebzPersonPortrait(state.image, size = 44.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                state.name,
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                color = PlezyColors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val lifeLine = listOfNotNull(
                state.department,
                state.facts.firstOrNull()?.value,
            ).joinToString(" · ")
            if (lifeLine.isNotEmpty()) {
                Text(
                    lifeLine,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PlebzPersonPortrait(artwork: com.edde746.plezy.image.Artwork?, size: androidx.compose.ui.unit.Dp) {
    val colors = LocalPlezyColors.current
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.surfaceHigh)
            .border(1.dp, colors.outline, CircleShape)
            .padding(2.dp),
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
private fun PlebzPersonFactCard(facts: List<InfoRowUi>) = com.edde746.plezy.ui.detail.PlebzFactIsland(facts, "plebz.seerrPerson.factCard")

private fun filterKey(filter: PersonFilter) = "personFilter:${filter.name}"

private const val HOME_KEY = "plebz:seerrPerson:home"
private const val BIO_KEY = "plebz:seerrPerson:bio"
private const val HEADER_FADE_MS = 200
