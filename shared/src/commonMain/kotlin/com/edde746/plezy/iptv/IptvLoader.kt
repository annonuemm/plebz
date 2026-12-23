package com.edde746.plezy.iptv

// Ported from Plebz 2.x's lib/services/iptv/iptv_live_tv_source.dart (reading playlists, panels and guides) and
// iptv_stream_probing.dart.

import com.edde746.plezy.log.Log
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A provider answered, but not with what was asked for: an HTTP error, a panel refusing the login, no list. */
open class IptvLoadException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** A download, or what it unpacks to, ran past the size cap: dropped before it filled memory. */
class IptvTooLargeException(val limitBytes: Long) : IptvLoadException("larger than ${limitBytes / (1024 * 1024)} MB")

/**
 * The most a playlist, guide or panel answer may take, as it arrives and again unpacked: far above any real guide,
 * but it stops a gzip bomb, or a stream address entered as a playlist, from growing until the app is killed.
 */
const val IPTV_MAX_RESPONSE_BYTES: Long = 256L * 1024 * 1024

/** One group a provider offers: a playlist's `group-title` (with its channel count) or a panel's category. */
data class IptvGroupOption(
    /** What [IptvSource.groups] stores: the group title itself, or the panel's category id. */
    val key: String,
    val label: String,
    val channelCount: Int? = null,
)

/**
 * Reads IPTV sources over [http]: a playlist's or a panel's channels, and the guides for them. Every download is read
 * as it arrives (unpacked when gzip, at most [maxBytes] either way), parsed on [dispatcher]. A failed download throws;
 * cancellation propagates.
 */
class IptvLoader(
    private val http: HttpClient,
    private val maxBytes: Long = IPTV_MAX_RESPONSE_BYTES,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    // Plebz: playlists copied in from a local file ([IptvLocalFiles]).
    private val localFiles: IptvLocalFiles? = null,
) : IptvCatalog {
    private val lock = Mutex()

    /** Playlist URL → the guide addresses its `#EXTM3U` line names, as last read. */
    private val playlistGuides = HashMap<String, List<String>>()

    /**
     * The channels of [source], of its chosen [IptvSource.groups] only (M3U: `group-title`s, the empty string for
     * entries without one; Xtream: category ids). M3U: the playlist ([parseM3u]); Xtream: the categories (their names
     * become the groups; a panel that does not answer them leaves the groups empty) and the streams ([channelsFromXtream]).
     */
    override suspend fun channels(source: IptvSource): List<IptvChannel> = withContext(dispatcher) {
        when (source.kind) {
            IptvSourceKind.M3U -> m3uChannels(source)
            IptvSourceKind.XTREAM -> xtreamChannels(source)
        }
    }

    /**
     * What the guides of [source] say about [channels] from [from] to [to] (epoch seconds): every one of
     * [IptvSource.epgUrls] (M3U without any: the guides its playlist names), then for Xtream the panel's own
     * `xmltv.php`. All download at once and are merged in that order ([IptvGuideMerger]). A guide that fails is left
     * out; when every one fails, this throws. An Xtream panel whose guides bring nothing is asked channel by channel
     * (`get_short_epg`, the first [SHORT_EPG_CHANNELS] of [channels]).
     */
    override suspend fun guide(source: IptvSource, channels: List<IptvChannel>, from: Long, to: Long): IptvGuide = withContext(dispatcher) {
        if (channels.isEmpty()) return@withContext IptvGuide()
        val merger = IptvGuideMerger(channels, from, to)
        val urls = guideUrls(source)
        var read = false
        var failure: Exception? = null
        if (urls.isNotEmpty() && merger.canMatch) {
            val ids = merger.channelIds.toSet()
            val names = merger.channelNames.toSet()
            coroutineScope {
                val reads = urls.map { url -> async { attempt { readGuide(url, ids, names, from, to) } } }
                for ((index, reading) in reads.withIndex()) {
                    reading.await()
                        .onSuccess {
                            merger.add(it)
                            read = true
                        }
                        .onFailure {
                            Log.w(TAG, it) { "IPTV ${source.name}: guide ${iptvUrlLabel(urls[index])} could not be read" }
                            if (failure == null) failure = it as? Exception
                        }
                }
            }
        }
        val guide = merger.result()
        if (source.kind == IptvSourceKind.XTREAM && guide.programmes.isEmpty()) {
            val (programmes, answered) = xtreamShortEpg(source, channels)
            if (!read && !answered) failure?.let { throw it }
            return@withContext guide.copy(programmes = timelinesByChannel(programmes, from, to))
        }
        if (!read) failure?.let { throw it }
        guide
    }

    /**
     * Every group the provider of [source] offers, for choosing its [IptvSource.groups]: the panel's categories, or the
     * playlist's groups with how many channels each holds, in the order the provider names them.
     */
    suspend fun groupOptions(source: IptvSource): List<IptvGroupOption> = withContext(dispatcher) {
        when (source.kind) {
            IptvSourceKind.XTREAM -> XtreamApi.of(source).liveCategories(http, maxBytes).map { (id, name) -> IptvGroupOption(id, name) }
            IptvSourceKind.M3U -> {
                val counter = M3uGroupCounter()
                readLines(playlistUrlOf(source)) { line ->
                    counter.line(line)
                    true
                }
                counter.counts.map { (group, count) -> IptvGroupOption(group, group, count) }
            }
        }
    }

    private suspend fun m3uChannels(source: IptvSource): List<IptvChannel> {
        val url = playlistUrlOf(source)
        // Only the chosen groups: the rest is never kept.
        val chosen = source.groups?.toSet()
        val reader = M3uReader(keepGroup = chosen?.let { groups -> { group: String -> group in groups } })
        readLines(url) { line ->
            reader.line(line)
            true
        }
        lock.withLock { playlistGuides[url] = reader.guideUrls }
        return channelsFromM3u(reader.entries, source.id)
    }

    private suspend fun xtreamChannels(source: IptvSource): List<IptvChannel> {
        val api = XtreamApi.of(source)
        val names = try {
            api.liveCategories(http, maxBytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, e) { "IPTV ${source.name}: the panel's categories could not be read" }
            emptyMap()
        }
        return channelsFromXtream(xtreamStreams(api, source.groups), source.id, api, names)
    }

    /**
     * The panel's live streams, of the chosen categories only. A few are asked for one by one, so the panel sends no
     * more than they hold; past [PER_GROUP_REQUEST_LIMIT], one whole list is cheaper than that many requests, and it is
     * narrowed here. A category that fails is left out; when all do, this throws.
     */
    private suspend fun xtreamStreams(api: XtreamApi, groups: List<String>?): List<JsonElement> {
        if (groups == null) return api.liveStreams(http, maxBytes = maxBytes)
        if (groups.size > PER_GROUP_REQUEST_LIMIT) {
            val chosen = groups.toSet()
            return api.liveStreams(http, maxBytes = maxBytes).filter { row ->
                row is JsonObject && xtreamString(row["category_id"]) in chosen
            }
        }
        val rows = ArrayList<JsonElement>()
        var answered = false
        var failure: Exception? = null
        for (category in groups) {
            attempt { api.liveStreams(http, category, maxBytes) }
                .onSuccess {
                    rows += it
                    answered = true
                }
                .onFailure { if (failure == null) failure = it as? Exception }
        }
        if (!answered) failure?.let { throw it }
        return rows
    }

    /** The guide addresses of [source], in merge order. */
    private suspend fun guideUrls(source: IptvSource): List<String> {
        val own = source.epgUrls.map { it.trim() }.filter { it.isNotEmpty() }
        return when (source.kind) {
            // The addresses the viewer gave win; without any, the playlist's own.
            IptvSourceKind.M3U -> own.ifEmpty { playlistGuideUrls(source) }
            // The panel's own guide first, as in Plebz 2.x: the viewer's addresses fill its holes.
            IptvSourceKind.XTREAM -> listOf(XtreamApi.of(source).xmltvUrl()) + own
        }
    }

    /**
     * The guides the playlist of [source] names: as its last reading found them, or else out of its first line alone
     * (the download stops there).
     */
    private suspend fun playlistGuideUrls(source: IptvSource): List<String> {
        val url = source.playlistUrl?.trim().orEmpty()
        if (url.isEmpty()) return emptyList()
        lock.withLock { playlistGuides[url] }?.let { return it }
        val reader = M3uReader(keepGroup = { false })
        readLines(url) { line ->
            reader.line(line)
            !reader.headerRead
        }
        return reader.guideUrls.also { urls -> lock.withLock { playlistGuides[url] = urls } }
    }

    private suspend fun readGuide(url: String, ids: Set<String>, names: Set<String>, from: Long, to: Long): XmltvGuide {
        val reader = XmltvBytesReader(ids, names, from, to, maxBytes)
        try {
            http.iptvDownload(url) { bytes, offset, length ->
                reader.write(bytes, offset, length)
                true
            }
            return reader.finish()
        } finally {
            reader.close()
        }
    }

    /**
     * The panel's per-channel guide, for a panel without a usable `xmltv.php`: one request per channel, so capped
     * ([SHORT_EPG_CHANNELS]); a channel that fails is skipped. Whether any channel answered comes along.
     */
    private suspend fun xtreamShortEpg(source: IptvSource, channels: List<IptvChannel>): Pair<List<IptvProgramme>, Boolean> {
        val api = XtreamApi.of(source)
        val programmes = ArrayList<IptvProgramme>()
        var answered = false
        for (channel in channels.take(SHORT_EPG_CHANNELS)) {
            val streamId = channel.key.substringAfterLast(':')
            attempt { api.shortEpg(http, streamId, maxBytes = maxBytes) }.onSuccess { rows ->
                answered = true
                programmes += programmesFromXtreamEpg(rows, channel.key)
            }
        }
        if (channels.size > SHORT_EPG_CHANNELS) {
            Log.d(TAG) { "IPTV ${source.name}: guide limited to the first $SHORT_EPG_CHANNELS of ${channels.size} channels" }
        }
        return programmes to answered
    }

    /** The lines of [url]'s text (unpacked, UTF-8) to [line] until it answers false or the text ends. */
    private suspend fun readLines(url: String, line: (String) -> Boolean) {
        var reading = true
        val lines = LineSplitter { if (reading) reading = line(it) }
        val text = Utf8Chunks { lines.write(it) }
        val unpacker = IptvUnpacker(maxBytes) { bytes, offset, length -> text.write(bytes, offset, length) }
        try {
            val local = localFiles?.takeIf { IptvLocalFiles.isLocal(url) }
            if (local != null) {
                local.read(url.trim()) { bytes, offset, length ->
                    unpacker.write(bytes, offset, length)
                    reading
                }
            } else {
                http.iptvDownload(url) { bytes, offset, length ->
                    unpacker.write(bytes, offset, length)
                    reading
                }
            }
            if (reading) {
                unpacker.finish()
                text.finish()
                lines.finish()
            }
        } finally {
            unpacker.close()
        }
    }

    private fun playlistUrlOf(source: IptvSource): String =
        source.playlistUrl?.trim()?.takeIf { it.isNotEmpty() } ?: throw IptvLoadException("the source names no playlist")

    /** [block]'s outcome, failures caught; cancellation is not a failure and goes on up. */
    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    companion object {
        /** How many channels a panel without XMLTV is asked for one by one. */
        const val SHORT_EPG_CHANNELS = 60

        /** Up to how many chosen categories are asked for one by one rather than narrowed out of the whole list. */
        const val PER_GROUP_REQUEST_LIMIT = 20

        private const val TAG = "IptvLoader"
    }
}

/**
 * How many seconds of an IPTV live stream mpv's demuxer studies before playing it (`demuxer-lavf-analyzeduration`).
 * FFmpeg reads a transport stream until every stream it announces has shown its parameters, up to seven seconds: a
 * playlist channel routinely announces streams that send little or nothing, and every zap then waits that long. 1.5 s
 * still covers a group of pictures of the usual length.
 */
const val IPTV_ANALYZE_DURATION_SECONDS: String = "1.5"

/** `demuxer-lavf-analyzeduration` before opening a live stream: [IPTV_ANALYZE_DURATION_SECONDS] for IPTV, mpv's `0` else. */
fun liveAnalyzeDuration(iptv: Boolean): String = if (iptv) IPTV_ANALYZE_DURATION_SECONDS else "0"
