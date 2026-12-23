package com.edde746.plezy.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.presentation.navigation.TopLevelDestination
import com.edde746.plezy.ui.image.glideMillis
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.plebzSymbolTint

/*
 * Plebz: in the TV arrangement the shut navigation is hidden, as in Plebz 2.x (after Apple's TV app): the page has the
 * whole width, and a chip at its top left names the place on show (Monochrom, design audit 2026-12-17: "Mediatheken ›
 * Serien"). It is no control: Left and Back open the navigation island, as they always do.
 */

/**
 * A row of a destination's fold-out card in Plebz's TV navigation island (a library, a league, Live TV's favourites):
 * its [label], under the card's heading [group] where it has one, with an [icon] where it has one; [selected] is the
 * one on show (a check, the place fill).
 */
data class PlebzRailEntry(
    val id: String,
    val label: String,
    val selected: Boolean,
    val group: String? = null,
    val icon: ImageVector? = null,
    val onSelect: () -> Unit,
)

/**
 * The [NavigationScaffold]'s Plebz TV chrome state: which destinations leave room for the place chip ([wanted]),
 * whether an overlay beside the page hides it ([suppressed]), the rows a destination's card holds ([menus]) with the
 * line under its title ([subtitles]), whether a destination had a card when it last showed ([known], kept after its
 * page goes: its row keeps its "›"), and the callback to step straight into the island ([openNavigation]).
 */
@Stable
class PlebzPlaces {
    internal val wanted = mutableStateListOf<TopLevelDestination>()
    internal var suppressedCount by mutableIntStateOf(0)
    internal val menus = mutableStateMapOf<TopLevelDestination, List<PlebzRailEntry>>()
    internal val subtitles = mutableStateMapOf<TopLevelDestination, String>()
    internal val known = mutableStateMapOf<TopLevelDestination, Boolean>()
    internal val details = mutableStateMapOf<TopLevelDestination, String>()
    internal var openNavigation: (() -> Unit)? = null
    internal var chipEnd by mutableFloatStateOf(0f)

    val suppressed: Boolean get() = suppressedCount > 0

    /**
     * Where the place chip's pill ends, in root pixels (0 before it has shown): a page sets what belongs to the place
     * beside it (Sport's matchday). The last width it had while shown, so nothing jumps as it fades.
     */
    val placeEnd: Float get() = chipEnd
}

/** The [NavigationScaffold]'s [PlebzPlaces], in the TV arrangement; null elsewhere. */
val LocalPlebzPlaces = staticCompositionLocalOf<PlebzPlaces?> { null }

/**
 * Plebz: this screen, [destination]'s root, leaves room for the place chip at its top left: the scaffold shows it
 * there while the destination's root is on show and the navigation is shut.
 */
@Composable
fun PlebzPlaceShown(destination: TopLevelDestination) {
    val places = LocalPlebzPlaces.current ?: return
    DisposableEffect(places, destination) {
        places.wanted += destination
        onDispose { places.wanted -= destination }
    }
}

/**
 * Plebz: [destination]'s place names [detail] after it (Live TV's group on show), ahead of its card's selected row;
 * none with [detail] null. Cleared on dispose.
 */
@Composable
fun PlebzPlaceDetail(destination: TopLevelDestination, detail: String?) {
    val places = LocalPlebzPlaces.current ?: return
    SideEffect { if (detail != null) places.details[destination] = detail else places.details.remove(destination) }
    DisposableEffect(places, destination) { onDispose { places.details.remove(destination) } }
}

/**
 * Plebz: hides the place chip while [hidden] (e.g. while a page's own overlay stands in its corner).
 */
@Composable
fun PlebzHidePlace(hidden: Boolean) {
    val places = LocalPlebzPlaces.current ?: return
    if (!hidden) return
    DisposableEffect(places) {
        places.suppressedCount++
        onDispose { places.suppressedCount = (places.suppressedCount - 1).coerceAtLeast(0) }
    }
}

/**
 * Plebz: publishes [entries] as [destination]'s fold-out card in the TV navigation island while this screen is mounted
 * (a card needs two rows at least), [subtitle] under its title; cleared on dispose.
 */
@Composable
fun PlebzRailSubmenu(destination: TopLevelDestination, entries: List<PlebzRailEntry>, subtitle: String? = null) {
    val places = LocalPlebzPlaces.current ?: return
    SideEffect {
        val card = entries.size >= 2
        places.known[destination] = card
        if (card) places.menus[destination] = entries else places.menus.remove(destination)
        if (card && subtitle != null) places.subtitles[destination] = subtitle else places.subtitles.remove(destination)
    }
    DisposableEffect(places, destination) {
        onDispose {
            places.menus.remove(destination)
            places.subtitles.remove(destination)
        }
    }
}

/**
 * The place chip for [destination], [detail] after it (the library, league or view on show): Monochrom's place fill
 * ([com.edde746.plezy.ui.theme.PlezyColorSet.place]), [PlaceHeight] high, the destination's filled glyph and name in
 * semibold, the detail after a "›" in medium at 80 %. It fades with [shown], out as the navigation opens over it.
 * Test tag and harness name `plebz.place`; its description is the destination's name.
 */
@Composable
internal fun PlebzPlaceCapsule(
    destination: TopLevelDestination,
    shown: Boolean,
    detail: String?,
    modifier: Modifier = Modifier,
    onEnd: (Float) -> Unit = {},
) {
    AnimatedVisibility(shown, modifier, enter = fadeIn(tween(glideMillis(150))), exit = fadeOut(tween(glideMillis(150)))) {
        PlaceChip(destination, detail, onEnd)
    }
}

@Composable
private fun PlaceChip(destination: TopLevelDestination, detail: String?, onEnd: (Float) -> Unit) {
    val colors = LocalPlezyColors.current
    val ink = colors.text
    Row(
        Modifier
            .clearAndSetSemantics {
                testTag = "plebz.place"
                contentDescription = destination.label
            }
            .layoutProbe("plebz.place", reportsFocus = false)
            // Plebz: bare words, no glyph and no pill of their own (the user's call 2026-12-17): a pill in the page's
            // ground, unseen at rest, keeps the words clear of what scrolls under them. Even round the words, so over a
            // picture (Home's spotlight) it doesn't sit askew (2026-12-18); pulled back so the words keep their place.
            .offset(x = PlaceWordsInset - PlacePillInset)
            // Plebz: the pill's end for what a page sets beside it ([PlebzPlaces.placeEnd]).
            .onGloballyPositioned { if (it.size.width > 0) onEnd(it.boundsInRoot().right) }
            .height(PlaceHeight)
            .background(colors.background, CircleShape)
            .padding(horizontal = PlacePillInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, lineHeight = 14.sp)
        Text(destination.label, style = style.copy(fontWeight = FontWeight.SemiBold), color = ink, maxLines = 1)
        if (detail != null) {
            Text(
                " › $detail",
                style = style.copy(fontWeight = FontWeight.Medium),
                color = ink.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The chip's height, and how far it stands from the window's top. */
internal val PlaceHeight = 30.dp

/** Plebz: how far the words stood in from the chip's start, and the pill's even inset round them. */
private val PlaceWordsInset = 2.dp
private val PlacePillInset = 12.dp
internal val PlaceTop = 13.dp
