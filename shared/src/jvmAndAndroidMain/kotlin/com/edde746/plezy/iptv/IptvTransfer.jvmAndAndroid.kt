package com.edde746.plezy.iptv

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import java.util.zip.ZipException

/** Streaming, through the JDK's [Inflater]. */
internal actual fun gzipStreamDecoder(): GzipStreamDecoder = InflaterGzipStreamDecoder()

/**
 * The gzip framing read here (header, trailer, members one after another), the deflate data by [Inflater]: nothing is
 * held but a piece of output at a time. Like `GZIPInputStream`, bytes after a member that don't start another one are
 * ignored (some files are padded).
 */
private class InflaterGzipStreamDecoder : GzipStreamDecoder {
    private enum class State { HEADER, BODY, TRAILER, AFTER }

    private val inflater = Inflater(true)
    private val crc = CRC32()
    private val out = ByteArray(CHUNK_BYTES)

    /** The header or trailer bytes gathered so far, across pieces. */
    private val pending = ByteArrayOutputStream()
    private var state = State.HEADER
    private var members = 0
    private var size = 0L

    override fun write(input: ByteArray, offset: Int, length: Int, output: (ByteArray, Int, Int) -> Unit) {
        var position = offset
        val end = offset + length
        while (position < end) {
            position = when (state) {
                State.HEADER -> header(input, position, end, output) ?: return
                State.BODY -> body(input, position, end, output)
                State.TRAILER -> trailer(input, position, end)
                State.AFTER -> return
            }
        }
    }

    override fun finish(output: (ByteArray, Int, Int) -> Unit) {
        when (state) {
            State.BODY, State.TRAILER -> throw ZipException("the gzip stream is cut short")
            State.HEADER -> if (members == 0) throw ZipException("the gzip stream is cut short")
            State.AFTER -> Unit
        }
    }

    override fun close() = inflater.end()

    /**
     * Gathers the header; once it is whole, carries on with what follows it in the gathered bytes and answers [end].
     * Null when the rest of the input is not another member (only after the first one), which ends the stream.
     */
    private fun header(input: ByteArray, position: Int, end: Int, output: (ByteArray, Int, Int) -> Unit): Int? {
        pending.write(input, position, end - position)
        val bytes = pending.toByteArray()
        val length = headerLength(bytes)
        when {
            length == NOT_GZIP -> {
                if (members == 0) throw ZipException("not a gzip stream")
                state = State.AFTER
                pending.reset()
                return null
            }
            length < 0 -> {
                if (bytes.size > MAX_HEADER_BYTES) throw ZipException("the gzip header is too long")
                return end
            }
        }
        pending.reset()
        inflater.reset()
        crc.reset()
        size = 0
        state = State.BODY
        // Body bytes (and maybe more members) came with the header's last piece.
        val rest = bytes.size - length
        if (rest > 0) write(bytes, length, rest, output)
        return end
    }

    private fun body(input: ByteArray, position: Int, end: Int, output: (ByteArray, Int, Int) -> Unit): Int {
        inflater.setInput(input, position, end - position)
        while (true) {
            val produced = try {
                inflater.inflate(out)
            } catch (e: DataFormatException) {
                throw ZipException("the gzip stream is damaged: ${e.message}")
            }
            if (produced > 0) {
                crc.update(out, 0, produced)
                size += produced
                output(out, 0, produced)
            }
            if (inflater.finished()) {
                state = State.TRAILER
                return end - inflater.remaining
            }
            if (produced == 0) {
                if (inflater.needsInput()) return end
                throw ZipException("the gzip stream needs a dictionary")
            }
        }
    }

    private fun trailer(input: ByteArray, position: Int, end: Int): Int {
        val take = minOf(TRAILER_BYTES - pending.size(), end - position)
        pending.write(input, position, take)
        if (pending.size() < TRAILER_BYTES) return position + take
        val bytes = pending.toByteArray()
        pending.reset()
        if (littleEndian32(bytes, 0) != crc.value) throw ZipException("the gzip stream's checksum is wrong")
        if (littleEndian32(bytes, 4) != (size and 0xFFFFFFFFL)) throw ZipException("the gzip stream's size is wrong")
        members++
        state = State.HEADER
        return position + take
    }

    /** The header's length in [bytes], [INCOMPLETE] while more is needed, or [NOT_GZIP]. */
    private fun headerLength(bytes: ByteArray): Int {
        val n = bytes.size
        if (n >= 1 && bytes[0] != 0x1f.toByte()) return NOT_GZIP
        if (n >= 2 && bytes[1] != 0x8b.toByte()) return NOT_GZIP
        if (n >= 3 && bytes[2] != DEFLATE) return if (members == 0) throw ZipException("unsupported gzip method") else NOT_GZIP
        if (n < 10) return INCOMPLETE
        val flags = bytes[3].toInt()
        var position = 10
        if (flags and FEXTRA != 0) {
            if (position + 2 > n) return INCOMPLETE
            position += 2 + ((bytes[position].toInt() and 0xFF) or ((bytes[position + 1].toInt() and 0xFF) shl 8))
        }
        if (flags and FNAME != 0) position = zeroTerminated(bytes, position) ?: return INCOMPLETE
        if (flags and FCOMMENT != 0) position = zeroTerminated(bytes, position) ?: return INCOMPLETE
        if (flags and FHCRC != 0) position += 2
        return if (position <= n) position else INCOMPLETE
    }

    private fun zeroTerminated(bytes: ByteArray, from: Int): Int? {
        for (index in from until bytes.size) if (bytes[index] == 0.toByte()) return index + 1
        return null
    }

    private fun littleEndian32(bytes: ByteArray, at: Int): Long = (bytes[at].toLong() and 0xFF) or
        ((bytes[at + 1].toLong() and 0xFF) shl 8) or
        ((bytes[at + 2].toLong() and 0xFF) shl 16) or
        ((bytes[at + 3].toLong() and 0xFF) shl 24)

    private companion object {
        const val INCOMPLETE = -1
        const val NOT_GZIP = -2
        const val DEFLATE: Byte = 8
        const val FHCRC = 2
        const val FEXTRA = 4
        const val FNAME = 8
        const val FCOMMENT = 16
        const val TRAILER_BYTES = 8
        const val MAX_HEADER_BYTES = 1024 * 1024
    }
}
