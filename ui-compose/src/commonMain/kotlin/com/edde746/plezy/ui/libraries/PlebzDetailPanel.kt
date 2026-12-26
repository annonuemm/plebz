package com.edde746.plezy.ui.libraries

import com.edde746.plezy.ui.components.plebzSeriesFilledSettled
import com.edde746.plezy.ui.theme.LocalPlebzSignalAccent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.browse.PlebzPanelDetails
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.image.effectMillis
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.PlezyColors

/*
 * Plebz: Clean Material 3 Expressive right-hand preview card beside TV library grids (Variant B — Clean Tonal Card).
 * Never focusable: describes whichever poster holds focus in a borderless floating 24 dp tonal card with a sharp
 * full-bleed 16:9 image header, optional top-right quality badge and flush image-edge progress bar, 2-row Variant A
 * editorial facts (signal-accent star, delicate age badge, unclipped genres row), whole-line-clamped summary, and an
 * airy 2-column credits footer.
 */

@Composable
internal fun PlebzDetailPanel(
    card: MediaCardUi?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPlezyColors.current
    val cardShape = RoundedCornerShape(PANEL_CORNER)
    Box(
        modifier
            .width(PLEBZ_PANEL_WIDTH)
            .fillMaxHeight()
            .focusProperties { canFocus = false }
            .testTag("plebz.detailPanel")
            .layoutProbe("plebz.detailPanel", reportsFocus = false)
            .padding(end = PANEL_END_INSET, bottom = PANEL_FOOT),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(cardShape)
                .background(colors.surface, cardShape),
        ) {
            val fade = effectMillis(PANEL_FADE_MS)
            AnimatedContent(
                targetState = card,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = { fadeIn(tween(fade)) togetherWith fadeOut(tween(fade)) },
                contentKey = { it?.id },
                label = "plebzDetailPanel",
            ) { shown ->
                if (shown == null) {
                    Box(Modifier.fillMaxSize())
                } else {
                    // Plebz: the series' description where the episode has none.
                    DetailPanelBody(shown.plebzSeriesFilledSettled().first)
                }
            }
        }
    }
}

@Composable
private fun DetailPanelBody(card: MediaCardUi) {
    val colors = LocalPlezyColors.current
    val ink = PlezyColors.Text
    val details = card.plebzPanel
    val progress = card.progress?.toFloat()?.takeIf { it > 0f }?.coerceIn(0f, 1f)
    Column(Modifier.fillMaxSize()) {
        // 1. Sharp full-bleed 16:9 image clipped cleanly to the card's top 24 dp corners.
        val still = card.backdrops.firstOrNull() ?: card.artwork?.takeUnless { card.blurred }
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(colors.surfaceHigh),
        ) {
            if (still != null) {
                RemoteImage(
                    still,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            val badge = details?.qualityBadge
            if (!badge.isNullOrBlank()) {
                val highlight = badge.contains("4K", ignoreCase = true) ||
                    badge.contains("DV", ignoreCase = true) ||
                    badge.contains("HDR", ignoreCase = true)
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        // Plebz: under Light a light pill, as the place chip (the user's call 2026-12-17).
                        .background(if (colors.isDark) BADGE_SCRIM else colors.place, RoundedCornerShape(8.dp))
                        .border(1.dp, if (colors.isDark) Color.White.copy(alpha = 0.14f) else colors.placeBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        badge,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.2.sp,
                        ),
                        color = if (highlight) com.edde746.plezy.ui.theme.LocalPlebzSignalAccent.current else ink,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            if (progress != null) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .background(Color.White.copy(alpha = 0.18f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .background(LocalPlebzSignalAccent.current),
                    )
                }
            }
        }

        // 2. Clean padded editorial typography & credits body.
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = BODY_HORIZONTAL_PAD, end = BODY_HORIZONTAL_PAD, top = 14.dp, bottom = 16.dp),
        ) {
            Text(
                card.title,
                Modifier.testTag("plebz.detailPanel.title"),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 19.sp,
                    lineHeight = 22.sp,
                    letterSpacing = (-0.4).sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = details?.subtitle
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 14.sp),
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            PanelFactsBlock(card, details, resuming = progress != null)

            // Summary fills whatever height remains above credits, clamped to whole lines so none is cut in half.
            val summary = card.summary
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                if (!summary.isNullOrBlank()) {
                    val gap = 10.dp
                    val lineHeight = with(LocalDensity.current) { SUMMARY_LINE_HEIGHT.toDp() }
                    val lines = ((maxHeight - gap) / lineHeight).toInt().coerceAtLeast(0)
                    if (lines > 0) {
                        Text(
                            summary,
                            Modifier.padding(top = gap).testTag("plebz.detailPanel.summary"),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = SUMMARY_FONT_SIZE,
                                lineHeight = SUMMARY_LINE_HEIGHT,
                            ),
                            color = ink.copy(alpha = 0.76f),
                            maxLines = lines,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (details != null) PanelCredits(details)
        }
    }
}

@Composable
private fun PanelFactsBlock(
    card: MediaCardUi,
    details: PlebzPanelDetails?,
    resuming: Boolean,
) {
    val colors = LocalPlezyColors.current
    val ink = PlezyColors.Text
    if (details == null) {
        val fallback = card.facts ?: card.listMetadata ?: card.metadata
        if (!fallback.isNullOrBlank()) {
            Text(
                fallback,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = ink.copy(alpha = 0.78f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }
    val beforeBadge = listOfNotNull(details.year, details.kindLabel)
    val middleParts = listOfNotNull(details.runtime, details.edition)
    val ratingText = details.ratingText?.takeIf { it.isNotBlank() }
    val minutesLeftLabel = card.minutesLeft?.takeIf { resuming && it > 0 }?.let { T.discover.minutesLeft(it.toString()) }
    val row2Parts = buildList {
        if (details.genres.isNotEmpty()) add(details.genres.joinToString(" · "))
        if (minutesLeftLabel != null) add(minutesLeftLabel)
    }
    val hasRow1 = beforeBadge.isNotEmpty() || details.contentRating != null || middleParts.isNotEmpty() || ratingText != null
    if (!hasRow1 && row2Parts.isEmpty()) return

    val style = MaterialTheme.typography.bodySmall.copy(
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (hasRow1) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                var needsSep = false
                if (beforeBadge.isNotEmpty()) {
                    Text(
                        beforeBadge.joinToString(" · "),
                        style = style,
                        color = ink.copy(alpha = 0.86f),
                        maxLines = 1,
                        softWrap = false,
                    )
                    needsSep = true
                }
                val contentRating = details.contentRating
                if (contentRating != null) {
                    if (needsSep) PanelDot(style)
                    Box(
                        Modifier
                            .border(0.75.dp, ink.copy(alpha = 0.22f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.5.dp, vertical = 1.dp),
                    ) {
                        Text(
                            contentRating,
                            style = style.copy(fontSize = 9.sp, lineHeight = 11.sp),
                            color = ink.copy(alpha = 0.84f),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    needsSep = true
                }
                if (middleParts.isNotEmpty()) {
                    if (needsSep) PanelDot(style)
                    Text(
                        middleParts.joinToString(" · "),
                        Modifier.weight(1f, fill = false),
                        style = style,
                        color = ink.copy(alpha = 0.86f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    needsSep = true
                }
                if (ratingText != null) {
                    if (needsSep) PanelDot(style)
                    Text(
                        buildAnnotatedString {
                            if (ratingText.startsWith("★")) {
                                withStyle(SpanStyle(color = LocalPlebzSignalAccent.current)) { append("★") }
                                withStyle(SpanStyle(color = ink)) { append(ratingText.removePrefix("★")) }
                            } else {
                                withStyle(SpanStyle(color = ink)) { append(ratingText) }
                            }
                        },
                        style = style,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        if (row2Parts.isNotEmpty()) {
            Text(
                row2Parts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PanelDot(style: androidx.compose.ui.text.TextStyle) {
    Text("·", style = style, color = PlezyColors.Text.copy(alpha = 0.36f), maxLines = 1, softWrap = false)
}

@Composable
private fun PanelCredits(details: PlebzPanelDetails) {
    val lines = buildList {
        if (details.directors.isNotEmpty()) {
            val label = if (details.directors.size == 1) T.discover.director else T.discover.directors
            add(Triple(label, details.directors.joinToString(", "), 1))
        }
        details.studio?.takeIf { it.isNotBlank() }?.let { add(Triple(T.discover.studio, it, 1)) }
        if (details.cast.isNotEmpty()) add(Triple(T.discover.cast, details.cast.joinToString(", "), 2))
    }
    if (lines.isEmpty()) return
    val ink = PlezyColors.Text
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.07f)))
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for ((label, value, maxLines) in lines) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        label,
                        Modifier.width(CREDITS_LABEL_WIDTH),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 10.sp,
                            lineHeight = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = ink.copy(alpha = 0.44f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        value,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 10.sp,
                            lineHeight = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = ink.copy(alpha = 0.88f),
                        maxLines = maxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Plebz's detail panel slot width at 960 dp. */
internal val PLEBZ_PANEL_WIDTH = 276.dp

/** Gap between the grid column and the detail panel. */
internal val PLEBZ_PANEL_GUTTER = 24.dp

private val PANEL_CORNER = 24.dp
private val PANEL_END_INSET = 16.dp
private val PANEL_FOOT = 20.dp
private val BODY_HORIZONTAL_PAD = 16.dp
private val CREDITS_LABEL_WIDTH = 58.dp
private val BADGE_SCRIM = Color(0xC7111317)
private val SUMMARY_FONT_SIZE = 12.sp
private val SUMMARY_LINE_HEIGHT = 18.sp
private const val PANEL_FADE_MS = 180
