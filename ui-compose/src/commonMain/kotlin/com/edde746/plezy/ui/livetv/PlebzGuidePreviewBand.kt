package com.edde746.plezy.ui.livetv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.format.clockTime
import com.edde746.plezy.strings.T
import com.edde746.plezy.livetv.LiveTvProgram
import com.edde746.plezy.livetv.scopeKey
import com.edde746.plezy.ui.adaptive.LocalWindowSize
import com.edde746.plezy.ui.components.PlezyIconButton
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.player.plebzPreviewBox
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.theme.PlezyColors

/**
 * Plebz: whether a phone's or a tablet's guide shows the preview band ([PlebzGuidePreviewBand]): a phone held upright
 * and a tablet either way up (Plebz 2.x, the user's call 2026-12-20). A phone on its side keeps the bare grid; its tune
 * opens the player ([AppSession.tuneFromGuide] finds no box).
 */
@Composable
internal fun plebzGuideShowsBand(app: AppSession): Boolean {
    if (!app.guidePreview) return false
    val size by LocalWindowSize.current
    val shortest = minOf(size.width, size.height)
    return shortest >= TABLET_SHORTEST || size.height >= size.width
}

/**
 * Plebz: a phone's or a tablet's preview band over the guide, as Plebz 2.x's: the picture, where the first tap on a
 * channel plays it ([AppSession.tuneFromGuide]), with its channel and what airs on it beside or under it, and the
 * full-screen button; a tap on the picture or the button (or a second tap on the channel) puts it on the whole screen.
 * [airing]: what a channel (its scope key) airs now, from the guide. The picture is the app's video plane, drawn over
 * the page in the box ([plebzPreviewBox]), so nothing is laid over it: the words stand beside it.
 * Harness names: `guide.band`, `guide.band.fullscreen`.
 */
@Composable
internal fun PlebzGuidePreviewBand(
    app: AppSession,
    airing: (String) -> LiveTvProgram?,
    use24HourClock: Boolean,
    modifier: Modifier = Modifier,
) {
    val previewing by app.previewing.collectAsState()
    val active by app.player.collectAsState()
    val channel = if (previewing && active != null) app.previewChannel() else null
    val colors = LocalPlezyColors.current
    val shape = MaterialTheme.shapes.medium
    val pad = LocalPlezyDimens.current.screenPadding
    val full = { app.promotePreview() }
    BoxWithConstraints(modifier.fillMaxWidth().padding(start = pad, end = pad, bottom = 8.dp).layoutProbe("guide.band", reportsFocus = false)) {
        val windowHeight = LocalWindowSize.current.value.height
        // Upright, the picture spans the width with its words under it; on a wide window it takes a share of the height
        // and the words stand beside it.
        val wide = maxWidth * 9 / 16 > windowHeight * WIDE_SHARE
        val pictureHeight: Dp = if (wide) windowHeight * WIDE_SHARE else maxWidth * 9 / 16
        val picture: @Composable (Modifier) -> Unit = { box ->
            Box(
                box
                    .plebzPreviewBox()
                    .clip(shape)
                    .background(colors.surface)
                    .clickable(enabled = channel != null, onClickLabel = T.videoControls.fullscreenButton) { full() },
                contentAlignment = Alignment.Center,
            ) {
                if (channel == null) Text(T.plebzLiveTv.previewHint, style = MaterialTheme.typography.bodyMedium, color = PlezyColors.TextMuted)
            }
        }
        val words: @Composable (Modifier) -> Unit = { box ->
            Row(box, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    if (channel != null) {
                        Text(channel.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        airing(channel.scopeKey)?.let { program ->
                            val end = program.endsAt
                            val line = if (end == null) program.title else "${program.title} · ${T.plebzLiveTv.previewUntil(time = clockTime(end, use24HourClock))}"
                            Text(line, style = MaterialTheme.typography.bodySmall, color = PlezyColors.TextMuted, maxLines = if (wide) 3 else 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (channel != null) {
                    PlezyIconButton(PlezyIcons.Fullscreen, T.videoControls.fullscreenButton, { full() }, Modifier.layoutProbe("guide.band.fullscreen"))
                }
            }
        }
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                picture(Modifier.height(pictureHeight).width(pictureHeight * 16 / 9))
                words(Modifier.weight(1f).height(pictureHeight))
            }
        } else {
            Column {
                picture(Modifier.fillMaxWidth().height(pictureHeight))
                // Upright, the words' line only while a channel plays: empty, it left too much air above the time
                // choices (the user's call 2026-12-20).
                if (channel != null) words(Modifier.fillMaxWidth().padding(top = 4.dp).height(BAND_WORDS_HEIGHT))
            }
        }
    }
}

/**
 * Plebz: a phone turned on its side while its band previews puts the picture on the whole screen (Plebz 2.x): the band
 * goes with the turn, and the picture would otherwise stop.
 */
@Composable
internal fun PlebzPreviewFollowsTurn(app: AppSession, band: Boolean) {
    val current by rememberUpdatedState(band)
    LaunchedEffect(band) {
        if (!current && app.guidePreview && app.previewChannel() != null) app.promotePreview()
    }
}

/** Plebz: a tablet's shortest side (dp): its guide keeps the band either way up. */
private val TABLET_SHORTEST = 600.dp

/** Plebz: the share of a wide window's height the band's picture takes. */
private const val WIDE_SHARE = 0.36f

/** Plebz: the line under an upright band's picture. */
private val BAND_WORDS_HEIGHT = 40.dp
