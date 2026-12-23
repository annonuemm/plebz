package com.edde746.plezy.sport

// Plebz: ported from Plebz 2.x's lib/services/sport/sport_crest_fallback.dart.

import com.edde746.plezy.log.Log
import com.edde746.plezy.net.readText
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A crest for a club whose own link is dead. OpenLigaDB's crests are links its community keeps, and now and then one
 * points nowhere (Bayer 04 Leverkusen's, to a site that answers 404). The German Wikipedia's article on the club carries
 * the crest as its page image, so that is asked for by the club's name: one request per club per run, and only for a
 * club whose own crest failed. One that found nothing or failed is forgotten, so a later failure may ask again.
 */
class SportCrestFallback(private val http: HttpClient) {
    private val lookups = HashMap<Int, CompletableDeferred<String?>>()
    private val lock = Mutex()

    suspend fun crestFor(team: SportTeam): String? {
        var owner = false
        val lookup = lock.withLock {
            lookups[team.id] ?: CompletableDeferred<String?>().also {
                lookups[team.id] = it
                owner = true
            }
        }
        if (owner) {
            val url = try {
                lookUp(team.name)
            } catch (e: CancellationException) {
                lock.withLock { lookups.remove(team.id) }
                lookup.complete(null)
                throw e
            }
            if (url == null) lock.withLock { lookups.remove(team.id) }
            lookup.complete(url)
        }
        return lookup.await()
    }

    private suspend fun lookUp(clubName: String): String? = try {
        http.prepareGet("https://de.wikipedia.org/w/api.php") {
            parameter("action", "query")
            parameter("format", "json")
            parameter("redirects", "1")
            parameter("prop", "pageimages")
            parameter("piprop", "thumbnail")
            parameter("pithumbsize", CREST_THUMBNAIL_WIDTH)
            parameter("titles", clubName)
            header(HttpHeaders.UserAgent, WIKIMEDIA_USER_AGENT)
            timeout { requestTimeoutMillis = 10_000 }
        }.execute { response ->
            if (response.status != HttpStatusCode.OK) return@execute null
            val url = response.readText(MAX_BODY_BYTES)?.let { crestFromPageImages(Json.parseToJsonElement(it)) }
            Log.d("sport") { "crest for $clubName ${if (url == null) "not on Wikipedia" else "taken from Wikipedia"}" }
            url
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.d("sport", e) { "no crest for $clubName from Wikipedia" }
        null
    }

    companion object {
        private const val MAX_BODY_BYTES = 256L * 1024

        /**
         * The page image's thumbnail out of a `prop=pageimages` answer, without the tracking query Wikipedia hangs on it.
         */
        fun crestFromPageImages(json: JsonElement?): String? {
            val pages = ((json as? JsonObject)?.get("query") as? JsonObject)?.get("pages") as? JsonObject ?: return null
            for (page in pages.values) {
                val thumbnail = (page as? JsonObject)?.get("thumbnail") as? JsonObject ?: continue
                val source = (thumbnail["source"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                if (source.isNullOrEmpty()) continue
                val url = runCatching { Url(source) }.getOrNull() ?: continue
                if (!source.contains("://")) continue
                return URLBuilder(url).apply {
                    parameters.clear()
                    fragment = ""
                }.buildString()
            }
            return null
        }
    }
}

/**
 * Wikimedia asks automated clients for a User-Agent naming the app and a way to reach it; the project's public page is
 * that (Plebz 2.x's). Only Wikimedia's hosts get it: everything else keeps the app's usual one.
 */
const val WIKIMEDIA_USER_AGENT = "Plebz (https://github.com/annonuemm/plebz)"
