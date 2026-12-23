package com.edde746.plezy.plex.tv

import com.edde746.plezy.backend.MediaServerHttpException
import com.edde746.plezy.log.Log
import com.edde746.plezy.plex.PLEX_PRODUCT
import com.edde746.plezy.plex.firstObject
import com.edde746.plezy.plex.flexInt
import com.edde746.plezy.plex.objectList
import com.edde746.plezy.plex.scalarString
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource

/** Plebz: a Plex friend as the account's friend list names them. [id] is the plex.tv user id their activity is filed under. */
data class PlexFriend(val id: String, val name: String, val avatarUrl: String? = null)

/**
 * Plebz: one "watched" entry of Plex's activity feed: who, when and what, in Discover's ids. [showId] is an episode's
 * (or season's) show: the title a row shows and a page opens.
 */
data class PlexWatchActivity(
    val userId: String,
    val at: Instant,
    val metadataId: String,
    val type: String,
    val title: String,
    val showId: String? = null,
    val showTitle: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
) {
    /** The title as a whole: the show for an episode. */
    val titleId: String get() = showId ?: metadataId
}

class PlexCommunityException(val statusCode: Int, message: String) : Exception(message)

/**
 * Plebz: Plex's community service (`community.plex.tv/api`), the GraphQL endpoint Plex Web reads friends' activity
 * from (Plebz 2.x's `PlexCommunityClient`). Undocumented: only fields other tools have been seen to read are asked for
 * (a field the schema lacks fails the whole query), and every answer is read defensively: an entry without what a row
 * needs is dropped. Plex applies the friends' own privacy choices.
 */
class PlexCommunityClient(
    val session: PlexDiscoverSession,
    private val http: HttpClient,
    private val requestTimeout: Duration = 20.seconds,
) {
    /** The account's friends, in the order Plex lists them. */
    suspend fun friends(): List<PlexFriend> = parseFriends(query(FRIENDS_QUERY, buildJsonObject { }, "PlebzFriends"))

    /** The latest watched entries the account may see, newest first: up to [pages] pages of [pageSize]. */
    suspend fun recentActivity(pageSize: Int = 50, pages: Int = 2): List<PlexWatchActivity> {
        val entries = mutableListOf<PlexWatchActivity>()
        var after: String? = null
        for (page in 0 until pages) {
            val variables = buildJsonObject {
                put("first", pageSize)
                after?.let { put("after", it) }
            }
            val feed = query(FEED_QUERY, variables, "PlebzFriendsActivity")["activityFeed"].firstObject()
            entries += parseActivity(feed)
            val info = feed?.get("pageInfo").firstObject()
            after = info?.get("endCursor").text()
            if ((info?.get("hasNextPage") as? JsonPrimitive)?.content != "true" || after == null) break
        }
        return entries
    }

    /** The watched entries of one title (a show's episodes included) the account may see, newest first. */
    suspend fun activityFor(metadataId: String, first: Int = 50): List<PlexWatchActivity> {
        val variables = buildJsonObject {
            put("first", first)
            put("metadataID", metadataId)
        }
        return parseActivity(query(TITLE_QUERY, variables, "PlebzTitleActivity")["activityFeed"].firstObject())
    }

    private suspend fun query(query: String, variables: JsonObject, operation: String): JsonObject {
        val body = buildJsonObject {
            put("query", query)
            put("variables", variables)
            put("operationName", operation)
        }.toString()
        val started = TimeSource.Monotonic.markNow()
        val (status, text) = try {
            withTimeout(requestTimeout) {
                val response = http.post(ENDPOINT) {
                    header("Accept", "application/json")
                    header("Content-Type", "application/json")
                    header("X-Plex-Token", session.accessToken)
                    header("X-Plex-Client-Identifier", session.clientIdentifier)
                    header("X-Plex-Product", PLEX_PRODUCT)
                    header("X-Plex-Version", "2")
                    setBody(body)
                }
                response.status.value to response.bodyAsText()
            }
        } catch (e: TimeoutCancellationException) {
            throw MediaServerHttpException.from(e, Url(ENDPOINT))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw MediaServerHttpException.from(e, Url(ENDPOINT))
        }
        Log.d(TAG) { "Community $operation → $status (${started.elapsedNow().inWholeMilliseconds}ms)" }
        if (status !in 200..299) throw PlexCommunityException(status, "HTTP $status")
        val decoded = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())
        return decoded["data"].firstObject()
            ?: throw PlexCommunityException(status, decoded["errors"].objectList().firstOrNull()?.get("message").text() ?: "No data")
    }

    companion object {
        private const val TAG = "Community"
        const val ENDPOINT = "https://community.plex.tv/api"

        private const val FRIENDS_QUERY = "query PlebzFriends {\n  allFriendsV2 {\n    user { id username displayName avatar }\n  }\n}"

        private const val FEED_QUERY = "query PlebzFriendsActivity(\$first: PaginationInt!, \$after: String) {\n" +
            "  activityFeed(first: \$first, after: \$after, types: [WATCH_HISTORY]) {\n" +
            "    nodes {\n      ... on ActivityWatchHistory {\n        id\n        date\n" +
            "        metadataItem {\n          id type title index\n          parent { id type title index }\n" +
            "          grandparent { id type title index }\n        }\n        userV2 { id }\n      }\n    }\n" +
            "    pageInfo { endCursor hasNextPage }\n  }\n}"

        private const val ENTRY_FIELDS = "    nodes {\n      ... on ActivityWatchHistory {\n        id\n        date\n" +
            "        metadataItem {\n          id type title index\n          parent { id type title index }\n" +
            "          grandparent { id type title index }\n        }\n        userV2 { id }\n      }\n    }\n"

        // Plebz 2.x's: one title's entries, its episodes counted for a show.
        private const val TITLE_QUERY = "query PlebzTitleActivity(\$first: PaginationInt!, \$metadataID: ID) {\n" +
            "  activityFeed(first: \$first, metadataID: \$metadataID, types: [WATCH_HISTORY], includeDescendants: true) {\n" +
            ENTRY_FIELDS + "  }\n}"

        /** `allFriendsV2` as friends: an entry without an id or a name is dropped. */
        fun parseFriends(data: JsonObject): List<PlexFriend> = data["allFriendsV2"].objectList().mapNotNull { entry ->
            val user = entry["user"].firstObject() ?: return@mapNotNull null
            val id = user["id"].text() ?: return@mapNotNull null
            val name = user["displayName"].text() ?: user["username"].text() ?: return@mapNotNull null
            PlexFriend(id, name, httpsUrl(user["avatar"].text()))
        }

        /** An `activityFeed` object's entries; one without who, when or what is dropped, an episode without its show too. */
        fun parseActivity(feed: JsonObject?): List<PlexWatchActivity> = feed?.get("nodes").objectList().mapNotNull { node ->
            val userId = node["userV2"].firstObject()?.get("id").text() ?: return@mapNotNull null
            val at = node["date"].text()?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return@mapNotNull null
            val item = node["metadataItem"].firstObject() ?: return@mapNotNull null
            val id = item["id"].text() ?: return@mapNotNull null
            val type = item["type"].text()?.lowercase() ?: return@mapNotNull null
            val title = item["title"].text() ?: return@mapNotNull null
            val parent = item["parent"].firstObject()
            val grandparent = item["grandparent"].firstObject()
            val episode = type == "episode"
            val season = type == "season"
            val show = if (episode) grandparent else if (season) parent else null
            val showId = show?.get("id").text()
            if ((episode || season) && showId == null) return@mapNotNull null
            PlexWatchActivity(
                userId = userId,
                at = at,
                metadataId = id,
                type = type,
                title = title,
                showId = showId,
                showTitle = show?.get("title").text(),
                season = if (episode) parent?.get("index").flexInt() else if (season) item["index"].flexInt() else null,
                episode = if (episode) item["index"].flexInt() else null,
            )
        }

        /** Only an absolute https address is drawn: nothing else is fetched on a friend's say. */
        private fun httpsUrl(url: String?): String? = url?.takeIf { it.startsWith("https://") && it.length > "https://".length }

        private fun kotlinx.serialization.json.JsonElement?.text(): String? = scalarString()?.trim()?.ifEmpty { null }
    }
}
