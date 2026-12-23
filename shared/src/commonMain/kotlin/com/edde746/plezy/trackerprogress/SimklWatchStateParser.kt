package com.edde746.plezy.trackerprogress

import com.edde746.plezy.model.ExternalIds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

/**
 * Reads Simkl's sync answers into a [TrackerWatchState] (Plebz, port of Plebz 2.x's `simkl_watch_state_parser.dart`).
 *
 * [allItems] is `GET /sync/all-items` with `extended=full`, `episode_watched_at=yes` and `include_all_episodes=yes`;
 * [playback] is `GET /sync/playback`. Anime counts as series: Simkl lists it apart, a media server keeps it among its
 * shows.
 */
fun parseSimklWatchState(allItems: JsonElement?, playback: JsonElement?, syncMarks: Map<String, String> = emptyMap()): TrackerWatchState {
    val items = allItems as? JsonObject ?: JsonObject(emptyMap())
    return TrackerWatchState(
        syncMarks = syncMarks,
        movies = list(items["movies"]).mapNotNull(::movie),
        shows = list(items["shows"]).mapNotNull(::show) + list(items["anime"]).mapNotNull(::show),
        playback = list(playback).mapNotNull(::paused),
    )
}

/**
 * [previous] with what changed since its [TrackerWatchState.syncMarks]: every title in [changedItems] replaces its earlier
 * entry whole, as Simkl sends changed titles whole. [playback], when given, replaces the paused sessions; they are few
 * and fetched whole every time.
 */
fun mergeSimklChanges(
    previous: TrackerWatchState,
    changedItems: JsonElement?,
    playback: JsonElement? = null,
    syncMarks: Map<String, String>? = null,
): TrackerWatchState {
    val changes = parseSimklWatchState(changedItems, playback ?: JsonArray(emptyList()))
    val movies = LinkedHashMap<String, TrackedMovie>().apply {
        for (movie in previous.movies) put(movie.key, movie)
        for (movie in changes.movies) put(movie.key, movie)
    }
    val shows = LinkedHashMap<String, TrackedShow>().apply {
        for (show in previous.shows) put(show.key, show)
        for (show in changes.shows) put(show.key, show)
    }
    return TrackerWatchState(
        syncMarks = syncMarks ?: previous.syncMarks,
        movies = movies.values.toList(),
        shows = shows.values.toList(),
        playback = if (playback == null) previous.playback else changes.playback,
    )
}

private fun movie(entry: JsonElement): TrackedMovie? {
    val fields = entry as? JsonObject ?: return null
    val movie = fields["movie"] as? JsonObject ?: return null
    val ids = ids(movie["ids"])
    val key = key(movie["ids"], ids) ?: return null
    val status = text(fields["status"])
    val watchedAt = date(fields["last_watched_at"]) ?: date(fields["watched_at"])
    // A film on the watchlist or dropped is listed, not watched.
    val watched = status == "completed" || (status == null && watchedAt != null)
    return TrackedMovie(key, ids, if (watched) watchedAt ?: 0L else null)
}

private fun show(entry: JsonElement): TrackedShow? {
    val fields = entry as? JsonObject ?: return null
    val show = fields["show"] as? JsonObject ?: return null
    val ids = ids(show["ids"])
    val key = key(show["ids"], ids) ?: return null
    val watched = HashMap<Int, MutableSet<Int>>()
    for (season in list(fields["seasons"])) {
        val seasonFields = season as? JsonObject ?: continue
        val number = int(seasonFields["number"]) ?: continue
        for (episode in list(seasonFields["episodes"])) {
            val episodeFields = episode as? JsonObject ?: continue
            // Anime asked for in TVDB's numbering carries it per episode; a media server orders its anime by it.
            val (inSeason, episodeNumber) = tvdbNumbers(episodeFields) ?: (number to int(episodeFields["number"]))
            if (episodeNumber != null) watched.getOrPut(inSeason) { HashSet() }.add(episodeNumber)
        }
    }
    return TrackedShow(
        key = key,
        ids = ids,
        watched = watched.mapValues { it.value.toSet() },
        lastWatchedAtMs = date(fields["last_watched_at"]) ?: date(fields["last_watched"]),
    )
}

private fun paused(entry: JsonElement): TrackedPlayback? {
    val fields = entry as? JsonObject ?: return null
    val id = (fields["id"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content ?: return null
    val progress = (fields["progress"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: return null
    val pausedAt = date(fields["paused_at"]) ?: return null
    if (text(fields["type"]) == "movie") {
        val movie = fields["movie"] as? JsonObject ?: return null
        return TrackedPlayback(id, ids(movie["ids"]), progress, pausedAt)
    }
    val show = (fields["show"] ?: fields["anime"]) as? JsonObject ?: return null
    val episode = fields["episode"] as? JsonObject ?: return null
    val (season, number) = tvdbNumbers(episode)
        ?: ((int(episode["season"]) ?: 1) to int(episode["number"] ?: episode["episode"]))
    if (number == null) return null
    return TrackedPlayback(id, ids(show["ids"]), progress, pausedAt, season, number)
}

/** An anime episode's TVDB season and number, when Simkl gave them. */
private fun tvdbNumbers(episode: JsonObject): Pair<Int, Int>? {
    val tvdb = episode["tvdb"] as? JsonObject ?: return null
    val season = int(tvdb["season"]) ?: return null
    val number = int(tvdb["episode"] ?: tvdb["number"]) ?: return null
    return season to number
}

private fun ids(raw: JsonElement?): ExternalIds {
    val fields = raw as? JsonObject ?: return ExternalIds()
    return ExternalIds(
        imdb = text(fields["imdb"])?.takeIf { it.isNotEmpty() },
        tmdb = positive(fields["tmdb"]),
        tvdb = positive(fields["tvdb"]),
    )
}

/** Simkl's own id, else the external ones: a title Simkl names no way at all can't be looked up and is left out. */
private fun key(raw: JsonElement?, ids: ExternalIds): String? {
    val fields = raw as? JsonObject
    val simkl = fields?.let { positive(it["simkl"] ?: it["simkl_id"]) }
    if (simkl != null) return "simkl:$simkl"
    if (!ids.hasCatalogIds) return null
    return "ids:${ids.imdb}|${ids.tmdb}|${ids.tvdb}"
}

private fun text(value: JsonElement?): String? = (value as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun int(value: JsonElement?): Int? {
    val primitive = value as? JsonPrimitive ?: return null
    return primitive.content.toIntOrNull() ?: primitive.content.toDoubleOrNull()?.toInt()
}

private fun positive(value: JsonElement?): Int? = int(value)?.takeIf { it > 0 }

internal fun date(value: JsonElement?): Long? = text(value)?.let { runCatching { Instant.parse(it).toEpochMilliseconds() }.getOrNull() }

private fun list(value: JsonElement?): List<JsonElement> = value as? JsonArray ?: emptyList()
