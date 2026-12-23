package com.edde746.plezy.ui.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.edde746.plezy.catalog.CatalogItem
import com.edde746.plezy.presentation.catalog.CatalogDetailStore
import com.edde746.plezy.presentation.catalog.CatalogDetailUiState
import com.edde746.plezy.ui.catalog.CatalogDetailIntents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/**
 * Plebz: a library title's info button carries what Explore's carries (the user's call 2026-12-20): overview, background,
 * every rating side by side, facts, crew, tags and links. The page finds the title's Explore entry ([find], Plex
 * Discover's) once it has settled and keeps its detail ([open]) while it shows; without one the button keeps the
 * overview alone.
 */
internal class PlebzLibraryInfo(
    val find: suspend () -> CatalogItem?,
    val open: (CatalogItem, CoroutineScope) -> PlebzCatalogInfo,
)

/** An Explore entry's detail as the info sheet reads it, and what lets it go. */
internal class PlebzCatalogInfo(
    val state: StateFlow<CatalogDetailUiState>,
    val intents: CatalogDetailIntents,
    val release: () -> Unit,
) {
    companion object {
        /** [store]'s detail: its links and spoiler tags; the stage's other actions are the library page's own. */
        fun of(store: CatalogDetailStore) = PlebzCatalogInfo(
            store.state,
            CatalogDetailIntents(
                toggleWatchlist = {},
                request = {},
                playTrailer = {},
                openLink = store::openLink,
                revealSpoilerTags = store::revealSpoilerTags,
                messageShown = store::messageShown,
                openItem = {},
                openCopy = {},
                openPerson = {},
                back = null,
            ),
            store::release,
        )
    }
}

/** [info]'s Explore detail once the page is [ready] and the title has an Explore entry; null meanwhile or without one. */
@Composable
internal fun rememberPlebzLibraryInfo(info: PlebzLibraryInfo?, ready: Boolean): PlebzCatalogInfo? {
    val scope = rememberCoroutineScope()
    var held by remember(info) { mutableStateOf<PlebzCatalogInfo?>(null) }
    LaunchedEffect(info, ready) {
        if (info == null || !ready || held != null) return@LaunchedEffect
        val item = info.find() ?: return@LaunchedEffect
        held = info.open(item, scope)
    }
    DisposableEffect(held) {
        val current = held
        onDispose { current?.release?.invoke() }
    }
    return held
}
