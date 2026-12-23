package com.edde746.plezy.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.edde746.plezy.format.formatTimecode
import com.edde746.plezy.input.PlayerCommand
import com.edde746.plezy.presentation.player.EndCardHeading
import com.edde746.plezy.presentation.player.EndCardUi
import com.edde746.plezy.presentation.player.PlayerPrompt
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.PlezyColors
import kotlin.math.roundToInt

/**
 * Plebz: the up-next panel (Plebz 2.x's "Als nächstes"): a card at the trailing edge, centred top to bottom, a third
 * of the player wide (280 to 460 dp); on a phone lower than 520 dp a smaller one in the bottom trailing corner. "Up
 * next", the series, the episode's code and name, its still, its summary (none with spoilers hidden), then Play, which
 * counts down at the file's end ("Next episode in 5 s", its fill growing), over Close. Play carries the prompt's focus
 * ([PlayerFocus.prompt]): the player gives it as the panel comes up. Harness names `player.upNext.panel`,
 * `player.upNext.play`, `player.upNext.close`.
 */
@Composable
internal fun UpNextPanel(prompt: PlayerPrompt, focus: PlayerFocus, onCommand: (PlayerCommand) -> Unit, modifier: Modifier = Modifier) {
    val panel = prompt.panel ?: return
    val tv = rememberPlayerMetrics().tv
    val typography = MaterialTheme.typography
    val countdown = prompt.progress
    val fill by animateFloatAsState(
        countdown ?: 0f,
        if (countdown == null) snap() else tween(100, easing = LinearEasing),
        label = "upNextPanel",
    )
    BoxWithConstraints(modifier.fillMaxSize()) {
        val compact = !tv && maxHeight < 520.dp
        val width = if (compact) (maxWidth * 0.46f).coerceIn(280.dp, 380.dp) else (maxWidth * 0.34f).coerceIn(280.dp, 460.dp)
        val placement = if (compact) {
            Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 88.dp)
        } else {
            Modifier.align(Alignment.CenterEnd).padding(end = if (tv) 48.dp else 24.dp)
        }
        Surface(
            // The arrows walk its two buttons and never leave it: the video behind has nothing to focus.
            placement.width(width).keepsFocus().layoutProbe("player.upNext.panel", reportsFocus = false),
            shape = PanelShape,
            color = PlezyColors.Surface,
            contentColor = PlezyColors.OnVideo,
        ) {
            Column(Modifier.padding(if (tv) 20.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    T.plebzPlayer.upNext,
                    style = if (tv) typography.labelLarge else typography.labelMedium,
                    color = PlezyColors.OnVideoMuted,
                    maxLines = 1,
                )
                panel.seriesTitle?.let {
                    Text(it, style = typography.titleSmall.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    listOfNotNull(prompt.lead, prompt.text).joinToString(""),
                    style = if (tv) typography.titleLarge else typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!compact) {
                    prompt.imageUrl?.let { url ->
                        RemoteImage(
                            url,
                            contentDescription = null,
                            modifier = Modifier.padding(top = 8.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(StillShape),
                        )
                    }
                    panel.summary?.let {
                        Text(
                            it,
                            Modifier.padding(top = 8.dp),
                            style = typography.bodyMedium,
                            color = PlezyColors.OnVideoMuted,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                // On TV the two buttons share a row, half the panel each (user's call); elsewhere they stack.
                val play = @Composable { button: Modifier ->
                    PlezyButton(
                        prompt.secondsLeft?.let { T.plebzPlayer.nextIn(it.toString()) } ?: T.plebzPlayer.play,
                        onClick = { onCommand(PlayerCommand.NextEpisode) },
                        modifier = button.focusRequester(focus.prompt).layoutProbe("player.upNext.play"),
                        style = ButtonStyle.PRIMARY,
                        icon = if (tv) null else PlezyIcons.PlayArrow,
                        progress = if (countdown != null) fill else null,
                        countdown = true,
                        grows = false,
                    )
                }
                val close = @Composable { button: Modifier ->
                    PlezyButton(
                        T.plebzPlayer.close,
                        onClick = { onCommand(PlayerCommand.Back) },
                        modifier = button.layoutProbe("player.upNext.close"),
                        style = ButtonStyle.SECONDARY,
                        grows = false,
                    )
                }
                if (tv) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        play(Modifier.weight(1f))
                        close(Modifier.weight(1f))
                    }
                } else {
                    play(Modifier.fillMaxWidth())
                    close(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Plebz: where the end card's picture box sits (in the root's coordinates), for the video to move into. */
@Stable
internal class EndCardPicture {
    var box by mutableStateOf<Rect?>(null)
    var open by mutableStateOf(false)
}

/**
 * Plebz: the video moves into the end card's box while it is open ([EndCardPicture]) and back to full screen as it
 * closes, over [END_CARD_MOVE_MILLIS] (Plebz 2.x: 320 ms). The picture itself shrinks: the video view is laid out at
 * the box, not scaled.
 */
internal fun Modifier.plebzEndCardPicture(picture: EndCardPicture): Modifier = composed {
    val shrink = remember { Animatable(0f) }
    val open = picture.open && picture.box != null
    LaunchedEffect(open) { shrink.animateTo(if (open) 1f else 0f, tween(END_CARD_MOVE_MILLIS)) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    this
        .onGloballyPositioned { origin = it.positionInRoot() }
        .layout { measurable, constraints ->
            val t = shrink.value
            val box = picture.box
            if (t <= 0f || box == null || !constraints.hasBoundedWidth || !constraints.hasBoundedHeight) {
                val placeable = measurable.measure(constraints)
                return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            val fullWidth = constraints.maxWidth
            val fullHeight = constraints.maxHeight
            val width = lerp(fullWidth.toFloat(), box.width, t).roundToInt().coerceAtLeast(1)
            val height = lerp(fullHeight.toFloat(), box.height, t).roundToInt().coerceAtLeast(1)
            val x = lerp(0f, box.left - origin.x, t).roundToInt()
            val y = lerp(0f, box.top - origin.y, t).roundToInt()
            val placeable = measurable.measure(Constraints.fixed(width, height))
            layout(fullWidth, fullHeight) { placeable.place(x, y) }
        }
}

/**
 * Plebz: the end card (Plebz 2.x's "Endkarte"), the whole player: on the left "Now playing" over the picture, shrunk
 * into its box ([plebzEndCardPicture]), and the time it has left; on the right the next episode, or the suggestion
 * when nothing follows ("Similar series", "Similar film"): its still, the series, its name and code, its facts and
 * summary, then its buttons: Play ("Starts in 5 s" while the end counts down, its fill growing; Details for a
 * suggestion), Credits (the picture back to full screen) and Exit. The ground is the surface colour with the box left
 * open for the video beneath. The primary button carries the prompt's focus. Harness names `player.endCard`,
 * `player.endCard.play`, `player.endCard.credits`, `player.endCard.exit`.
 */
@Composable
internal fun EndCard(card: EndCardUi, picture: EndCardPicture, focus: PlayerFocus, onCommand: (PlayerCommand) -> Unit, modifier: Modifier = Modifier) {
    val tv = rememberPlayerMetrics().tv
    val typography = MaterialTheme.typography
    val ground = PlezyColors.Surface
    val countdown = card.progress
    val fill by animateFloatAsState(
        countdown ?: 0f,
        if (countdown == null) snap() else tween(100, easing = LinearEasing),
        label = "endCard",
    )
    var cardOrigin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { cardOrigin = it.positionInRoot() }
            .drawBehind {
                val box = picture.box
                val origin = cardOrigin
                if (box == null) {
                    drawRect(ground)
                } else {
                    // The box stays open: the video plays beneath it.
                    clipRect(box.left - origin.x, box.top - origin.y, box.right - origin.x, box.bottom - origin.y, ClipOp.Difference) {
                        drawRect(ground)
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f))))
                    }
                }
            }
            .keepsFocus()
            .layoutProbe("player.endCard", reportsFocus = false),
    ) {
        val margin = maxWidth * 0.05f
        val headingTop = maxHeight * 0.07f
        val boxTop = maxHeight * 0.13f
        Row(
            Modifier.fillMaxSize().padding(start = margin, end = margin, top = headingTop),
            horizontalArrangement = Arrangement.spacedBy(margin),
        ) {
            // Now playing, the picture's box and the time left.
            Column(Modifier.weight(1f)) {
                Text(T.plebzPlayer.nowPlaying, style = typography.labelLarge, color = PlezyColors.OnVideoMuted, maxLines = 1)
                Spacer(Modifier.height(boxTop - headingTop - 20.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .onGloballyPositioned { picture.box = it.boundsInRoot() }
                        .layoutProbe("player.endCard.picture", reportsFocus = false),
                )
                Text(
                    T.plebzPlayer.remaining(formatTimecode(card.remainingSeconds)),
                    Modifier.padding(top = 12.dp),
                    style = typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = PlezyColors.OnVideoMuted,
                    maxLines = 1,
                )
            }
            // The next episode, or the suggestion.
            Column(Modifier.weight(1f)) {
                Text(
                    when (card.heading) {
                        EndCardHeading.UP_NEXT -> T.plebzPlayer.upNext
                        EndCardHeading.SIMILAR_SERIES -> T.plebzPlayer.similarSeries
                        EndCardHeading.SIMILAR_FILM -> T.plebzPlayer.similarFilm
                    },
                    style = typography.labelLarge,
                    color = PlezyColors.OnVideoMuted,
                    maxLines = 1,
                )
                Spacer(Modifier.height(boxTop - headingTop - 20.dp))
                card.imageUrl?.let { url ->
                    RemoteImage(
                        url,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxWidth(if (tv) 0.8f else 0.6f)
                            .heightIn(max = this@BoxWithConstraints.maxHeight * 0.36f)
                            .aspectRatio(16f / 9f)
                            .clip(StillShape)
                            .background(Color.Black.copy(alpha = 0.3f)),
                    )
                }
                card.seriesTitle?.let {
                    Text(
                        it,
                        Modifier.padding(top = 16.dp),
                        style = typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    listOfNotNull(card.code, card.title).joinToString(" · "),
                    Modifier.padding(top = if (card.seriesTitle == null) 16.dp else 2.dp),
                    style = if (tv) typography.headlineSmall else typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                card.facts?.let {
                    Text(it, Modifier.padding(top = 4.dp), style = typography.bodyMedium, color = PlezyColors.OnVideoMuted, maxLines = 1)
                }
                card.summary?.let {
                    Text(
                        it,
                        Modifier.padding(top = 8.dp),
                        style = typography.bodyMedium,
                        color = PlezyColors.OnVideoMuted,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (card.suggestion) {
                        PlezyButton(
                            T.plebzPlayer.details,
                            onClick = { onCommand(PlayerCommand.EndCardDetails) },
                            modifier = Modifier.focusRequester(focus.prompt).layoutProbe("player.endCard.play"),
                            style = ButtonStyle.PRIMARY,
                            icon = PlezyIcons.Info,
                            grows = false,
                        )
                    } else {
                        PlezyButton(
                            card.secondsLeft?.let { T.plebzPlayer.startsIn(it.toString()) } ?: T.plebzPlayer.play,
                            onClick = { onCommand(PlayerCommand.NextEpisode) },
                            modifier = Modifier.focusRequester(focus.prompt).layoutProbe("player.endCard.play"),
                            style = ButtonStyle.PRIMARY,
                            icon = PlezyIcons.PlayArrow,
                            progress = if (countdown != null) fill else null,
                            countdown = true,
                            grows = false,
                        )
                    }
                    PlezyButton(
                        T.plebzPlayer.credits,
                        onClick = { onCommand(PlayerCommand.EndCardCredits) },
                        modifier = Modifier.layoutProbe("player.endCard.credits"),
                        style = ButtonStyle.SECONDARY,
                        grows = false,
                    )
                    PlezyButton(
                        T.plebzPlayer.exit,
                        onClick = { onCommand(PlayerCommand.Close) },
                        modifier = Modifier.layoutProbe("player.endCard.exit"),
                        style = ButtonStyle.SECONDARY,
                        grows = false,
                    )
                }
            }
        }
    }
}

/** Plebz: the still's rounding in the panel and on the end card. */
private val StillShape = RoundedCornerShape(16.dp)

/** Plebz: how long the picture takes to move into the end card's box and back (Plebz 2.x). */
private const val END_CARD_MOVE_MILLIS = 320

/** Plebz: a focus group the arrow keys can't leave (an exit is cancelled), so focus stays on its buttons. */
private fun Modifier.keepsFocus(): Modifier = focusProperties { onExit = { cancelFocusChange() } }.focusGroup()
