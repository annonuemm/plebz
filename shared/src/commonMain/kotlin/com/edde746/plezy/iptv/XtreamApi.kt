package com.edde746.plezy.iptv

// Ported from Plebz 2.x's lib/services/iptv/xtream_api.dart.

import com.edde746.plezy.strings.T
import com.edde746.plezy.presentation.livetv.localUtcOffsetSeconds
import io.ktor.client.HttpClient
import io.ktor.http.URLBuilder
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * An Xtream Codes panel: its one JSON endpoint (`player_api.php`, the credentials as query parameters), its whole guide
 * as XMLTV (`xmltv.php`), and the stream paths built from the same credentials.
 *
 * @param baseUrl the panel, e.g. `http://host:8080`; trailing slashes are dropped.
 * @param streamFormat the container live channels are asked for: not every panel serves both well (one answers the
 *   HLS path with a redirect loop and plays the transport stream fine, and the other way round behind some proxies).
 */
class XtreamApi(
    baseUrl: String,
    val username: String,
    val password: String,
    val streamFormat: IptvStreamFormat = IptvStreamFormat.MPEG_TS,
) {
    /** The panel root without a trailing slash, so path joins stay predictable. */
    val root: String = baseUrl.trim().trimEnd('/')

    /** The account probe; also the cheapest way to check the credentials. */
    fun userInfoUrl(): String = api()

    fun liveCategoriesUrl(): String = api("action" to "get_live_categories")

    fun liveStreamsUrl(categoryId: String? = null): String =
        if (categoryId == null) api("action" to "get_live_streams") else api("action" to "get_live_streams", "category_id" to categoryId)

    /** The next [limit] airings on one channel: the per-channel guide, for panels without `xmltv.php`. */
    fun shortEpgUrl(streamId: String, limit: Int = 12): String =
        api("action" to "get_short_epg", "stream_id" to streamId, "limit" to "$limit")

    /** The panel's whole guide as XMLTV: its own endpoint, and the only one with more than one channel at a time. */
    fun xmltvUrl(): String = URLBuilder("$root/xmltv.php").apply {
        // Inside URLBuilder, `username` and `password` would be the URL's own.
        parameters.clear()
        parameters.append("username", this@XtreamApi.username)
        parameters.append("password", this@XtreamApi.password)
    }.buildString()

    /** A live stream: `{root}/live/{username}/{password}/{streamId}.{ts|m3u8}`. */
    fun liveStreamUrl(streamId: String): String = "$root/live/$username/$password/$streamId.${streamFormat.extension}"

    /** Category id → name (`get_live_categories`). Throws when the panel cannot be read or answers no list. */
    suspend fun liveCategories(http: HttpClient, maxBytes: Long = IPTV_MAX_RESPONSE_BYTES): Map<String, String> =
        xtreamCategories(jsonRows(http, liveCategoriesUrl(), maxBytes))

    /**
     * The `get_live_streams` rows, of one category or all. Throws when the panel cannot be read or answers no list (a
     * panel that rejects the credentials answers with an object).
     */
    suspend fun liveStreams(http: HttpClient, categoryId: String? = null, maxBytes: Long = IPTV_MAX_RESPONSE_BYTES): List<JsonElement> =
        jsonRows(http, liveStreamsUrl(categoryId), maxBytes)

    /** The `get_short_epg` rows of one channel, out of their `epg_listings` envelope. */
    suspend fun shortEpg(http: HttpClient, streamId: String, limit: Int = 12, maxBytes: Long = IPTV_MAX_RESPONSE_BYTES): List<JsonElement> =
        jsonRows(http, shortEpgUrl(streamId, limit), maxBytes, envelopeKey = "epg_listings")

    private fun api(vararg parameters: Pair<String, String>): String = URLBuilder("$root/player_api.php").apply {
        this.parameters.clear()
        this.parameters.append("username", this@XtreamApi.username)
        this.parameters.append("password", this@XtreamApi.password)
        for ((name, value) in parameters) this.parameters.append(name, value)
    }.buildString()

    /**
     * A panel answer as a list. Some actions answer with a bare array, others wrap it in an object under
     * [envelopeKey]; both are taken so a caller need not know which.
     */
    private suspend fun jsonRows(http: HttpClient, url: String, maxBytes: Long, envelopeKey: String? = null): List<JsonElement> {
        val text = http.iptvText(url, maxBytes)
        val decoded = try {
            Json.parseToJsonElement(text)
        } catch (e: SerializationException) {
            throw IptvLoadException("the panel answered something other than JSON", e)
        }
        if (decoded is JsonArray) return decoded
        if (envelopeKey != null && decoded is JsonObject) (decoded[envelopeKey] as? JsonArray)?.let { return it }
        throw IptvLoadException("the panel answered without a list (are the credentials right?)")
    }

    companion object {
        /** The panel of [source]; throws [IptvLoadException] when its address or login is missing. */
        fun of(source: IptvSource): XtreamApi {
            val complete = !source.baseUrl.isNullOrBlank() && !source.username.isNullOrBlank() && !source.password.isNullOrBlank()
            if (!complete) throw IptvLoadException("the panel's address or login is missing")
            return XtreamApi(source.baseUrl.orEmpty(), source.username.orEmpty(), source.password.orEmpty(), source.streamFormat)
        }
    }
}

/** Category id → name, from `get_live_categories` rows. */
fun xtreamCategories(rows: List<JsonElement>): Map<String, String> {
    val names = LinkedHashMap<String, String>()
    for (row in rows) {
        if (row !is JsonObject) continue
        val id = xtreamString(row["category_id"]) ?: continue
        val name = xtreamString(row["category_name"]) ?: continue
        names[id] = name
    }
    return names
}

/**
 * `get_live_streams` rows as the channels of the source [sourceId], played through [api].
 *
 * Fields as the panels send them: `stream_id` is a number in some builds and a string in others, `epg_channel_id` is
 * the XMLTV id and is often absent, `num` is the channel number (the row's position when absent). The key is
 * `iptv:{sourceId}:{stream_id}`; rows without a stream id are dropped. The category name is the group; an unknown
 * category leaves the group empty rather than showing its id.
 */
fun channelsFromXtream(
    rows: List<JsonElement>,
    sourceId: String,
    api: XtreamApi,
    categoryNames: Map<String, String> = emptyMap(),
): List<IptvChannel> = rows.mapIndexedNotNull { index, row ->
    if (row !is JsonObject) return@mapIndexedNotNull null
    val streamId = xtreamString(row["stream_id"]) ?: return@mapIndexedNotNull null
    IptvChannel(
        key = "iptv:$sourceId:$streamId",
        name = xtreamString(row["name"]) ?: T.liveTv.channelNumber(number = streamId.toString()),
        streamUrl = api.liveStreamUrl(streamId),
        logo = xtreamString(row["stream_icon"]),
        group = xtreamString(row["category_id"])?.let { categoryNames[it] },
        tvgId = xtreamString(row["epg_channel_id"]),
        number = xtreamString(row["num"]) ?: "${index + 1}",
        archiveDays = xtreamArchiveDays(row),
    )
}

/**
 * The row's archive depth in days, or null without one: `tv_archive_duration`, else 1 when only the `tv_archive` flag
 * is set (an archive of unstated depth; a day is what every panel that has one serves).
 */
internal fun xtreamArchiveDays(row: JsonObject): Int? {
    val days = xtreamString(row["tv_archive_duration"])?.toIntOrNull()
    if (days != null && days > 0) return days
    val flag = xtreamString(row["tv_archive"])
    return if (flag == "1" || flag == "true") 1 else null
}

/**
 * `get_short_epg` rows as airings on [channelKey], by start. Titles and descriptions come base64-encoded (not on every
 * panel), and times as epoch seconds (`start_timestamp`) or as text in the panel's time zone, read as local time
 * ([utcOffset]). Rows whose time cannot be read are dropped: an airing without a slot cannot be placed.
 */
fun programmesFromXtreamEpg(
    rows: List<JsonElement>,
    channelKey: String,
    utcOffset: (epochMillis: Long) -> Int = ::localUtcOffsetSeconds,
): List<IptvProgramme> = rows.mapNotNull { row ->
    if (row !is JsonObject) return@mapNotNull null
    val start = epochSeconds(row["start_timestamp"]) ?: epochSecondsFromText(xtreamString(row["start"]), utcOffset) ?: return@mapNotNull null
    val stop = epochSeconds(row["stop_timestamp"]) ?: epochSecondsFromText(xtreamString(row["end"]), utcOffset) ?: return@mapNotNull null
    IptvProgramme(
        channelKey = channelKey,
        start = start,
        stop = stop,
        title = decodeMaybeBase64(xtreamString(row["title"])) ?: "",
        description = decodeMaybeBase64(xtreamString(row["description"])),
    )
}.sortedBy { it.start }

/** A panel field as trimmed text, whether sent as a string or a number; null when absent or empty. */
internal fun xtreamString(value: JsonElement?): String? {
    if (value !is JsonPrimitive || value is JsonNull) return null
    return value.content.trimText().ifEmpty { null }
}

private fun epochSeconds(value: JsonElement?): Long? {
    if (value !is JsonPrimitive || value is JsonNull) return null
    return if (value.isString) value.content.trimText().toLongOrNull() else value.content.toLongOrNull()
}

private val PANEL_TIME = Regex(
    """^(\d{4})-?(\d{2})-?(\d{2})(?:[T ](\d{2}):?(\d{2})(?::?(\d{2})(?:[.,]\d+)?)?)?\s*([Zz]|[+-]\d{2}(?::?\d{2})?)?$""",
)

/** `2024-05-04 20:15:00`, in the panel's time zone (read as local time) unless it names an offset. */
private fun epochSecondsFromText(value: String?, utcOffset: (Long) -> Int): Long? {
    val match = PANEL_TIME.matchEntire(value ?: return null) ?: return null
    val parts = match.groupValues
    val wall = wallClockSeconds(
        parts[1].toInt(),
        parts[2].toInt(),
        parts[3].toInt(),
        parts[4].ifEmpty { "0" }.toInt(),
        parts[5].ifEmpty { "0" }.toInt(),
        parts[6].ifEmpty { "0" }.toInt(),
    )
    val zone = parts[7]
    if (zone.isEmpty()) return localWallClockToEpoch(wall, utcOffset)
    if (zone == "Z" || zone == "z") return wall
    val digits = zone.substring(1).replace(":", "")
    val minutes = digits.substring(0, 2).toInt() * 60 + (if (digits.length >= 4) digits.substring(2, 4).toInt() else 0)
    return wall - (if (zone[0] == '-') -minutes else minutes) * 60L
}

private val BASE64_SHAPE = Regex("^[A-Za-z0-9+/]+={0,2}$")

/**
 * Xtream base64-encodes guide text, but not every panel does: decoded only when it looks like base64 and decodes to
 * valid UTF-8 that is not blank. A plain title like "Tagesschau" is neither.
 */
@OptIn(ExperimentalEncodingApi::class)
internal fun decodeMaybeBase64(value: String?): String? {
    if (value == null) return null
    if (value.length % 4 != 0 || !BASE64_SHAPE.matches(value)) return value
    return try {
        val decoded = Base64.decode(value).decodeToString(throwOnInvalidSequence = true)
        if (decoded.isBlank()) value else decoded
    } catch (e: Exception) {
        value
    }
}
