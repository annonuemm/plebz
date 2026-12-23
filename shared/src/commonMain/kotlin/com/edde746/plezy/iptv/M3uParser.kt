package com.edde746.plezy.iptv

// Ported from Plebz 2.x's lib/services/iptv/m3u_parser.dart.

import io.ktor.http.decodeURLPart

/**
 * One entry of an extended M3U playlist, already split into the parts Live TV needs.
 *
 * @param url the stream URL, always a network address (entries without one are dropped), without the `|header=…` suffix.
 * @param name the text after the `#EXTINF` comma; `tvg-name`, then the URL, when that is empty.
 * @param tvgId the EPG id an XMLTV guide keys on: an entry without one is matched to a guide by its name only.
 * @param number `tvg-chno`, when the provider numbers its channels.
 * @param headers what the stream needs (`#EXTVLCOPT` directives or a pipe-suffixed URL); providers that check the
 *   user agent hand out playlists that play nowhere without them.
 */
data class M3uEntry(
    val url: String,
    val name: String,
    val tvgId: String? = null,
    val tvgName: String? = null,
    val logo: String? = null,
    val group: String? = null,
    val number: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val catchup: M3uCatchup = M3uCatchup(),
)

/**
 * What an entry says about its archive (catch-up), kept with its channel ([IptvChannel.catchup]).
 *
 * @param declaredMode `catchup` / `catchup-type` / `tvg-rec-type`, lowercased, as written.
 * @param source the `catchup-source` / `catchup-template` template.
 * @param days how far back the archive goes.
 */
@kotlinx.serialization.Serializable
data class M3uCatchup(val declaredMode: String? = null, val source: String? = null, val days: Int? = null) {
    val isEmpty: Boolean get() = declaredMode == null && source == null && days == null
}

/**
 * Reads an extended M3U playlist one line at a time, so a playlist can be read as it downloads ([line] each line,
 * then [entries]).
 *
 * Written against what providers actually send rather than the loose spec: attribute order and casing vary
 * (`tvg-ID`, `tvg-id`), the duration may be `-1` or a real number, and the URL sits on one of the lines after `#EXTINF`
 * (providers put `#EXTVLCOPT` or `#EXTGRP` directives in between). Anything unparseable is skipped rather than failing
 * the whole playlist: one malformed entry in a 20,000-line file must not cost every channel.
 *
 * [keepGroup], where given, is asked about each entry's group (the empty string for none): an entry it turns away is
 * not kept at all, so a long playlist cut down to a few groups costs the memory of those few.
 */
class M3uReader(private val keepGroup: ((group: String) -> Boolean)? = null) {
    private val kept = ArrayList<M3uEntry>()
    private var pendingInfo: String? = null
    private var pendingGroup: String? = null
    private var pendingHeaders = LinkedHashMap<String, String>()
    private var header: List<String>? = null

    /** The entries read so far, in playlist order. */
    val entries: List<M3uEntry> get() = kept

    /** The guide addresses the `#EXTM3U` line names (see [m3uGuideUrls]); empty until the first line is read. */
    val guideUrls: List<String> get() = header.orEmpty()

    /** Whether the first line was read, which is all [guideUrls] needs. */
    val headerRead: Boolean get() = header != null

    fun line(raw: String) {
        val line = raw.trimText()
        if (line.isEmpty()) return
        if (header == null) header = if (line.startsWith("#EXTM3U")) guideUrlsOf(line) else emptyList()

        if (line.startsWith("#EXTINF")) {
            pendingInfo = line
            pendingGroup = null
            pendingHeaders = LinkedHashMap()
            return
        }
        // `#EXTGRP:` is the older way of stating a group; it applies to the entry that follows and loses to an
        // explicit `group-title` attribute.
        if (line.startsWith("#EXTGRP:")) {
            pendingGroup = line.substring("#EXTGRP:".length).trimText()
            return
        }
        if (line.startsWith("#EXTVLCOPT:")) {
            readVlcOption(line.substring("#EXTVLCOPT:".length), pendingHeaders)
            return
        }
        // Any other directive (#EXTM3U, comments) is not a URL.
        if (line.startsWith("#")) return

        val info = pendingInfo
        val group = pendingGroup
        val headers = pendingHeaders
        pendingInfo = null
        pendingGroup = null
        pendingHeaders = LinkedHashMap()
        if (info == null) return

        val entry = entryFrom(info, line, group, headers) ?: return
        if (keepGroup?.invoke(entry.group ?: "") != false) kept += entry
    }
}

/** The entries of the playlist [text]; see [M3uReader]. */
fun parseM3uEntries(text: String, keepGroup: ((group: String) -> Boolean)? = null): List<M3uEntry> {
    val reader = M3uReader(keepGroup)
    for (line in text.split('\n')) reader.line(line)
    return reader.entries
}

/** The channels of the playlist [text] for the source [sourceId] ([parseM3uEntries], then [channelsFromM3u]). */
fun parseM3u(text: String, sourceId: String, keepGroup: ((group: String) -> Boolean)? = null): List<IptvChannel> =
    channelsFromM3u(parseM3uEntries(text, keepGroup), sourceId)

/**
 * The guide addresses a playlist names in its `#EXTM3U` line (`url-tvg`, `x-tvg-url` or `tvg-url`, each one address
 * or several split by commas), in the order given, web addresses only.
 */
fun m3uGuideUrls(text: String): List<String> {
    for (raw in text.split('\n')) {
        val line = raw.trimText()
        if (line.isEmpty()) continue
        return if (line.startsWith("#EXTM3U")) guideUrlsOf(line) else emptyList()
    }
    return emptyList()
}

/**
 * Counts every group of a playlist one line at a time, in the order the playlist first names them (the empty string
 * for entries without one): what choosing a source's groups is offered from. Reads no entries.
 */
class M3uGroupCounter {
    private val counted = LinkedHashMap<String, Int>()
    private var pendingGroup: String? = null
    private var pendingExtGrp: String? = null
    private var pending = false

    val counts: Map<String, Int> get() = counted

    fun line(raw: String) {
        val line = raw.trimText()
        if (line.isEmpty()) return
        if (line.startsWith("#EXTINF")) {
            pending = true
            pendingGroup = GROUP_TITLE.find(line)?.groupValues?.get(1)?.trimText()
            pendingExtGrp = null
            return
        }
        if (line.startsWith("#EXTGRP:")) {
            pendingExtGrp = line.substring("#EXTGRP:".length).trimText()
            return
        }
        if (line.startsWith("#") || !pending) return
        pending = false
        if (!isStreamAddress(line)) return
        val group = pendingGroup?.takeIf { it.isNotEmpty() } ?: pendingExtGrp ?: ""
        counted[group] = (counted[group] ?: 0) + 1
    }
}

/** [M3uGroupCounter] over the playlist [text]. */
fun m3uGroupCounts(text: String): Map<String, Int> {
    val counter = M3uGroupCounter()
    for (line in text.split('\n')) counter.line(line)
    return counter.counts
}

/**
 * Playlist entries as the channels of the source [sourceId].
 *
 * The key is `iptv:{sourceId}:{tvg-id}`, or `iptv:{sourceId}:{url}` for an entry without a tvg-id: built from the entry,
 * so favourites keyed by it survive a provider that rotates the token in its stream URLs. A key already taken (the same
 * station listed twice) gets `#{index}` appended, so every key stays unique. A channel the provider does not number is
 * numbered by its position.
 */
fun channelsFromM3u(entries: List<M3uEntry>, sourceId: String): List<IptvChannel> {
    val seen = HashSet<String>()
    return entries.mapIndexed { index, entry ->
        var key = "iptv:$sourceId:${entry.tvgId ?: entry.url}"
        if (!seen.add(key)) {
            key = "$key#$index"
            seen.add(key)
        }
        IptvChannel(
            key = key,
            name = entry.name,
            streamUrl = entry.url,
            headers = entry.headers,
            logo = entry.logo,
            group = entry.group,
            tvgId = entry.tvgId,
            tvgName = entry.tvgName,
            number = entry.number ?: "${index + 1}",
            catchup = entry.catchup.takeUnless { it.isEmpty },
        )
    }
}

private val ATTRIBUTE = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")
private val GROUP_TITLE = Regex("""group-title="([^"]*)"""", RegexOption.IGNORE_CASE)
private val WEB_SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.-]*):")

/**
 * What a playlist may send the player to: the network. The player also opens files and its own pseudo addresses
 * (`file:`, `concat:`, `edl:`), which a playlist from somewhere else has no business naming.
 */
private val STREAM_SCHEMES = setOf("http", "https", "rtsp", "rtsps", "rtmp", "rtmps", "rtp", "udp", "srt", "mms", "mmsh", "mmst")

private fun isStreamAddress(url: String): Boolean = "://" in url && WEB_SCHEME.find(url)?.groupValues?.get(1)?.lowercase() in STREAM_SCHEMES

private fun guideUrlsOf(line: String): List<String> {
    val urls = ArrayList<String>()
    for (match in ATTRIBUTE.findAll(line)) {
        val name = match.groupValues[1].lowercase()
        if (name != "url-tvg" && name != "x-tvg-url" && name != "tvg-url") continue
        for (part in match.groupValues[2].split(',')) {
            val url = part.trimText()
            val scheme = WEB_SCHEME.find(url)?.groupValues?.get(1)?.lowercase()
            if ((scheme == "http" || scheme == "https") && url !in urls) urls += url
        }
    }
    return urls
}

/**
 * VLC's playlist options. Only the two that decide whether a stream plays are read; the rest (`network-caching`,
 * deinterlace hints) are player settings not taken from a playlist.
 */
private fun readVlcOption(option: String, into: MutableMap<String, String>) {
    val separator = option.indexOf('=')
    if (separator <= 0) return
    val name = option.substring(0, separator).trimText().lowercase()
    val value = option.substring(separator + 1).trimText()
    if (value.isEmpty()) return
    when (name) {
        "http-user-agent" -> into["User-Agent"] = value
        "http-referrer" -> into["Referer"] = value
    }
}

/**
 * Kodi-style headers appended to the URL (`…/stream.ts|User-Agent=VLC`). The pipe is not a legal URL character, so
 * everything after the first one is header material.
 */
private fun splitUrlHeaders(url: String): Pair<String, Map<String, String>> {
    val pipe = url.indexOf('|')
    if (pipe < 0) return url to emptyMap()
    val headers = LinkedHashMap<String, String>()
    for (pair in url.substring(pipe + 1).split('&')) {
        val separator = pair.indexOf('=')
        if (separator <= 0) continue
        val name = pair.substring(0, separator).trimText()
        val raw = pair.substring(separator + 1).trimText()
        // Percent-decoded, `+` left a plus; a broken escape keeps the value as written.
        val value = try {
            raw.decodeURLPart()
        } catch (e: Exception) {
            raw
        }
        if (name.isEmpty() || value.isEmpty()) continue
        headers[name] = value
    }
    return url.substring(0, pipe) to headers
}

private fun entryFrom(info: String, rawUrl: String, fallbackGroup: String?, headers: Map<String, String>): M3uEntry? {
    if (rawUrl.isEmpty()) return null
    val (url, urlHeaders) = splitUrlHeaders(rawUrl)
    if (!isStreamAddress(url)) return null

    val attributes = HashMap<String, String>()
    for (match in ATTRIBUTE.findAll(info)) attributes[match.groupValues[1].lowercase()] = match.groupValues[2]

    // The display name is everything after the comma that follows the last attribute: providers put commas in titles
    // ("Sports, HD"), so the split point is the comma after the final closing quote.
    val lastQuote = info.lastIndexOf('"')
    val comma = info.indexOf(',', if (lastQuote == -1) 0 else lastQuote)
    val name = if (comma == -1) "" else info.substring(comma + 1).trimText()
    val tvgName = attributes["tvg-name"]?.trimText()

    return M3uEntry(
        url = url,
        name = name.ifEmpty { tvgName?.takeIf { it.isNotEmpty() } ?: url },
        tvgId = nonEmpty(attributes["tvg-id"]),
        tvgName = nonEmpty(tvgName),
        logo = nonEmpty(attributes["tvg-logo"]),
        group = nonEmpty(attributes["group-title"]) ?: nonEmpty(fallbackGroup),
        number = nonEmpty(attributes["tvg-chno"]),
        // Archive attributes, each looked up under every name generators write it as.
        catchup = M3uCatchup(
            declaredMode = nonEmpty(attributes["catchup"] ?: attributes["catchup-type"] ?: attributes["tvg-rec-type"])?.lowercase(),
            source = nonEmpty(attributes["catchup-source"] ?: attributes["catchup-template"]),
            days = archiveDays(attributes["catchup-days"] ?: attributes["catchup-time"] ?: attributes["tvg-rec"] ?: attributes["timeshift"]),
        ),
        // A header on the URL is the more specific statement, so it wins over the entry's `#EXTVLCOPT`.
        headers = if (urlHeaders.isEmpty()) headers else headers + urlHeaders,
    )
}

private fun nonEmpty(value: String?): String? = value?.trimText()?.takeIf { it.isNotEmpty() }

/**
 * A day count, or null for the absent and the nonsensical. `catchup-time` is seconds in some generators, so anything
 * implausible as days is read as seconds before it is given up on.
 */
private fun archiveDays(raw: String?): Int? {
    val value = raw?.trimText()?.toLongOrNull() ?: return null
    if (value <= 0) return null
    if (value <= 365) return value.toInt()
    val days = value / 86_400
    return if (days > 0) days.toInt() else null
}

/** Trimmed as Plebz 2.x trims (Dart's `trim`): whitespace and the byte order mark. */
internal fun String.trimText(): String = trim { it.isWhitespace() || it == '﻿' }
