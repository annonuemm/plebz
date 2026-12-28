package com.edde746.plezy.playback.markers

import com.edde746.plezy.log.Log
import com.edde746.plezy.model.ExternalIds
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.MediaMarker
import com.edde746.plezy.model.PlaybackExtras
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Plebz: intro, recap and credits times from two public databases viewers fill, for a title whose server has none
 * (`AppSettings.webSkipMarkers`, off by default: the services learn the title, the episode and the viewer's address).
 *
 * TheIntroDB is asked first: it takes the runtime to pick the release and knows more episodes. IntroDB fills in the kinds
 * it left open. Both allow a free player to read without a key as long as every device asks for itself; TheIntroDB's
 * terms (4.3) forbid storing its answers beyond the session, so [recent] lives in memory only.
 */
class PlebzWebMarkers(private val http: HttpClient) {
    /** What was asked for: ids of the film or the series, and the episode's numbers. */
    data class Subject(val ids: ExternalIds, val season: Int?, val episode: Int?, val durationMs: Long)

    /** One service's answer: its markers, and the kinds it says the title doesn't have. */
    private class Answer(val markers: List<MediaMarker>, val without: Set<String> = emptySet()) {
        val settled: Set<String> get() = markers.mapTo(without.toMutableSet()) { it.type }
    }

    private val recent = LinkedHashMap<Subject, List<MediaMarker>>()

    /** The usable markers for [subject], in order of time; empty when nobody has any or nobody answered. */
    suspend fun markers(subject: Subject): List<MediaMarker> {
        recent[subject]?.let { return it }
        if (subject.durationMs <= 0 || !subject.ids.hasCatalogIds) return emptyList()
        val first = theIntroDb(subject)
        val wanted = if (subject.episode == null) FILM_KINDS else EPISODE_KINDS
        val second = if (first != null && first.settled.containsAll(wanted)) null else introDb(subject)
        val settled = first?.settled.orEmpty()
        val markers = (first?.markers.orEmpty() + second?.markers.orEmpty().filter { it.type !in settled })
            .sortedBy { it.startTimeOffset }
            .mapIndexed { index, marker -> marker.copy(id = index) }
        // A service that didn't answer may the next time the title plays.
        if (first != null) {
            recent[subject] = markers
            if (recent.size > KEPT) recent.remove(recent.keys.first())
        }
        Log.d(TAG) { "${markers.size} markers from the web" }
        return markers
    }

    private suspend fun theIntroDb(subject: Subject): Answer? {
        // One id: a server's numbering is mostly TMDB's, which TheIntroDB converts to its own (TVDB's).
        val ids = subject.ids
        val id = ids.tmdb?.let { "tmdb_id" to "$it" } ?: ids.tvdb?.let { "tvdb_id" to "$it" } ?: ids.imdb?.let { "imdb_id" to it } ?: return null
        val body = get("$THE_INTRO_DB/media", id, "season" to subject.season, "episode" to subject.episode, "duration_ms" to subject.durationMs) ?: return null
        val markers = ArrayList<MediaMarker>()
        val without = HashSet<String>()
        for ((key, type) in listOf("intro" to MediaMarker.INTRO, "recap" to MediaMarker.RECAP, "credits" to MediaMarker.CREDITS)) {
            val spans = (body[key] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
            // 0 to 0 is a viewer's "it has none".
            if (spans.any { it.millis("start_ms") == 0L && it.millis("end_ms") == 0L }) without += type
            spans.mapNotNullTo(markers) { usable(type, it.millis("start_ms"), it.millis("end_ms"), subject.durationMs) }
        }
        return Answer(markers, without)
    }

    private suspend fun introDb(subject: Subject): Answer? {
        val imdb = subject.ids.imdb ?: return null
        val body = get(
            "$INTRO_DB/segments", "imdb_id" to imdb, "season" to subject.season, "episode" to subject.episode,
            "is_movie" to if (subject.episode == null) "true" else null,
        ) ?: return null
        return Answer(
            listOf("intro" to MediaMarker.INTRO, "recap" to MediaMarker.RECAP, "outro" to MediaMarker.CREDITS).mapNotNull { (key, type) ->
                (body[key] as? JsonObject)?.let { usable(type, it.millis("start_ms"), it.millis("end_ms"), subject.durationMs) }
            },
        )
    }

    /** The answer's object; an empty one for a title the service doesn't know, null when it didn't answer. */
    private suspend fun get(url: String, vararg query: Pair<String, Any?>): JsonObject? = try {
        withTimeoutOrNull(TIMEOUT) {
            val response = http.get(url) {
                header(HttpHeaders.Accept, "application/json")
                for ((key, value) in query) if (value != null) parameter(key, value)
            }
            when (response.status.value) {
                200 -> Json.parseToJsonElement(response.bodyAsText()) as? JsonObject
                404 -> JsonObject(emptyMap())
                else -> null.also { Log.d(TAG) { "HTTP ${response.status.value}" } }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // The button is an extra: without an answer the video plays as it did.
        Log.d(TAG) { "no answer: ${e::class.simpleName}" }
        null
    }

    private fun JsonObject.millis(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

    companion object {
        private const val TAG = "PlebzWebMarkers"
        const val THE_INTRO_DB = "https://api.theintrodb.org/v4"
        const val INTRO_DB = "https://api.introdb.app"
        private val TIMEOUT = 8.seconds
        private const val KEPT = 20
        private val EPISODE_KINDS = setOf(MediaMarker.INTRO, MediaMarker.CREDITS)
        private val FILM_KINDS = setOf(MediaMarker.CREDITS)

        /** Shorter is a slip of whoever sent it in; an end this far past the video's is another release's. */
        private const val SHORTEST_MS = 3_000L
        private const val OTHER_RELEASE_MS = 10_000L

        /**
         * A span as a marker of [type], or null where it can't be one in a video of [durationMs]: no length, past the
         * end, an intro or recap in the second half or longer than a chapter's may be, credits before the last quarter.
         * No start is the video's, no end its end.
         */
        internal fun usable(type: String, start: Long?, end: Long?, durationMs: Long): MediaMarker? {
            val from = (start ?: 0L).coerceAtLeast(0L)
            val until = end ?: if (type == MediaMarker.CREDITS) durationMs else return null
            if (until > durationMs + OTHER_RELEASE_MS) return null
            val to = until.coerceAtMost(durationMs)
            if (to - from < SHORTEST_MS) return null
            val fits = if (type == MediaMarker.CREDITS) {
                from >= durationMs * PlaybackExtras.MIN_CHAPTER_CREDITS_START_FRACTION
            } else {
                from < durationMs / 2 && to - from <= PlaybackExtras.maxChapterIntroDuration.inWholeMilliseconds
            }
            return if (fits) MediaMarker(id = 0, type = type, startTimeOffset = from, endTimeOffset = to) else null
        }

        /** The item whose ids name [item]'s title: a film itself, an episode's series; null for what has no markers. */
        fun titleIdOf(item: MediaItem): String? = when (item.kind) {
            MediaKind.MOVIE -> item.id
            // Specials are numbered differently everywhere.
            MediaKind.EPISODE -> item.grandparentId?.takeIf { it.isNotEmpty() && (item.parentIndex ?: 0) > 0 && item.index != null }
            else -> null
        }

        fun subjectOf(item: MediaItem, ids: ExternalIds): Subject {
            val episode = item.kind == MediaKind.EPISODE
            return Subject(ids, item.parentIndex.takeIf { episode }, item.index.takeIf { episode }, item.durationMs ?: 0L)
        }
    }
}
