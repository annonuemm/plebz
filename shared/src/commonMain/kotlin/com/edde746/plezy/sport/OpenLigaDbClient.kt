package com.edde746.plezy.sport

// Plebz: ported from Plebz 2.x's lib/services/sport/openligadb_client.dart.

import com.edde746.plezy.log.Log
import com.edde746.plezy.net.readText
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlin.time.Duration.Companion.seconds

/**
 * Read-only client for OpenLigaDB, the community-kept football database: free, keyless. Nothing about the viewer travels
 * with a request: every URL is a league shortcut, a season and a matchday number. Every call answers null when the
 * provider could not be reached or said something unreadable: "unknown", never "empty"; callers keep what they had.
 */
open class OpenLigaDbClient(private val http: HttpClient) {
    /** Plebz: whether the last request went unanswered (no connection, an error status); the page says so. */
    @kotlin.concurrent.Volatile
    var unreachable: Boolean = false
        private set

    /** The matchday the provider currently calls current, with its fixtures (which also say the season). */
    open suspend fun currentMatchday(league: SportLeague): List<SportMatch>? = matches("/getmatchdata/${league.shortcut}")

    open suspend fun matchday(league: SportLeague, season: Int, matchday: Int): List<SportMatch>? =
        matches("/getmatchdata/${league.shortcut}/$season/$matchday")

    /** Every matchday of [season], in order. */
    open suspend fun matchdays(league: SportLeague, season: Int): List<SportMatchday>? =
        (getJson("/getavailablegroups/${league.shortcut}/$season") as? JsonArray)
            ?.mapNotNull(SportMatchday::fromJson)?.sortedBy { it.order }

    /** Plebz: every game of [season] (for the table's form column). */
    open suspend fun season(league: SportLeague, season: Int): List<SportMatch>? = matches("/getmatchdata/${league.shortcut}/$season")

    open suspend fun table(league: SportLeague, season: Int): List<SportTableRow>? =
        (getJson("/getbltable/${league.shortcut}/$season") as? JsonArray)?.let(SportTableRow::listFromJson)

    private suspend fun matches(path: String): List<SportMatch>? =
        (getJson(path) as? JsonArray)?.mapNotNull(SportMatch::fromJson)?.sortedBy { it.kickoff }

    private suspend fun getJson(path: String): JsonElement? = try {
        http.prepareGet(API_BASE + path) {
            header(HttpHeaders.Accept, "application/json")
            timeout { requestTimeoutMillis = TIMEOUT.inWholeMilliseconds }
        }.execute { response ->
            if (response.status != HttpStatusCode.OK) {
                Log.d(TAG) { "OpenLigaDB $path -> ${response.status.value}" }
                // A refusal (4xx) is an answer; only the server failing counts as not reachable.
                unreachable = response.status.value >= 500
                null
            } else {
                unreachable = false
                response.readText(MAX_BODY_BYTES)?.let(Json::parseToJsonElement)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.d(TAG, e) { "OpenLigaDB $path failed" }
        unreachable = true
        null
    }

    private companion object {
        const val TAG = "sport"
        const val API_BASE = "https://api.openligadb.de"
        const val MAX_BODY_BYTES = 8L * 1024 * 1024
        val TIMEOUT = 15.seconds
    }
}
