package com.edde746.plezy.tmdb

import com.edde746.plezy.log.Log
import com.edde746.plezy.model.ExternalIds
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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Plebz: a read-only TMDB v3 client that fills in artwork the media server does not have, ported from Plebz 2.x's
 * `tmdb_client.dart`. It never writes to the user's TMDB account and sends nothing but an id, a language preference or a search's genre and dates.
 *
 * Takes either credential TMDB's settings page hands out: a v3 API key travels as a query parameter, a v4 read access
 * token (a JWT) as a bearer header. Users copy whichever field they land on, so it is told from its shape.
 */
class TmdbClient(private val http: HttpClient, val credential: String) {
    /** A v4 read access token is a JWT; a v3 key is 32 hex characters. */
    private val bearer: Boolean get() = credential.startsWith("ey") && credential.split('.').size == 3

    /** Whether TMDB accepts the credential: `/configuration` is the cheapest authenticated endpoint (401 for a bad key). */
    suspend fun verifyCredential(): Boolean = credential.isNotEmpty() && get("/configuration", operation = "TMDB verify")?.status == 200

    /**
     * The TMDB id for a title, from whatever id the server knows. Never guessed from title and year: a wrong logo is
     * worse than none. [TmdbLookup.conclusive] says whether TMDB answered: a failed request is not "no such title", and
     * callers remember only the latter.
     */
    suspend fun resolveId(movie: Boolean, ids: ExternalIds): TmdbLookup<Int> {
        ids.tmdb?.let { return TmdbLookup(it, true) }
        ids.imdb?.takeIf { it.isNotEmpty() }?.let { imdb ->
            val found = find(imdb, "imdb_id", movie)
            if (found.value != null || !found.conclusive) return found
        }
        // TVDB ids only ever name a series: a movie lookup by one would be a category error.
        if (!movie) ids.tvdb?.let { return find(it.toString(), "tvdb_id", movie) }
        return TmdbLookup(null, true)
    }

    private suspend fun find(externalId: String, source: String, movie: Boolean): TmdbLookup<Int> {
        val body = get("/find/$externalId", "external_source" to source, operation = "TMDB find $source")?.json
            ?: return TmdbLookup(null, false)
        val results = body[if (movie) "movie_results" else "tv_results"] as? JsonArray
        val first = results?.firstOrNull() as? JsonObject ?: return TmdbLookup(null, true)
        return TmdbLookup((first["id"] as? JsonPrimitive)?.intOrNull, true)
    }

    /**
     * Everything this client fills in for one title, in one request: the details carry the overview and the appended
     * images block the logos. [languages] is a preference order of ISO-639-1 codes; logos add TMDB's language-neutral
     * artwork (`null`, a wordless mark) as a last resort, and the overview is asked for again in English when TMDB has no
     * translation (it answers an empty overview rather than falling back). [TmdbLookup.conclusive] is false when the
     * request itself failed.
     */
    suspend fun fetchFillIn(movie: Boolean, tmdbId: Int, languages: List<String>): TmdbLookup<TmdbFillIn> {
        val path = "/${if (movie) "movie" else "tv"}/$tmdbId"
        val primary = languages.firstOrNull() ?: "en"
        val body = get(
            path,
            "language" to primary,
            "append_to_response" to "images",
            "include_image_language" to (languages + "null").joinToString(","),
            operation = "TMDB details",
        )?.json ?: return TmdbLookup(null, false)

        val logos = ((body["images"] as? JsonObject)?.get("logos") as? JsonArray)?.filterIsInstance<JsonObject>()
        val logoPath = logos?.let { bestLogoPath(it, languages) }
        var overview = body.text("overview")
        if (overview == null && primary != "en") {
            // Best effort: a failure here still leaves a usable logo, so the answer stays conclusive.
            overview = get(path, "language" to "en", operation = "TMDB overview (en)")?.json?.text("overview")
        }
        return TmdbLookup(TmdbFillIn(logoUrl = logoPath?.let { "$IMAGE_BASE/$LOGO_SIZE$it" }, summary = overview), true)
    }

    /** The most popular films of a [genre] or with a [keyword], released between the dates and rated at least [average] by [votes]. */
    suspend fun discoverMovies(genre: Int?, keyword: Int?, withoutGenre: Int?, since: String, until: String, votes: Int, average: Double, language: String): List<TmdbMovie>? {
        val query = listOfNotNull(
            genre?.let { "with_genres" to "$it" },
            keyword?.let { "with_keywords" to "$it" },
            withoutGenre?.let { "without_genres" to "$it" },
            "primary_release_date.gte" to since,
            "primary_release_date.lte" to until,
            "vote_count.gte" to "$votes",
            "vote_average.gte" to "$average",
            "sort_by" to "popularity.desc",
            "language" to language,
        )
        val results = get("/discover/movie", *query.toTypedArray(), operation = "TMDB discover")?.json?.get("results") as? JsonArray ?: return null
        return results.filterIsInstance<JsonObject>().mapNotNull { row ->
            TmdbMovie(
                id = (row["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null,
                title = row.text("title") ?: return@mapNotNull null,
                originalTitle = row.text("original_title"),
                year = row.text("release_date")?.take(4)?.toIntOrNull(),
            )
        }
    }

    private class Answer(val status: Int, val body: String) {
        val json: JsonObject? get() = if (status != 200) null else runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()
    }

    private suspend fun get(path: String, vararg query: Pair<String, String>, operation: String): Answer? = try {
        withTimeoutOrNull(TIMEOUT) {
            val response = http.get("$API_BASE$path") {
                if (bearer) header(HttpHeaders.Authorization, "Bearer $credential") else parameter("api_key", credential)
                header(HttpHeaders.Accept, "application/json")
                query.forEach { (key, value) -> parameter(key, value) }
            }
            val status = response.status.value
            if (status != 200) Log.d(TAG) { "$operation -> $status" }
            Answer(status, response.bodyAsText())
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Artwork is decoration: a failed lookup logs and leaves the title text in place.
        Log.d(TAG) { "$operation failed: ${e.message}" }
        null
    }

    companion object {
        private const val TAG = "Tmdb"
        const val API_BASE = "https://api.themoviedb.org/3"
        const val IMAGE_BASE = "https://image.tmdb.org/t/p"

        /** Clear logos stand over artwork at about a third of the screen: w500 covers a 4K panel and stays small. */
        const val LOGO_SIZE = "w500"
        private val TIMEOUT = 15.seconds

        /**
         * The highest-rated logo in the earliest language that has one. Language beats rating on purpose: a mediocre
         * German logo reads as the title the rest of the app shows, an excellent Japanese one does not.
         */
        internal fun bestLogoPath(logos: List<JsonObject>, languages: List<String>): String? {
            for (language in languages + listOf<String?>(null)) {
                val best = logos
                    .filter { it.language == language && !it.text("file_path").isNullOrEmpty() }
                    .maxByOrNull { (it["vote_average"] as? JsonPrimitive)?.doubleOrNull ?: 0.0 }
                if (best != null) return best.text("file_path")
            }
            return null
        }

        private val JsonObject.language: String?
            get() = when (val value: JsonElement? = this["iso_639_1"]) {
                null, is JsonNull -> null
                is JsonPrimitive -> value.contentOrNull
                else -> null
            }

        private fun JsonObject.text(key: String): String? =
            ((this[key] as? JsonPrimitive)?.takeIf { it.isString })?.content?.trim()?.takeIf { it.isNotEmpty() }
    }
}

/** An answer and whether TMDB actually gave it ([conclusive]), or the request failed. */
data class TmdbLookup<T>(val value: T?, val conclusive: Boolean)

/** A film of TMDB's catalogue. */
data class TmdbMovie(val id: Int, val title: String, val originalTitle: String?, val year: Int?)

/** What TMDB knows about a title that the media server did not supply; either may be missing. */
data class TmdbFillIn(val logoUrl: String? = null, val summary: String? = null) {
    val isEmpty: Boolean get() = logoUrl == null && summary == null
}
