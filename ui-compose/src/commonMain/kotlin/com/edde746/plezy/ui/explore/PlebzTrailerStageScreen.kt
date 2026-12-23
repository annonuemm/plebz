package com.edde746.plezy.ui.explore

import com.edde746.plezy.ui.components.plebzTmdbFilled
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.format.formatTimecode
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.presentation.trailerstage.PlebzTrailerStageStore
import com.edde746.plezy.presentation.trailerstage.TrailerStagePhase
import com.edde746.plezy.presentation.trailerstage.TrailerStageUiState
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.LoadingState
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.components.PlezyIconButton
import com.edde746.plezy.ui.icons.PlebzGlyphs
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.image.LogoRecolour
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.navigation.PlebzHidePlace
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.settings.RowsPageContent
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.theme.PlebzCinema
import kotlinx.coroutines.delay

/** Plebz: what the stage's controls do. */
internal class TrailerStageIntents(
    val next: () -> Unit,
    val previous: () -> Unit,
    val togglePause: () -> Unit,
    val openTitle: () -> Unit,
    val chooseAgain: () -> Unit,
)

/**
 * Plebz: Explore's trailer stage (Plebz 2.x's): first its questions, as a page of setting rows, then one trailer after
 * another, full screen. The trailer plays under this screen (on the video plane: the screen draws no ground while it
 * plays) and stops when the screen goes ([PlebzTrailerStageStore.hidden]).
 */
@Composable
internal fun PlebzTrailerStageScreen(app: AppSession) {
    val store = remember(app) { app.plebzTrailerStage(Route.PlebzTrailerStage) } ?: return
    val state by store.state.collectAsState()
    DisposableEffect(store) {
        store.shown()
        onDispose { store.hidden() }
    }
    PlebzHidePlace(true)
    val intents = remember(store) {
        TrailerStageIntents(store::next, store::previous, store::togglePause, store::openTitle, store::chooseAgain)
    }
    when (state.phase) {
        TrailerStagePhase.SETUP -> Box(Modifier.fillMaxSize().background(LocalPlezyColors.current.background)) {
            RowsPageContent(app, Route.PlebzTrailerStage, null, store.setup, beside = false, restore = true)
        }
        TrailerStagePhase.STAGE -> PlebzCinema { TrailerStage(state, intents) }
    }
}

/**
 * Plebz: the stage itself, as a player: the controls (the title's name and facts on top, the trailer's progress and
 * the buttons at the foot) fade out [CONTROLS_MILLIS] after the last key while a trailer plays. With them out of sight
 * Right is the next trailer and Left the one before, OK (or Up, Down) brings them back; the media keys work either way.
 * While a trailer opens a cover hides the picture: black, the title's backdrop dimmed, its name; at the evening's end
 * the cover says so with the report and offers Choose again. A tap shows or hides the controls.
 */
@Composable
internal fun TrailerStage(state: TrailerStageUiState, intents: TrailerStageIntents, modifier: Modifier = Modifier) {
    val stage = remember { FocusRequester() }
    val playButton = remember { FocusRequester() }
    val endButton = remember { FocusRequester() }
    var controls by remember { mutableStateOf(true) }
    var touched by remember { mutableIntStateOf(0) }
    val ended = state.end != null
    // While a trailer opens its cover stands alone (with its name); the controls come back as it plays.
    val shown = controls && !ended && !state.switching
    LaunchedEffect(shown, touched, state.playing) {
        if (shown && state.playing) {
            delay(CONTROLS_MILLIS)
            controls = false
        }
    }
    LaunchedEffect(shown, ended) {
        // The focus goes with what can take it: the buttons, the end's Choose again, else the stage for its keys.
        runCatching {
            when {
                ended -> endButton.requestFocus()
                shown -> playButton.requestFocus()
                else -> stage.requestFocus()
            }
        }
    }
    Box(
        modifier
            .fillMaxSize()
            .testTag("plebz.trailerStage")
            .layoutProbe("trailerStage", reportsFocus = false)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                touched++
                when (event.key) {
                    Key.MediaNext -> intents.next().let { true }
                    Key.MediaPrevious -> intents.previous().let { true }
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> intents.togglePause().let { true }
                    else -> if (shown || ended) {
                        false
                    } else {
                        when (event.key) {
                            Key.DirectionRight -> intents.next().let { true }
                            Key.DirectionLeft -> intents.previous().let { true }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.DirectionUp, Key.DirectionDown -> {
                                controls = true
                                true
                            }
                            else -> false
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures {
                    touched++
                    controls = !controls
                }
            }
            .focusRequester(stage)
            .focusable(),
    ) {
        val card = state.card
        if (state.switching || ended || card == null) StageCover(state, intents, endButton)
        AnimatedVisibility(shown && card != null, Modifier.fillMaxSize(), enter = fadeIn(tween(FADE_MILLIS)), exit = fadeOut(tween(FADE_MILLIS))) {
            if (card != null) StageControls(state, card, intents, playButton)
        }
    }
}

/** The title's name and facts over a top shade, and the trailer's progress and the buttons over a foot shade. */
@Composable
private fun StageControls(state: TrailerStageUiState, card: MediaCardUi, intents: TrailerStageIntents, playButton: FocusRequester) {
    val margin = LocalPlezyDimens.current.screenPadding
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = SHADE), Color.Transparent)))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(start = margin, end = margin, top = 24.dp, bottom = 48.dp),
        ) {
            StageTitle(card)
            stageFacts(card)?.let { facts ->
                Spacer(Modifier.height(8.dp))
                Text(
                    facts,
                    Modifier.layoutProbe("trailerStage.facts", reportsFocus = false),
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = SHADE))))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(start = margin, end = margin, top = 48.dp, bottom = 24.dp),
        ) {
            StageProgress(state)
            Spacer(Modifier.height(14.dp))
            StageButtons(state, intents, playButton)
        }
    }
}

/** The title's clear logo, else its name. */
@Composable
private fun StageTitle(card: MediaCardUi) {
    val name = @Composable {
        Text(
            card.title,
            Modifier.layoutProbe("trailerStage.title", reportsFocus = false),
            style = MaterialTheme.typography.displaySmall.copy(fontSize = 28.sp, fontWeight = FontWeight.Bold),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    // Plebz: TMDB's logo where the library had none.
    val logo = card.plebzTmdbFilled().logo ?: return name()
    RemoteImage(
        logo,
        contentDescription = card.title,
        modifier = Modifier.widthIn(max = 300.dp).fillMaxWidth().heightIn(max = 72.dp).height(72.dp),
        contentScale = ContentScale.Fit,
        alignment = Alignment.BottomStart,
        error = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomStart) { name() } },
        logo = LogoRecolour.TITLE,
    )
}

/** The title's facts with its genres after them: with several genres chosen, which one this is is the point. */
private fun stageFacts(card: MediaCardUi): String? {
    val genres = card.plebzPanel?.genres.orEmpty().take(3).joinToString(", ").ifEmpty { null }
    return listOfNotNull(card.facts, genres).joinToString(" · ").ifEmpty { null }
}

/** The trailer's progress: a thin bar, the position at its start and what is left at its end. */
@Composable
private fun StageProgress(state: TrailerStageUiState) {
    val duration = state.durationSeconds ?: return
    val position = state.positionSeconds.coerceIn(0.0, duration)
    Column(Modifier.fillMaxWidth().layoutProbe("trailerStage.progress", reportsFocus = false)) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.28f))) {
            Box(Modifier.fillMaxWidth((position / duration).toFloat()).height(4.dp).background(Color.White))
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTimecode(position), color = Color.White.copy(alpha = 0.82f), fontSize = 12.sp)
            Text("−" + formatTimecode(duration - position), color = Color.White.copy(alpha = 0.82f), fontSize = 12.sp)
        }
    }
}

/**
 * Previous, Play/Pause, Next, Open the title and Choose again: worded pills where they fit (the stage is somewhere else
 * to go, and an unlabelled film strip was not read as one), glyphs alone on an upright phone.
 */
@Composable
private fun StageButtons(state: TrailerStageUiState, intents: TrailerStageIntents, playButton: FocusRequester) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < COMPACT_WIDTH
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val play = if (state.playing) PlezyIcons.Pause else PlezyIcons.PlayArrow
            val playLabel = if (state.playing) T.common.pause else T.common.play
            StageButton(T.trailerStage.previousTrailer, PlezyIcons.SkipPrevious, intents.previous, compact, "trailerStage.previous")
            StageButton(playLabel, play, intents.togglePause, compact, "trailerStage.play", Modifier.focusRequester(playButton))
            StageButton(T.trailerStage.nextTrailer, PlezyIcons.SkipNext, intents.next, compact, "trailerStage.next")
            StageButton(T.trailerStage.openDetail, PlebzGlyphs.InfoCircle, intents.openTitle, compact, "trailerStage.openTitle")
            StageButton(T.trailerStage.chooseAgain, PlezyIcons.Tune, intents.chooseAgain, compact, "trailerStage.chooseAgain")
        }
    }
}

@Composable
private fun StageButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    compact: Boolean,
    probe: String,
    modifier: Modifier = Modifier,
) {
    val tagged = modifier.testTag("plebz.$probe").layoutProbe(probe)
    if (compact) {
        PlezyIconButton(icon, label, onClick, tagged)
    } else {
        PlezyButton(label, onClick, tagged, style = ButtonStyle.SECONDARY, icon = icon)
    }
}

/**
 * What stands over the picture while there is none: black, the title's backdrop dimmed, a spinner and the title's name
 * while a trailer opens; the end of the evening with its report and Choose again once none is left.
 */
@Composable
private fun StageCover(state: TrailerStageUiState, intents: TrailerStageIntents, endButton: FocusRequester) {
    val card = state.card
    val end = state.end
    Box(Modifier.fillMaxSize().background(Color.Black).layoutProbe("trailerStage.cover", reportsFocus = false)) {
        val backdrop = card?.backdrops?.firstOrNull() ?: card?.artwork
        if (backdrop != null) {
            RemoteImage(backdrop, contentDescription = null, modifier = Modifier.fillMaxSize().alpha(COVER_BACKDROP), contentScale = ContentScale.Crop)
        }
        if (end != null) {
            Column(
                Modifier.align(Alignment.Center).padding(48.dp).layoutProbe("trailerStage.end", reportsFocus = false),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(end.title, color = Color.White, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(end.report, color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(28.dp))
                PlezyButton(
                    T.trailerStage.chooseAgain, intents.chooseAgain,
                    Modifier.focusRequester(endButton).testTag("plebz.trailerStage.endChooseAgain").layoutProbe("trailerStage.endChooseAgain"),
                    style = ButtonStyle.PRIMARY, icon = PlezyIcons.Tune,
                )
            }
        } else {
            LoadingState(Modifier.size(160.dp).align(Alignment.Center))
            card?.let {
                Text(
                    it.title,
                    Modifier
                        .align(Alignment.BottomStart)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(LocalPlezyDimens.current.screenPadding.coerceAtLeast(24.dp)),
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** How long the controls stay after the last key while a trailer plays. */
private const val CONTROLS_MILLIS = 4_000L

private const val FADE_MILLIS = 220

/** The shades behind the words, as Plebz 2.x's stage (78 % black). */
private const val SHADE = 0.78f

/** The cover's backdrop, dimmed as Plebz 2.x's (35 %). */
private const val COVER_BACKDROP = 0.35f

/** Narrower than this (an upright phone) the buttons are their glyphs alone. */
private val COMPACT_WIDTH = 600.dp
