package com.edde746.plezy.plex

import com.edde746.plezy.backend.MediaServerHttpException
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.ExternalIds
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.trackerprogress.ExternalIdIndexRead
import com.edde746.plezy.trackerprogress.TrackerContinueWatching
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * Plebz: what a tracker-led profile asks of a Plex server (port of Plebz 2.x's `plex_client/parts/external_id_index.dart`):
 * the ids of every film and series, and a series' episodes without their tracks.
 */
private const val INDEX_PAGE_SIZE = 500

/** How many pages one library is read in at most. */
private const val INDEX_PAGE_LIMIT = 100

/** How far before the last read's newest title a read of additions starts: a title of the same second is read twice, not missed. */
private const val ADDED_SINCE_OVERLAP = 60L

internal suspend fun PlexClient.fetchExternalIdIndexImpl(addedSince: Long?): ExternalIdIndexRead {
    if (addedSince != null) {
        readExternalIdIndex(addedSince - ADDED_SINCE_OVERLAP)?.let { return it }
        Log.i("PlexTrackerIndex") { "the server cannot list what was added since, reading it whole" }
    }
    return readExternalIdIndex(null)!!
}

/**
 * Every film and series library in pages ([INDEX_PAGE_SIZE] rows each: one listing of a big library ran past the
 * timeout on a slow server), or with [addedSince] only the titles added after it. Null when [addedSince] was asked and
 * the server didn't keep to it.
 */
private suspend fun PlexClient.readExternalIdIndex(addedSince: Long?): ExternalIdIndexRead? {
    val index = HashMap<String, ExternalIds>()
    var newest: Long? = null
    for (library in fetchLibrariesImpl()) {
        val type = when (library.kind) {
            MediaKind.MOVIE -> 1
            MediaKind.SHOW -> 2
            else -> continue
        }
        // `includeGuids` adds the `Guid` array; a legacy-agent library names its ids in the scalar `guid` instead.
        val path = "/library/sections/${library.id}/all"
        var start = 0
        for (page in 0 until INDEX_PAGE_LIMIT) {
            val query = buildMap<String, Any?> {
                put("type", type)
                put("includeGuids", 1)
                // Plex's "added after": the operator rides in the key.
                if (addedSince != null) put("addedAt>>", addedSince)
                putAll(plexPaginationParams(start, INDEX_PAGE_SIZE))
            }
            val response = try {
                getWithFailover(path, query)
            } catch (e: MediaServerHttpException) {
                val status = e.statusCode ?: 0
                if (addedSince != null && status in 400..499) return null
                throw e
            }
            val container = response.data.mediaContainer()
            val rows = container?.get("Metadata") as? JsonArray ?: break
            for (row in rows) {
                if (row !is JsonObject) continue
                val added = row["addedAt"].flexLong()
                // A title from before the cut: the server ignored the filter and is listing the library whole.
                if (addedSince != null && added != null && added < addedSince) return null
                if (added != null && (newest == null || added > newest)) newest = added
                val key = row["ratingKey"].scalarString()?.takeIf { it.isNotEmpty() } ?: continue
                val ids = ExternalIds.fromGuids(row["Guid"] as? JsonArray).fillFrom(ExternalIds.fromLegacyPlexGuid(row["guid"].stringOrNull()))
                if (ids.hasCatalogIds) index[key] = ids
            }
            start += rows.size
            val total = container["totalSize"].flexInt()
            // A short page is the last; a longer one means the server ignored the paging and answered whole.
            if (rows.size != INDEX_PAGE_SIZE || (total != null && start >= total)) break
        }
    }
    return ExternalIdIndexRead(index, complete = addedSince == null, newest = newest)
}

/** A series' episodes without their audio and subtitle tracks: the numbers are all a next episode needs. */
internal suspend fun PlexClient.fetchEpisodesWithoutStreamsImpl(seriesId: String): List<MediaItem> =
    fetchPlexPage("${plexMetadataPath(seriesId)}/grandchildren", 0, TrackerContinueWatching.EPISODE_LIST_SIZE).items
