package com.edde746.plezy.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.browse.PlebzSeriesSummaries

/** Plebz: the series' descriptions ([PlebzSeriesSummaries]), provided once for the app; null in tests and previews. */
val LocalPlebzSeriesSummaries = staticCompositionLocalOf<PlebzSeriesSummaries?> { null }

/**
 * This card with its series' description where the episode has none, and whether that answer is in (or none is needed):
 * the spotlight's words wait for it and show all at once. Only for the one card in focus: each series is a request.
 */
@Composable
fun MediaCardUi.plebzSeriesFilledSettled(): Pair<MediaCardUi, Boolean> {
    val service = LocalPlebzSeriesSummaries.current
    val ref = plebzSeries
    if (service == null || ref == null || summary != null) return this to true
    var answer by remember(service, ref) { mutableStateOf(service.known(ref)) }
    LaunchedEffect(service, ref) {
        if (answer == null) answer = service.resolve(ref)
    }
    val found = answer ?: return this to false
    return (if (found.text == null) this else copy(summary = found.text)) to true
}
