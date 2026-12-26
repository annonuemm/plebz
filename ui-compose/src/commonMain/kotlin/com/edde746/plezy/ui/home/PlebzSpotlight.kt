package com.edde746.plezy.ui.home

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.core.animateFloatAsState
import com.edde746.plezy.ui.components.plebzSeriesFilledSettled
import com.edde746.plezy.ui.components.plebzTmdbFilledSettled
import com.edde746.plezy.ui.components.plebzTmdbFilled
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.navigation.TopLevelDestination
import com.edde746.plezy.ui.components.CyclingBackdrop
import com.edde746.plezy.ui.image.LogoRecolour
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.image.effectMillis
import com.edde746.plezy.ui.navigation.PlebzPlaceShown
import com.edde746.plezy.ui.navigation.extendStart
import com.edde746.plezy.ui.navigation.navigationInset
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.theme.PlezyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.edde746.plezy.ui.theme.PreparedBySize
import com.edde746.plezy.ui.theme.drawPrepared

/*
 * Plebz: Home in the TV arrangement of Plebz 2.x. The top of the screen is the spotlight: the picture of the title focus
 * rests on, sharp, in the top end corner, and at its start the title's name (its logo where it has one), its facts and three
 * lines of its summary. Under it the row in use, always at the same place, with the top of the next one showing below;
 * the rows above it have gone up out of view. The words stand on the row: the room the rows take is the height of the
 * row in use and a glimpse of the next, and the spotlight takes what is left, so the words move with a row of another
 * shape.
 */

/**
 * The card the spotlight shows: [card] (the card focus rests on), once focus has rested on it for [SPOTLIGHT_SETTLE_MS]
 * (a D-pad held down neither loads every picture nor flickers the words); the first card comes at once.
 */
@Composable
internal fun rememberSpotlightCard(card: () -> MediaCardUi?): State<MediaCardUi?> {
    val current by rememberUpdatedState(card)
    val shown = remember { mutableStateOf<MediaCardUi?>(null) }
    LaunchedEffect(Unit) {
        snapshotFlow { current() }.collectLatest {
            if (shown.value != null && shown.value?.id != it?.id) delay(SPOTLIGHT_SETTLE_MS)
            shown.value = it
        }
    }
    return shown
}

/**
 * The spotlight's picture: [card]'s backgrounds in turn ([CyclingBackdrop]), else its artwork unless blurred, sharp, in
 * Plebz 2.x's corner box: [CORNER_WIDTH] of the screen's width and [CORNER_HEIGHT] of its height at its top end, its
 * start edge fading in over the first 35 % and its foot fading out over the last 45 %, so the words and the rows stand
 * on the plain ground beside and under it (test tag `home.spotlight.picture`). Over the screen Plebz 2.x's Glas scrims: the ground from the start edge (0.86, 0.32 at 56 %, clear at the end) so the words read, a shade of black
 * along the top (0.45, clear at 38 %) for the header, and from there the ground rising to 0.96 at the foot, where the
 * rows stand. Harness name `home.spotlight.backdrop`, whose state is the key of the shown card's first picture.
 * With [ultraBlur] (Home, Explore) and its switch on, the ground under it all takes the picture's colours
 * ([UltraBlurLayer]; [groundColours] where the card brings its own), and while they show the scrims are light black ones (Plebz 2.x's 0.3 and 0.25), not the ground.
 */
@Composable
internal fun PlebzSpotlightBackdrop(card: MediaCardUi?, ultraBlur: Boolean = false, groundColours: com.edde746.plezy.plex.UltraBlurColors? = null) {
    val art = card?.let(::spotlightArt).orEmpty()
    val ground = PlezyColors.Background
    // Plebz: [groundColours] are the card's own (a game's clubs, a service's logo), taken before its picture's.
    val blur by rememberUltraBlur(if (ultraBlur) art.firstOrNull() else null, if (ultraBlur) groundColours else null)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Plebz: the picture's feathering and the veils over it are prepared pictures (PlebzPreparedImage), copied on each
    // frame rather than drawn as six screen-sized gradients: those cost a TV box 200 ms a frame on Home.
    val mask = remember(rtl) { PreparedBySize { spotlightMask(rtl) } }
    // Plebz: a soft round shade behind the header's clock and glyphs at the top end, only on a dark ground (Light's
    // header stands on its own light pills); a round shade, not a band, so it shows no edge (the user's call
    // 2026-12-17).
    val headerScrim = if (com.edde746.plezy.ui.theme.LocalPlezyColors.current.isDark) 0.45f else 0f
    val plainVeils = remember(ground, rtl, headerScrim) {
        PreparedBySize {
            groundVeils(ground, rtl)
            headerVeil(headerScrim, rtl)
        }
    }
    val tintVeils = remember(rtl, headerScrim) {
        PreparedBySize {
            headerVeil(headerScrim, rtl)
            tintVeils(rtl)
        }
    }
    Box(
        Modifier
            .extendStart(navigationInset)
            .fillMaxSize()
            .layoutProbe("home.spotlight.backdrop", reportsFocus = false)
            .testTag("home.spotlight.backdrop")
            .semantics { stateDescription = art.firstOrNull()?.key.orEmpty() },
    ) {
        val tinted = UltraBlurLayer(blur)
        CyclingBackdrop(
            card?.id,
            art,
            Modifier
                .align(Alignment.TopEnd)
                .fillMaxWidth(CORNER_WIDTH)
                .fillMaxHeight(CORNER_HEIGHT)
                .testTag("home.spotlight.picture")
                // The feathered picture is kept as a layer of its own: drawn again only when the picture changes.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawPrepared(mask.of(this), blendMode = BlendMode.DstIn)
                },
            fill = Color.Transparent,
        ) { artwork, layer, onResult ->
            RemoteImage(artwork, contentDescription = null, modifier = layer, contentScale = ContentScale.Crop, onResult = onResult)
        }
        Box(
            Modifier.fillMaxSize().drawBehind {
                // Plebz: over the UltraBlur colours ([tinted] of them showing) light black veils take the ground's.
                val plain = 1f - tinted
                if (plain > 0f) drawPrepared(plainVeils.of(this), alpha = plain)
                if (tinted > 0f) drawPrepared(tintVeils.of(this), alpha = tinted)
            },
        )
    }
}

/**
 * The spotlight picture's feathering: its start edge fading in over the first 30 %, its foot fading out below 62 %
 * (the picture reaches further down and towards the start, the user's call 2026-12-17). Applied with DstIn.
 */
private fun DrawScope.spotlightMask(rtl: Boolean) {
    val across = arrayOf(0f to Color.Transparent, 0.3f to Color.Black)
    drawRect(if (rtl) Brush.horizontalGradient(*across, startX = size.width, endX = 0f) else Brush.horizontalGradient(*across))
    drawRect(Brush.verticalGradient(0f to Color.Black, 0.62f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

/** The ground from the start edge (0.86, 0.22 at 45 %, clear at the end) so the words read, and rising to 0.96 at the foot. */
private fun DrawScope.groundVeils(ground: Color, rtl: Boolean) {
    val across = arrayOf(0f to ground.copy(alpha = 0.86f), 0.45f to ground.copy(alpha = 0.22f), 1f to ground.copy(alpha = 0f))
    drawRect(if (rtl) Brush.horizontalGradient(*across, startX = size.width, endX = 0f) else Brush.horizontalGradient(*across))
    drawRect(Brush.verticalGradient(0.5f to ground.copy(alpha = 0f), 1f to ground.copy(alpha = 0.96f)))
}

/** The round shade at the top end behind the header's glyphs and clock, [strength] at its centre. */
private fun DrawScope.headerVeil(strength: Float, rtl: Boolean) {
    if (strength <= 0f) return
    drawRect(
        Brush.radialGradient(
            0f to Color.Black.copy(alpha = strength),
            0.45f to Color.Black.copy(alpha = strength * 0.45f),
            1f to Color.Black.copy(alpha = 0f),
            center = Offset(if (rtl) 0f else size.width, 0f),
            radius = minOf(size.width * 0.42f, 440.dp.toPx()),
        ),
    )
}

/** Over the UltraBlur colours, Plebz 2.x's light black veils (0.3 from the start edge, 0.25 at the foot). */
private fun DrawScope.tintVeils(rtl: Boolean) {
    val tint = arrayOf(0f to Color.Black.copy(alpha = 0.3f), 0.56f to Color.Black.copy(alpha = 0f))
    drawRect(if (rtl) Brush.horizontalGradient(*tint, startX = size.width, endX = 0f) else Brush.horizontalGradient(*tint))
    drawRect(Brush.verticalGradient(0.38f to Color.Black.copy(alpha = 0f), 1f to Color.Black.copy(alpha = 0.25f)))
}

/** What the spotlight shows for [card]: its backgrounds, else its own artwork unless blurred (a spoiler), else nothing. */
private fun spotlightArt(card: MediaCardUi): List<Artwork> =
    card.backdrops.ifEmpty { listOfNotNull(card.artwork?.takeUnless { card.blurred || card.artworkFits }) }

/**
 * The spotlight's words for [card], standing on the foot of the box they are given: the title's logo (else its name),
 * the line of facts ([MediaCardUi.facts], else Plezy's metadata line) and up to three lines of summary. A new title fades
 * in over the last. Harness names `home.spotlight`, `home.spotlight.title`, `home.spotlight.facts`,
 * `home.spotlight.summary`.
 */
@Composable
internal fun PlebzSpotlightInfo(
    card: MediaCardUi?,
    modifier: Modifier = Modifier,
    // Plebz: the card's detail (logo, summary) is still on its way; the words wait for it as for the logo.
    waiting: Boolean = false,
) {
    val fade = effectMillis(SPOTLIGHT_FADE_MS)
    AnimatedContent(
        targetState = card,
        modifier = modifier.layoutProbe("home.spotlight", reportsFocus = false),
        transitionSpec = { fadeIn(tween(fade)) togetherWith fadeOut(tween(fade)) },
        contentAlignment = Alignment.BottomStart,
        contentKey = { it?.id },
        label = "spotlight",
    ) { shown ->
        if (shown == null) {
            Box(Modifier.fillMaxWidth())
            return@AnimatedContent
        }
        // Plebz: TMDB's logo and summary where the server or catalog had none.
        val (tmdbFilled, tmdbSettled) = shown.plebzTmdbFilledSettled()
        // Plebz: the series' description where the episode has none.
        val (filled, seriesSettled) = tmdbFilled.plebzSeriesFilledSettled()
        // Plebz: the words show all at once (the user's call 2026-12-18): held back until the detail and TMDB have
        // answered and the logo has loaded or failed, at most SPOTLIGHT_WAIT_MS; the name only where no logo came.
        val logo = filled.logo
        var logoDone by remember(shown.id, logo) { mutableStateOf(logo == null) }
        var revealed by remember(shown.id) { mutableStateOf(false) }
        var nameOnly by remember(shown.id) { mutableStateOf(false) }
        val waitingNow by rememberUpdatedState(waiting)
        val tmdbSettledNow by rememberUpdatedState(tmdbSettled && seriesSettled)
        val logoDoneNow by rememberUpdatedState(logoDone)
        LaunchedEffect(shown.id) {
            withTimeoutOrNull(SPOTLIGHT_WAIT_MS) { snapshotFlow { !waitingNow && tmdbSettledNow && logoDoneNow }.first { it } }
            if (!logoDoneNow) nameOnly = true
            revealed = true
        }
        val wordsAlpha by animateFloatAsState(if (revealed) 1f else 0f, tween(fade), label = "spotlightWords")
        Column(Modifier.fillMaxWidth().graphicsLayer { alpha = wordsAlpha }) {
            SpotlightTitle(filled, nameOnly = nameOnly, onLogo = { logoDone = true })
            val facts = shown.facts ?: shown.metadata
            if (facts != null) {
                Text(
                    facts,
                    Modifier.padding(top = 5.dp).layoutProbe("home.spotlight.facts"),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
                    color = PlezyColors.Text.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            filled.summary?.let {
                Text(
                    it,
                    Modifier.padding(top = 11.dp).widthIn(max = SUMMARY_WIDTH).layoutProbe("home.spotlight.summary"),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 12.5.sp, lineHeight = 1.5.em),
                    color = PlezyColors.Text.copy(alpha = 0.78f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** [card]'s clear logo in a box [LOGO_WIDTH] by [LOGO_HEIGHT], standing on its floor; its name where it has none or it fails. */
@Composable
private fun SpotlightTitle(card: MediaCardUi, nameOnly: Boolean = false, onLogo: () -> Unit = {}) {
    val name = @Composable {
        Text(
            card.title,
            Modifier.layoutProbe("home.spotlight.title"),
            style = MaterialTheme.typography.displaySmall.copy(fontSize = 30.sp, lineHeight = 1.04.em, letterSpacing = (-0.027).em, fontWeight = FontWeight.Bold),
            color = PlezyColors.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val logo = card.logo
    if (logo == null || nameOnly) {
        name()
    } else {
        RemoteImage(
            logo,
            contentDescription = card.title,
            modifier = Modifier.widthIn(max = LOGO_WIDTH).fillMaxWidth().height(LOGO_HEIGHT).layoutProbe("home.spotlight.logo"),
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            error = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomStart) { name() } },
            logo = LogoRecolour.TITLE,
            onResult = { _, _ -> onLogo() },
        )
    }
}

/**
 * The room Home's rows take under the spotlight: the row in use ([current], the list's index of the row focus is in;
 * the first row until focus comes) as measured ([report], in pixels), and the top of the next one ([GLIMPSE] beyond
 * the gap between rows); half the screen until that row has been measured. It moves to a row of another height in a
 * short glide, the words with it.
 */
@Stable
internal class SpotlightRows {
    private val heights = mutableStateMapOf<Int, Int>()
    var current by mutableIntStateOf(-1)

    fun report(index: Int, height: Int) {
        if (heights[index] != height) heights[index] = height
    }

    @Composable
    fun height(screen: Dp): Dp {
        val measured = heights[current] ?: heights[heights.keys.minOrNull() ?: -1]
        val target = if (measured == null) {
            screen / 2
        } else {
            with(LocalDensity.current) { measured.toDp() } + com.edde746.plezy.ui.adaptive.PLEBZ_ROW_GAP + GLIMPSE
        }
        return animateDpAsState(target, tween(effectMillis(ROOM_GLIDE_MS)), label = "spotlightRoom").value
    }
}

/**
 * Home's frame in the TV arrangement: the spotlight's words ([PlebzSpotlightInfo], [card]) from the rows' start edge
 * over the top of the screen, [header] at its top end, and under them [rows]' room, where [list] goes (the modifier it
 * is given sizes it; the height is the room's). With [full] (nothing to show: an error, the empty state) the list takes
 * the whole screen.
 */
@Composable
internal fun PlebzSpotlightFrame(
    card: MediaCardUi?,
    rows: SpotlightRows,
    full: Boolean,
    header: @Composable (Modifier) -> Unit,
    destination: TopLevelDestination = TopLevelDestination.HOME,
    // Plebz: a service's or studio's tile borrows a representative backdrop without overlaying that title's text.
    showSpotlightInfo: Boolean = true,
    // Plebz: the card's detail is still on its way ([PlebzSpotlightInfo]'s waiting).
    waiting: Boolean = false,
    list: @Composable (Modifier, Dp) -> Unit,
) {
    val dimens = LocalPlezyDimens.current
    // The place capsule at the top left (the scaffold's, PlebzPlace.kt): leaves its room free.
    PlebzPlaceShown(destination)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = maxHeight
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().then(if (full) Modifier.height(HEADER_ROOM) else Modifier.weight(1f))) {
                Row(Modifier.align(Alignment.TopEnd).padding(top = HEADER_TOP, end = dimens.screenPadding)) {
                    header(Modifier)
                }
                if (!full && showSpotlightInfo) {
                    PlebzSpotlightInfo(
                        card,
                        waiting = waiting,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = dimens.screenPadding, top = HEADER_ROOM, bottom = WORDS_GAP)
                            .fillMaxWidth(WORDS_SHARE),
                    )
                }
            }
            val room = if (full) screen - HEADER_ROOM else rows.height(screen)
            CompositionLocalProvider(com.edde746.plezy.ui.adaptive.LocalPlebzSpotlightRows provides true) { list(Modifier.fillMaxWidth().height(room), room) }
        }
    }
}

/**
 * The list's scrolling in the TV arrangement: none for focus coming into view, as Home puts the row in use at the top of
 * its room itself ([PlebzSpotlightFrame]).
 */
internal object PinnedRows : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/** How long focus rests on a card before the spotlight takes it (Plebz 2.x's 150 ms). */
internal const val SPOTLIGHT_SETTLE_MS = 150L

/** The rows' room gliding to a row of another height. */
private const val ROOM_GLIDE_MS = 200

/** The words' cross-fade from one title to the next. */
private const val SPOTLIGHT_FADE_MS = 280

/** Plebz: how long the spotlight's words wait for the logo and the title's detail before showing the name. */
internal const val SPOTLIGHT_WAIT_MS = 2_500L

/** The clear logo's box (Plebz 2.x's, at a TV's 960 dp). */
private val LOGO_WIDTH = 210.dp
private val LOGO_HEIGHT = 56.dp

/** The summary's measure: three lines at most of about seventy characters. */
private val SUMMARY_WIDTH = 420.dp

/** The share of the screen's width the words may take from the start edge (Plebz 2.x leaves the last 43 % to the picture). */
private const val WORDS_SHARE = 0.57f

/** Between the words and the heading of the row under them, which has no air of its own there. */
internal val WORDS_GAP = 22.dp

/** Plebz 2.x's corner box for the spotlight's picture, as shares of the screen (its `cornerBackdropSize`). */
private const val CORNER_WIDTH = 0.8f
private const val CORNER_HEIGHT = 0.85f

/** The size the spotlight's picture is drawn at on a [screen], for loading one ahead. */
internal fun spotlightPictureSize(screen: DpSize): DpSize = DpSize(screen.width * CORNER_WIDTH, screen.height * CORNER_HEIGHT)

/** The header's room along the top: the header's buttons, the words never above it. */
private val HEADER_ROOM = 72.dp

/** The header's glyphs centred on the place capsule's line (its top 13 dp, 28 dp high). */
private val HEADER_TOP = 9.dp

/** How much of the next row shows under the row in use: its heading. */
private val GLIMPSE = 24.dp
