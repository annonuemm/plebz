package com.edde746.plezy.iptv

// Ported from Plebz 2.x's lib/services/iptv/iptv_live_tv_source.dart (_getBytes, _maybeGunzip) and
// xmltv_stream_reader.dart: downloads read piece by piece, unpacked and decoded as they arrive.

import com.edde746.plezy.net.readBody
import com.edde746.plezy.playback.resolve.StreamResolver
import com.edde746.plezy.trackers.ids.gunzip
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpHeaders
import io.ktor.http.decodeURLPart
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

/**
 * Streams [url] to [consume] piece by piece until it ends or [consume] answers false: a web address, or a `file:`
 * address (a playlist copied into the app's storage). Throws [IptvLoadException] for an answer other than 2xx.
 *
 * The shared client follows every redirect but one from https to http, which it leaves standing for the sake of the
 * media servers' tokens. IPTV panels send their guides and playlists on that way all the time, and no such token goes
 * along here, so that hop is followed too, at most [StreamResolver.MAX_REDIRECTS] times.
 */
internal suspend fun HttpClient.iptvDownload(url: String, consume: (ByteArray, Int, Int) -> Boolean) {
    if (url.startsWith("file:")) return readLocalFile(url, consume)
    var address = url
    repeat(StreamResolver.MAX_REDIRECTS + 1) {
        address = iptvHop(url, address, consume) ?: return
    }
    throw IptvLoadException("${iptvUrlLabel(url)} sent more than ${StreamResolver.MAX_REDIRECTS} redirects")
}

/** Streams [address], where [url]'s redirects led, to [consume]; answers where it sends on instead, null once read. */
private suspend fun HttpClient.iptvHop(url: String, address: String, consume: (ByteArray, Int, Int) -> Boolean): String? =
    prepareGet(address).execute { response ->
        val status = response.status.value
        val location = response.headers[HttpHeaders.Location]
        if (status in StreamResolver.REDIRECTS && location != null) {
            StreamResolver.redirectTarget(response.call.request.url, location, allowDowngrade = true)?.let { return@execute it.toString() }
        }
        // Not read: an error page can be as large as anything else.
        if (status !in 200..299) throw IptvLoadException("${iptvUrlLabel(url)} answered HTTP $status")
        response.readBody { body ->
            val chunk = ByteArray(CHUNK_BYTES)
            while (true) {
                val read = body.readAvailable(chunk, 0, chunk.size)
                if (read < 0) break
                currentCoroutineContext().ensureActive()
                if (read > 0 && !consume(chunk, 0, read)) break
            }
        }
        null
    }

/** [url]'s whole answer as text: unpacked when it is gzip or xz, decoded as UTF-8, at most [maxBytes] either way. */
internal suspend fun HttpClient.iptvText(url: String, maxBytes: Long): String {
    val text = StringBuilder()
    val utf8 = Utf8Chunks { text.append(it) }
    val unpacker = IptvUnpacker(maxBytes) { bytes, offset, length -> utf8.write(bytes, offset, length) }
    try {
        iptvDownload(url) { bytes, offset, length ->
            unpacker.write(bytes, offset, length)
            true
        }
        unpacker.finish()
        utf8.finish()
    } finally {
        unpacker.close()
    }
    return text.toString()
}

private suspend fun readLocalFile(url: String, consume: (ByteArray, Int, Int) -> Boolean) = withContext(Dispatchers.IO) {
    val raw = if (url.startsWith("file://")) url.substring("file://".length) else url.substring("file:".length)
    SystemFileSystem.source(Path(raw.decodeURLPart())).buffered().use { source ->
        val chunk = ByteArray(CHUNK_BYTES)
        while (true) {
            val read = source.readAtMostTo(chunk, 0, chunk.size)
            if (read < 0) break
            currentCoroutineContext().ensureActive()
            if (read > 0 && !consume(chunk, 0, read)) break
        }
    }
}

/** [url] as a log or an error may name it: host and file, never the query, where a panel carries the login. */
internal fun iptvUrlLabel(url: String): String {
    if (url.startsWith("file:")) return "local file"
    val afterScheme = url.substringAfter("://", "")
    if (afterScheme.isEmpty()) return "address"
    val path = afterScheme.substringBefore('?').substringBefore('#')
    val host = path.substringBefore('/').substringAfterLast('@')
    val file = path.substringAfter('/', "").split('/').lastOrNull { it.isNotEmpty() }
    return if (file == null) host else "$host/$file"
}

/**
 * Downloaded bytes in, the bytes of the text out: unpacked when they are gzip, told by the magic bytes `1f 8b` rather
 * than by a name (providers name these files whatever they like, and a file served as `application/gzip` arrives
 * packed). At most [maxBytes] may arrive and at most [maxBytes] may come out unpacked, so a gzip bomb, or a stream
 * address entered as a playlist, stops at the cap instead of filling memory ([IptvTooLargeException]).
 *
 * Plebz: xz (the Rytec lists) is told the same way and unpacked by [PlebzXzDecoder].
 */
internal class IptvUnpacker(private val maxBytes: Long, private val output: (ByteArray, Int, Int) -> Unit) {
    var packedBytes = 0L
        private set
    var unpackedBytes = 0L
        private set

    private enum class Kind { PLAIN, GZIP, XZ }

    private val head = ByteArray(XZ_MAGIC.size)
    private var headSize = 0
    private var kind: Kind? = null
    private var packer: GzipStreamDecoder? = null
    private val emit: (ByteArray, Int, Int) -> Unit = { bytes, offset, length ->
        unpackedBytes += length
        if (unpackedBytes > maxBytes) throw IptvTooLargeException(maxBytes)
        output(bytes, offset, length)
    }

    fun write(bytes: ByteArray, offset: Int, length: Int) {
        if (length <= 0) return
        packedBytes += length
        if (packedBytes > maxBytes) throw IptvTooLargeException(maxBytes)
        if (kind != null) return pass(bytes, offset, length)
        // The first bytes tell the packing; a first piece of one byte must not decide it.
        val take = minOf(head.size - headSize, length)
        bytes.copyInto(head, headSize, offset, offset + take)
        headSize += take
        val decided = decide() ?: return
        start(decided)
        pass(head, 0, headSize)
        if (take < length) pass(bytes, offset + take, length - take)
    }

    /** The end of the download: throws when a packed stream stopped short of its end. */
    fun finish() {
        if (kind == null && headSize > 0) {
            start(Kind.PLAIN)
            pass(head, 0, headSize)
        }
        packer?.finish(emit)
    }

    fun close() {
        packer?.close()
        packer = null
    }

    private fun decide(): Kind? {
        if (headSize >= 2 && head[0] == GZIP_MAGIC_0 && head[1] == GZIP_MAGIC_1) return Kind.GZIP
        if ((0 until headSize).all { head[it] == XZ_MAGIC[it] }) return if (headSize == XZ_MAGIC.size) Kind.XZ else null
        return if (headSize < 2 && head[0] == GZIP_MAGIC_0) null else Kind.PLAIN
    }

    private fun start(decided: Kind) {
        kind = decided
        when (decided) {
            Kind.XZ -> packer = PlebzXzDecoder()
            Kind.GZIP -> packer = gzipStreamDecoder()
            Kind.PLAIN -> Unit
        }
    }

    private fun pass(bytes: ByteArray, offset: Int, length: Int) {
        val decoder = packer
        if (decoder != null) decoder.write(bytes, offset, length, emit) else emit(bytes, offset, length)
    }
}

/**
 * UTF-8 bytes in pieces to text in pieces: a character split across two pieces is held back until it is whole, a
 * malformed sequence becomes U+FFFD rather than losing the file (providers serve playlists and guides without a
 * charset; the bytes are UTF-8 in practice), and a byte order mark at the start is dropped.
 */
internal class Utf8Chunks(private val output: (String) -> Unit) {
    private var carry = EMPTY
    private var started = false

    fun write(bytes: ByteArray, offset: Int, length: Int) {
        var data = bytes
        var start = offset
        val end: Int
        if (carry.isEmpty()) {
            end = offset + length
        } else {
            data = carry + bytes.copyOfRange(offset, offset + length)
            start = 0
            end = data.size
            carry = EMPTY
        }
        if (!started) {
            val available = end - start
            val prefix = (0 until minOf(available, BOM.size)).all { data[start + it] == BOM[it] }
            if (prefix && available < BOM.size) {
                carry = data.copyOfRange(start, end)
                return
            }
            started = true
            if (prefix) start += BOM.size
        }
        val cut = completeEnd(data, start, end)
        if (cut > start) output(data.decodeToString(start, cut))
        if (cut < end) carry = data.copyOfRange(cut, end)
    }

    fun finish() {
        if (carry.isNotEmpty()) output(carry.decodeToString())
        carry = EMPTY
    }

    /** Where the last whole character before [end] ends: a lead byte whose sequence runs past [end] is held back. */
    private fun completeEnd(data: ByteArray, start: Int, end: Int): Int {
        var index = end - 1
        val limit = maxOf(start, end - 4)
        while (index >= limit) {
            val byte = data[index].toInt() and 0xFF
            if (byte and 0xC0 != 0x80) {
                val needed = when {
                    byte >= 0xF0 -> 4
                    byte >= 0xE0 -> 3
                    byte >= 0xC0 -> 2
                    else -> 1
                }
                return if (index + needed > end) index else end
            }
            index--
        }
        return end
    }

    private companion object {
        val EMPTY = ByteArray(0)
        val BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    }
}

/** Text in pieces to whole lines (without their `\n`), the last one handed over at [finish]. */
internal class LineSplitter(private val line: (String) -> Unit) {
    private val partial = StringBuilder()

    fun write(text: String) {
        var start = 0
        while (true) {
            val newline = text.indexOf('\n', start)
            if (newline < 0) {
                partial.appendRange(text, start, text.length)
                return
            }
            if (partial.isEmpty()) {
                line(text.substring(start, newline))
            } else {
                partial.appendRange(text, start, newline)
                line(partial.toString())
                partial.clear()
            }
            start = newline + 1
        }
    }

    fun finish() {
        if (partial.isNotEmpty()) line(partial.toString())
        partial.clear()
    }
}

/** A gzip stream unpacked as it arrives, member after member, each checked against its trailer. */
internal interface GzipStreamDecoder {
    /** Unpacks [length] bytes of [input] from [offset], handing what they unpack to to [output] in pieces. */
    fun write(input: ByteArray, offset: Int, length: Int, output: (ByteArray, Int, Int) -> Unit)

    /** The end of the input: throws when it stopped inside a member. */
    fun finish(output: (ByteArray, Int, Int) -> Unit)

    fun close()
}

/** The platform's [GzipStreamDecoder]: streaming on Android and the desktop, [WholeGzipStreamDecoder] on Apple. */
internal expect fun gzipStreamDecoder(): GzipStreamDecoder

/**
 * Keeps the packed stream and unpacks it whole at [finish], through [gunzip]: one member, at most 64 MB unpacked.
 * What the Apple targets use until they have a streaming one.
 */
internal class WholeGzipStreamDecoder : GzipStreamDecoder {
    private val packed = Buffer()

    override fun write(input: ByteArray, offset: Int, length: Int, output: (ByteArray, Int, Int) -> Unit) {
        packed.write(input, offset, offset + length)
    }

    override fun finish(output: (ByteArray, Int, Int) -> Unit) {
        val unpacked = gunzip(packed.readByteArray())
        var start = 0
        while (start < unpacked.size) {
            val length = minOf(CHUNK_BYTES, unpacked.size - start)
            output(unpacked, start, length)
            start += length
        }
    }

    override fun close() = packed.clear()
}

internal const val CHUNK_BYTES = 64 * 1024

private const val GZIP_MAGIC_0 = 0x1f.toByte()
private const val GZIP_MAGIC_1 = 0x8b.toByte()
private val XZ_MAGIC = byteArrayOf(0xFD.toByte(), 0x37, 0x7A, 0x58, 0x5A, 0x00)
