package com.edde746.plezy.presentation.browse

import com.edde746.plezy.format.formatDate
import com.edde746.plezy.format.formatDurationTextual
import com.edde746.plezy.format.versionResolutionLabel
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.MediaStreamKind
import com.edde746.plezy.model.formatContentRating
import com.edde746.plezy.model.formatEpisodeCode

import com.edde746.plezy.strings.T

/**
 * Plebz: the line of facts under the title in the TV spotlight, as Plebz 2.x writes it: an episode's number and air
 * date, else the year, then the kind (film or series), the certification, the running time and the rating, plain
 * words with dots between ("S1 E3 · 10. Dezember 2026 · 16 · 54 Min. · ★ 8.4"); null with none of them.
 */
fun MediaItem.plebzSpotlightFacts(): String? {
    val episode = kind == MediaKind.EPISODE
    val aired = originallyAvailableAt?.takeIf { episode && it.isNotBlank() }?.let { formatDate(it) }
    val facts = listOfNotNull(
        if (episode) formatEpisodeCode(parentIndex, index) else null,
        aired ?: year?.toString(),
        // Plebz: the kind word after the year and a series' running time per episode, as Plebz 2.x's spotlight.
        when (kind) {
            MediaKind.MOVIE -> T.discover.movie
            MediaKind.SHOW -> T.discover.tvShow
            else -> null
        },
        contentRating?.let(::formatContentRating)?.takeIf { it.isNotEmpty() },
        durationMs?.takeIf { it > 0 && (episode || kind == MediaKind.MOVIE || kind == MediaKind.SHOW) }?.let(::formatDurationTextual),
        rating?.takeIf { it > 0 }?.let { "★ ${formatRating(it)}" },
    )
    // The kind word alone says nothing: no line.
    return facts.takeIf { it.size > 1 || (it.size == 1 && kind != MediaKind.MOVIE && kind != MediaKind.SHOW) }?.joinToString(SPOTLIGHT_SEPARATOR)
}

/**
 * Plebz: structured facts and credits for the TV right-hand detail panel (Plebz 2.x's `OckerDetailPanel`): year, kind,
 * content rating, running time, edition, rating, up to two genres, and director/studio/cast credits where present on
 * the item. The dynamic range is the one that plays, with the "Disable Dolby Vision" switch as [dolbyVisionDisabled] says.
 */
fun MediaItem.plebzPanelDetails(dolbyVisionDisabled: Boolean = false): PlebzPanelDetails {
    val episode = kind == MediaKind.EPISODE
    val episodeSubtitle = if (episode) {
        val code = formatEpisodeCode(parentIndex, index)
        val show = grandparentTitle?.takeIf { it.isNotBlank() }
        listOfNotNull(show, code).joinToString(SPOTLIGHT_SEPARATOR).ifEmpty { null }
    } else {
        null
    }
    val kindLabel = when (kind) {
        MediaKind.MOVIE -> T.discover.movie
        MediaKind.SHOW -> T.discover.tvShow
        else -> null
    }
    // The mean of the item's scores, as its detail page shows it (Plebz 2.x's "Bewertungen zusammenfassen").
    val score = com.edde746.plezy.presentation.ratings.plebzAverageScore(ratings.orEmpty(), rating)?.let { "★ ${formatRating(it)}" }
    val version = mediaVersions?.firstOrNull()
    val resolution = version?.let { versionResolutionLabel(it.videoResolution, it.width, it.height) }
    val videoStream = version?.parts?.firstNotNullOfOrNull { part -> part.streams.firstOrNull { it.kind == MediaStreamKind.VIDEO } }
    val dynamicRange = when {
        videoStream == null -> null
        videoStream.playsDolbyVision(dolbyVisionDisabled) -> "DV"
        videoStream.hdr10Plus -> "HDR10+"
        videoStream.hdr || videoStream.dolbyVision -> "HDR"
        else -> null
    }
    val qualityBadge = listOfNotNull(resolution, dynamicRange).joinToString(SPOTLIGHT_SEPARATOR).ifEmpty { null }
    return PlebzPanelDetails(
        subtitle = episodeSubtitle,
        year = year?.toString(),
        kindLabel = kindLabel,
        contentRating = contentRating?.let(::formatContentRating)?.takeIf { it.isNotEmpty() },
        runtime = durationMs?.takeIf { it > 0 && kind != MediaKind.ARTIST }?.let(::formatDurationTextual),
        edition = editionTitle?.trim()?.takeIf { it.isNotEmpty() },
        ratingText = score,
        qualityBadge = qualityBadge,
        genres = if (episode) emptyList() else genres.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.take(3),
        directors = directors.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.take(3),
        studio = studio?.trim()?.takeIf { it.isNotEmpty() },
        cast = roles.orEmpty().map { it.tag.trim() }.filter { it.isNotEmpty() }.take(3),
    )
}

private const val SPOTLIGHT_SEPARATOR = " · "
