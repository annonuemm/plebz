package com.edde746.plezy.trackerprogress

import com.edde746.plezy.log.Log
import dev.edde746.trackers.ApiResponse
import dev.edde746.trackers.SimklApiClient
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The three Simkl sync reads a tracker-led profile needs; faked in tests. */
interface SimklSyncApi {
    suspend fun activities(): JsonElement?

    /**
     * Every listed title with its watched episodes, or only those changed since [dateFrom] (a stamp exactly as
     * [activities] gave it). [type] narrows it to `movies`, `shows` or `anime`; [extended] `full_anime_seasons` adds each
     * anime episode's TVDB season and number.
     */
    suspend fun watchedItems(dateFrom: String? = null, type: String? = null, extended: String = "full"): JsonElement?

    /** The paused sessions: where playback of a film or an episode was left. */
    suspend fun playback(): JsonElement?
}

/** [SimklSyncApi] over the profile's signed-in Simkl client. */
class SimklClientSyncApi(private val client: SimklApiClient) : SimklSyncApi {
    override suspend fun activities(): JsonElement? = client.get("/sync/activities").answer()

    override suspend fun watchedItems(dateFrom: String?, type: String?, extended: String): JsonElement? {
        val path = if (type == null) "/sync/all-items" else "/sync/all-items/$type"
        val query = buildString {
            append("extended=").append(extended).append("&episode_watched_at=yes&include_all_episodes=yes")
            if (dateFrom != null) append("&date_from=").append(dateFrom.encodeURLParameter())
        }
        return client.get(path, query).answer()
    }

    override suspend fun playback(): JsonElement? = client.get("/sync/playback").answer()
}

/** The body of a successful answer; a failed one throws, so a sync never reads an error as "nothing watched". */
private fun ApiResponse.answer(): JsonElement? {
    if (status !in 200..299) throw IllegalStateException("Simkl answered $status")
    return json
}

/**
 * Brings a profile's [TrackerWatchState] up to date with its Simkl account (Plebz, port of Plebz 2.x's
 * `simkl_watch_sync.dart`), the way Simkl asks apps to sync:
 *
 * - `/sync/activities` first. Nothing changed when its `all` stamp is the one kept: that is a quiet check's whole cost.
 * - Otherwise only what changed since that stamp, merged into the state.
 * - Everything again on the first sync, or when titles were taken off a list: a change list can't say what is gone.
 * - The paused sessions again whenever their stamp moved.
 */
class SimklWatchSync(private val api: SimklSyncApi) {
    suspend fun refresh(current: TrackerWatchState): TrackerWatchState {
        val marks = marksOf(api.activities())
        val kept = current.syncMarks
        if (kept.isNotEmpty() && kept[ALL] == marks[ALL]) return current

        val everything = kept.isEmpty() || kept[REMOVED] != marks[REMOVED]
        val playbackMoved = everything || kept[PLAYBACK] != marks[PLAYBACK]
        val playback = if (playbackMoved) api.playback() else null

        if (everything) {
            return parseSimklWatchState(
                allItems = withAnimeInTvdbNumbers(api.watchedItems()),
                playback = playback ?: JsonArray(emptyList()),
                syncMarks = marks,
            )
        }
        val since = kept[ALL]
        return mergeSimklChanges(
            current,
            changedItems = withAnimeInTvdbNumbers(api.watchedItems(dateFrom = since), dateFrom = since),
            playback = playback,
            syncMarks = marks,
        )
    }

    /**
     * [items] with its anime asked again in TVDB's numbering, which a media server's anime library is ordered by: Simkl
     * numbers anime its own way. Where that second answer can't be had, [items] stays as it was.
     */
    private suspend fun withAnimeInTvdbNumbers(items: JsonElement?, dateFrom: String? = null): JsonElement? {
        val fields = items as? JsonObject ?: return items
        val anime = fields["anime"] as? JsonArray ?: return items
        if (anime.isEmpty()) return items
        try {
            val answer = api.watchedItems(dateFrom = dateFrom, type = "anime", extended = "full_anime_seasons") as? JsonObject
            val inTvdb = (answer?.get("anime") as? JsonArray ?: return items)
                // Entry by entry, and only where the answer brought episodes: an anime left without them would read unwatched.
                .filter(::hasEpisodes)
                .mapNotNull { entry -> simklIdOf(entry)?.let { it to entry } }
                .toMap()
            return JsonObject(fields + ("anime" to JsonArray(anime.map { entry -> simklIdOf(entry)?.let(inTvdb::get) ?: entry })))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, e) { "Simkl: anime in TVDB numbering unavailable, keeping Simkl's own" }
        }
        return items
    }

    companion object {
        private const val TAG = "SimklWatchSync"
        private const val ALL = "all"
        private const val REMOVED = "removed"
        private const val PLAYBACK = "playback"
        private val KINDS = listOf("movies", "tv_shows", "anime")

        private fun simklIdOf(entry: JsonElement): String? =
            (((entry as? JsonObject)?.get("show") as? JsonObject)?.get("ids") as? JsonObject)?.get("simkl")?.let { (it as? JsonPrimitive)?.content }

        private fun hasEpisodes(entry: JsonElement): Boolean =
            ((entry as? JsonObject)?.get("seasons") as? JsonArray).orEmpty().any { season ->
                ((season as? JsonObject)?.get("episodes") as? JsonArray)?.isNotEmpty() == true
            }

        internal fun marksOf(activities: JsonElement?): Map<String, String> {
            val fields = activities as? JsonObject ?: JsonObject(emptyMap())
            fun stamp(value: JsonElement?): String = (value as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
            fun stampsOf(field: String): String = KINDS.joinToString("|") { kind -> stamp((fields[kind] as? JsonObject)?.get(field)) }
            return mapOf(ALL to stamp(fields[ALL]), REMOVED to stampsOf("removed_from_list"), PLAYBACK to stampsOf("playback"))
        }
    }
}
