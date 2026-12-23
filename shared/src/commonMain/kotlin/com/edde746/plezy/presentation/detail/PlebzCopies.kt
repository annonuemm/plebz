package com.edde746.plezy.presentation.detail

import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.ServerId
import com.edde746.plezy.model.compareLibraryCopies
import com.edde746.plezy.model.libraryCopyQualityLabel
import com.edde746.plezy.presentation.navigation.Route

/**
 * Plebz: one library copy of the title a detail page shows, in its Fassungen menu: the library (else the server) it
 * sits in, its best quality and, under a library name, the server. [current] marks the copy the page shows; picking
 * another opens [route] in the page's place (the user's call, 2026-12-20: nothing starts playing).
 */
data class PlebzCopyUi(
    val key: String,
    val title: String,
    val subtitle: String?,
    val current: Boolean,
    val route: Route.MediaDetail?,
)

/**
 * The menu's entries for [shown] and the copies a lookup [found] (which may or may not hold [shown] itself), best
 * quality first; empty unless there is a copy besides the shown one.
 */
fun plebzCopyEntries(shown: MediaItem, found: List<MediaItem>): List<PlebzCopyUi> {
    val others = found.filter { it.globalKey != shown.globalKey }.distinctBy { it.globalKey }
    if (others.isEmpty()) return emptyList()
    val own = found.firstOrNull { it.globalKey == shown.globalKey }?.let { fetched ->
        // The page's item knows its versions; the lookup's may not.
        if (fetched.mediaVersions.isNullOrEmpty()) fetched.copy(mediaVersions = shown.mediaVersions) else fetched
    } ?: shown
    return (others + own).sortedWith(::compareLibraryCopies).map { copy ->
        val library = copy.libraryTitle
        PlebzCopyUi(
            key = copy.globalKey,
            title = library ?: copy.serverName ?: copy.backend.dialect?.productName ?: "Plex",
            subtitle = listOfNotNull(libraryCopyQualityLabel(copy), copy.serverName.takeIf { library != null })
                .takeIf { it.isNotEmpty() }?.joinToString(" • "),
            current = copy.globalKey == shown.globalKey,
            route = ServerId.tryParse(copy.serverId)?.let { Route.MediaDetail(it, copy.id).seeded(copy) },
        )
    }
}
