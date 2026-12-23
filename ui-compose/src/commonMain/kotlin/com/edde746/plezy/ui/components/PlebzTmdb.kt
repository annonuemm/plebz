package com.edde746.plezy.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.detail.DetailHeroUi
import com.edde746.plezy.tmdb.TmdbFillIn
import com.edde746.plezy.tmdb.TmdbFillInService
import com.edde746.plezy.tmdb.TmdbSubject

/** Plebz: the TMDB fill-in ([TmdbFillInService]), provided once for the app; null in tests and previews. */
val LocalPlebzTmdb = staticCompositionLocalOf<TmdbFillInService?> { null }

/**
 * What TMDB adds for [subject]: what is already known at once, else asked for. Null while unknown, when off, or for no
 * subject; looks again when the switch, the key or the cache changes.
 */
@Composable
fun plebzTmdbFillIn(subject: TmdbSubject?): TmdbFillIn? = plebzTmdbAnswer(subject).fill

/** What TMDB adds ([fill]) and whether its answer is in, or none is to be asked for ([settled]). */
private class TmdbAnswer(val fill: TmdbFillIn?, val settled: Boolean)

@Composable
private fun plebzTmdbAnswer(subject: TmdbSubject?): TmdbAnswer {
    val service = LocalPlebzTmdb.current ?: return TmdbAnswer(null, settled = true)
    if (subject == null) return TmdbAnswer(null, settled = true)
    val version by service.version.collectAsState()
    var found by remember(subject, version) { mutableStateOf(service.known(subject)) }
    LaunchedEffect(subject, version) {
        if (found == null && service.isEnabled) found = service.resolve(subject)
    }
    return TmdbAnswer(found, settled = found != null || !service.isEnabled)
}

/** This card with TMDB's logo and summary where the server had none (the summary only where it fits the title). */
@Composable
fun MediaCardUi.plebzTmdbFilled(): MediaCardUi = plebzTmdbFilledSettled().first

/**
 * [plebzTmdbFilled], and whether TMDB's answer is in (or none is needed): the spotlight waits for it, so its words
 * don't show the name first and the logo a moment later.
 */
@Composable
fun MediaCardUi.plebzTmdbFilledSettled(): Pair<MediaCardUi, Boolean> {
    val subject = plebzTmdb ?: return this to true
    if (logo != null && (summary != null || !subject.fillsSummary)) return this to true
    val answer = plebzTmdbAnswer(subject)
    val fill = answer.fill ?: return this to answer.settled
    val filledLogo = logo ?: Artwork.fixed(fill.logoUrl)
    val filledSummary = summary ?: fill.summary?.takeIf { subject.fillsSummary }
    return (if (filledLogo == logo && filledSummary == summary) this else copy(logo = filledLogo, summary = filledSummary)) to true
}

/** The detail hero with TMDB's logo where the server had none, and its summary where the server had none. */
@Composable
fun DetailHeroUi.plebzTmdbFilled(): DetailHeroUi {
    val subject = plebzTmdb ?: return this
    if (logo != null && (summary != null || !subject.fillsSummary)) return this
    val fill = plebzTmdbFillIn(subject) ?: return this
    val filledLogo = logo ?: Artwork.fixed(fill.logoUrl)
    val filledSummary = summary ?: fill.summary?.takeIf { subject.fillsSummary }
    return if (filledLogo == logo && filledSummary == summary) this else copy(logo = filledLogo, summary = filledSummary)
}

/** A catalog title's logo: its own, else TMDB's. */
@Composable
fun plebzCatalogLogo(own: String?, subject: TmdbSubject?): Artwork? =
    Artwork.fixed(own) ?: if (own.isNullOrEmpty()) Artwork.fixed(plebzTmdbFillIn(subject)?.logoUrl) else null
