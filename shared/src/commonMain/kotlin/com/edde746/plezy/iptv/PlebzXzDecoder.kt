package com.edde746.plezy.iptv

// Plebz: the xz container (the .xz file format, one LZMA2 filter) for programme guides that come packed so, such as
// the Rytec lists. Kotlin alone, so every target reads them without another library.

/**
 * Unpacks an xz file: the packed bytes are kept as they arrive and unpacked at [finish], handed on in pieces through a
 * window that grows with the data to at most [maxWindow] bytes (what `xz -9` uses). Checked against the file's CRC32 or
 * CRC64 (a SHA-256 is passed over). Throws [IptvLoadException] for a file cut short, damaged, or packed with another filter.
 */
internal class PlebzXzDecoder(private val maxWindow: Int = 64 * 1024 * 1024) : GzipStreamDecoder {
    private var packed = ByteArray(CHUNK_BYTES)
    private var size = 0

    override fun write(input: ByteArray, offset: Int, length: Int, output: (ByteArray, Int, Int) -> Unit) {
        if (size + length > packed.size) packed = packed.copyOf(maxOf(packed.size * 2, size + length))
        input.copyInto(packed, size, offset, offset + length)
        size += length
    }

    override fun finish(output: (ByteArray, Int, Int) -> Unit) {
        val input = XzInput(packed, size)
        try {
            do stream(input, output) while (anotherStream(input))
        } finally {
            close()
        }
    }

    override fun close() {
        packed = ByteArray(0)
        size = 0
    }

    private fun stream(input: XzInput, output: (ByteArray, Int, Int) -> Unit) {
        for (magic in MAGIC) if (input.byte() != magic) damaged("no xz header")
        val flagsAt = input.position
        val reserved = input.byte()
        val check = input.byte()
        if (reserved != 0 || check > 15) damaged("unknown stream flags")
        input.requireCrc32(flagsAt)
        val window = XzWindow(maxWindow, output)
        val lzma = XzLzma2(input, window)
        while (true) {
            val headerAt = input.position
            val headerSize = input.byte()
            if (headerSize == 0) return index(input, headerAt, check)
            block(input, headerAt, (headerSize + 1) * 4, check, window, lzma)
        }
    }

    private fun block(input: XzInput, headerAt: Int, headerSize: Int, check: Int, window: XzWindow, lzma: XzLzma2) {
        val flags = input.byte()
        if (flags and 0x3F != 0) unsupported()
        if (flags and 0x40 != 0) input.number()
        if (flags and 0x80 != 0) input.number()
        if (input.number() != LZMA2_FILTER || input.number() != 1L) unsupported()
        val dictionary = input.byte()
        if (dictionary > 40) damaged("unknown dictionary size")
        val end = headerAt + headerSize - 4
        if (input.position > end) damaged("block header too short")
        while (input.position < end) if (input.byte() != 0) damaged("block header padding")
        input.requireCrc32(headerAt)

        val dataAt = input.position
        val sum = when (check) {
            1 -> XzCheck.crc32()
            4 -> XzCheck.crc64()
            else -> null
        }
        window.start(if (dictionary == 40) Long.MAX_VALUE else (2L or (dictionary and 1).toLong()) shl (dictionary / 2 + 11), sum)
        lzma.block()
        window.flush()
        while ((input.position - dataAt) % 4 != 0) if (input.byte() != 0) damaged("block padding")
        val stored = CHECK_SIZES[check]
        if (sum == null) input.skip(stored) else if (input.littleEndian(stored) != sum.value) damaged("checksum")
    }

    /** The list of blocks and the footer: only that they are there and whole, the blocks were read one after another. */
    private fun index(input: XzInput, indexAt: Int, check: Int) {
        repeat(input.number().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) {
            input.number()
            input.number()
        }
        while ((input.position - indexAt) % 4 != 0) if (input.byte() != 0) damaged("index padding")
        input.requireCrc32(indexAt)
        input.skip(8)
        if (input.byte() != 0 || input.byte() != check || input.byte() != 'Y'.code || input.byte() != 'Z'.code) damaged("footer")
    }

    /** Whether another stream follows this one, past the zero bytes that may stand between them. */
    private fun anotherStream(input: XzInput): Boolean {
        while (input.position < size && packed[input.position] == 0.toByte()) input.skip(1)
        return input.position < size
    }

    private companion object {
        val MAGIC = intArrayOf(0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00)
        val CHECK_SIZES = intArrayOf(0, 4, 4, 4, 8, 8, 8, 16, 16, 16, 32, 32, 32, 64, 64, 64)
        const val LZMA2_FILTER = 0x21L
    }
}

private fun damaged(what: String): Nothing = throw IptvLoadException("the xz file is damaged: $what")

private fun unsupported(): Nothing = throw IptvLoadException("the xz file is packed in a way that is not supported")

/** The packed bytes with a position in them; reading past the end says the file is cut short. */
private class XzInput(val bytes: ByteArray, val size: Int) {
    var position = 0

    fun byte(): Int {
        if (position >= size) damaged("cut short")
        return bytes[position++].toInt() and 0xFF
    }

    fun skip(count: Int) {
        if (count > size - position) damaged("cut short")
        position += count
    }

    /** A number in groups of seven bits, the lowest first. */
    fun number(): Long {
        var value = 0L
        for (shift in 0 until 63 step 7) {
            val byte = byte()
            value = value or ((byte and 0x7F).toLong() shl shift)
            if (byte and 0x80 == 0) return value
        }
        damaged("number too long")
    }

    fun littleEndian(count: Int): Long {
        var value = 0L
        for (index in 0 until count) value = value or (byte().toLong() shl (8 * index))
        return value
    }

    /** Reads the CRC32 that covers everything from [from] up to here. */
    fun requireCrc32(from: Int) {
        val sum = XzCheck.crc32().apply { update(bytes, from, position - from) }
        if (littleEndian(4) != sum.value) damaged("header checksum")
    }
}

/** A reflected CRC of up to 64 bits. */
private class XzCheck(private val table: LongArray, private val mask: Long) {
    private var state = mask
    val value: Long get() = state xor mask

    fun update(bytes: ByteArray, offset: Int, length: Int) {
        var crc = state
        for (index in offset until offset + length) crc = table[((crc xor bytes[index].toLong()) and 0xFF).toInt()] xor (crc ushr 8)
        state = crc
    }

    companion object {
        private val TABLE32 by lazy { table(0xEDB88320L) }
        private val TABLE64 by lazy { table(-0x3693a86a2878f0beL) } // 0xC96C5795D7870F42

        fun crc32() = XzCheck(TABLE32, 0xFFFFFFFFL)
        fun crc64() = XzCheck(TABLE64, -1L)

        private fun table(polynomial: Long) = LongArray(256) { index ->
            var crc = index.toLong()
            repeat(8) { crc = if (crc and 1L != 0L) (crc ushr 1) xor polynomial else crc ushr 1 }
            crc
        }
    }
}

/** What was unpacked last, for matches to copy from, and the way out: each stretch is checked and handed on once. */
private class XzWindow(private val maxWindow: Int, private val output: (ByteArray, Int, Int) -> Unit) {
    private var bytes = ByteArray(CHUNK_BYTES)
    private var limit = 0
    private var position = 0
    private var flushed = 0
    private var filled = 0
    private var sum: XzCheck? = null

    /** The low bits of how much was written since the last [reset], which the coder's contexts go by. */
    var written = 0
        private set

    fun start(dictionary: Long, check: XzCheck?) {
        limit = dictionary.coerceIn(CHUNK_BYTES.toLong(), maxWindow.toLong()).toInt()
        if (bytes.size > limit) bytes = ByteArray(limit)
        sum = check
        reset()
    }

    fun reset() {
        flush()
        position = 0
        flushed = 0
        filled = 0
        written = 0
    }

    fun flush() {
        if (position > flushed) {
            sum?.update(bytes, flushed, position - flushed)
            output(bytes, flushed, position - flushed)
        }
        flushed = position
    }

    fun put(byte: Byte) {
        if (position == bytes.size) makeRoom()
        bytes[position++] = byte
        written++
        if (filled < position) filled = position
    }

    /** The byte [distance] back (0: the last one); before the first byte, 0. */
    fun back(distance: Int): Int {
        if (filled == 0) return 0
        var index = position - 1 - distance
        if (index < 0) index += bytes.size
        if (index < 0) damaged("match outside the window")
        return bytes[index].toInt() and 0xFF
    }

    fun copy(distance: Int, length: Int) {
        if (distance < 0 || distance >= filled) damaged("match outside the window")
        repeat(length) {
            // Before the byte is taken: growing keeps the distances, wrapping round needs the full window.
            if (position == bytes.size) makeRoom()
            put(back(distance).toByte())
        }
    }

    private fun makeRoom() {
        if (bytes.size < limit) {
            bytes = bytes.copyOf(minOf(limit.toLong(), bytes.size * 2L).toInt())
        } else {
            flush()
            position = 0
            flushed = 0
        }
    }
}

/** LZMA2: chunks of LZMA or plain bytes, the coder's state carried from one to the next unless a chunk resets it. */
private class XzLzma2(private val input: XzInput, private val window: XzWindow) {
    private val isMatch = IntArray(STATES shl 4)
    private val isRep = IntArray(STATES)
    private val isRep0 = IntArray(STATES)
    private val isRep1 = IntArray(STATES)
    private val isRep2 = IntArray(STATES)
    private val isRep0Long = IntArray(STATES shl 4)
    private val slots = Array(4) { IntArray(64) }
    private val special = IntArray(128)
    private val align = IntArray(16)
    private val matchLength = Lengths()
    private val repLength = Lengths()
    private var literals = IntArray(0)

    private var literalContext = 0
    private var literalMask = 0
    private var positionMask = 0
    private var state = 0
    private val reps = IntArray(4)

    private var range = 0
    private var code = 0
    private var chunkEnd = 0

    fun block() {
        var dictionaryReady = false
        var propertiesReady = false
        while (true) {
            val control = input.byte()
            if (control == 0) return
            if (control >= 0xE0 || control == 1) {
                window.reset()
                dictionaryReady = true
            } else if (!dictionaryReady) {
                damaged("no dictionary reset")
            }
            if (control < 0x80) {
                if (control > 2) damaged("unknown chunk")
                repeat(big16() + 1) { window.put(input.byte().toByte()) }
                continue
            }
            val unpacked = ((control and 0x1F) shl 16) + big16() + 1
            val packed = big16() + 1
            if (control >= 0xC0) {
                properties(input.byte())
                propertiesReady = true
            } else if (!propertiesReady) {
                damaged("no coder properties")
            }
            if (control >= 0xA0) resetState()
            chunk(unpacked, packed)
        }
    }

    private fun big16(): Int = (input.byte() shl 8) or input.byte()

    private fun properties(byte: Int) {
        if (byte >= 225) damaged("coder properties")
        literalContext = byte % 9
        val literalPosition = byte / 9 % 5
        if (literalContext + literalPosition > 4) damaged("coder properties")
        literalMask = (1 shl literalPosition) - 1
        positionMask = (1 shl (byte / 45)) - 1
        literals = IntArray(0x300 shl (literalContext + literalPosition))
    }

    private fun resetState() {
        state = 0
        reps.fill(0)
        for (probabilities in listOf(isMatch, isRep, isRep0, isRep1, isRep2, isRep0Long, special, align, literals, *slots)) probabilities.fill(HALF)
        matchLength.reset()
        repLength.reset()
    }

    private fun chunk(unpacked: Int, packed: Int) {
        chunkEnd = input.position + packed
        if (packed < 5 || chunkEnd > input.size) damaged("cut short")
        if (input.byte() != 0) damaged("coder start")
        code = (big16() shl 16) or big16()
        range = -1
        var left = unpacked
        while (left > 0) {
            val place = window.written and positionMask
            if (bit(isMatch, (state shl 4) + place) == 0) {
                literal()
                left--
                continue
            }
            val length = if (bit(isRep, state) == 0) match(place) else repeated(place)
            if (length > left) damaged("match past its chunk")
            window.copy(reps[0], length)
            left -= length
        }
        normalize()
        if (code != 0 || input.position != chunkEnd) damaged("chunk end")
    }

    private fun literal() {
        val base = 0x300 * (((window.written and literalMask) shl literalContext) + (window.back(0) ushr (8 - literalContext)))
        var symbol = 1
        if (state >= 7) {
            var match = window.back(reps[0])
            while (symbol < 0x100) {
                val matchBit = (match ushr 7) and 1
                match = match shl 1
                val bit = bit(literals, base + ((1 + matchBit) shl 8) + symbol)
                symbol = (symbol shl 1) or bit
                if (bit != matchBit) break
            }
        }
        while (symbol < 0x100) symbol = (symbol shl 1) or bit(literals, base + symbol)
        window.put(symbol.toByte())
        state = if (state < 4) 0 else if (state < 10) state - 3 else state - 6
    }

    private fun match(place: Int): Int {
        reps[3] = reps[2]
        reps[2] = reps[1]
        reps[1] = reps[0]
        val length = matchLength.read(place)
        state = if (state < 7) 7 else 10
        val slot = tree(slots[minOf(length - 2, 3)], 6)
        reps[0] = if (slot < 4) {
            slot
        } else {
            val bits = (slot ushr 1) - 1
            val high = (2 or (slot and 1)) shl bits
            if (slot < 14) {
                high + reverseTree(special, high - slot, bits)
            } else {
                high + (direct(bits - 4) shl 4) + reverseTree(align, 0, 4)
            }
        }
        return length
    }

    private fun repeated(place: Int): Int {
        if (bit(isRep0, state) == 0) {
            if (bit(isRep0Long, (state shl 4) + place) == 0) {
                state = if (state < 7) 9 else 11
                return 1
            }
        } else {
            val distance: Int
            if (bit(isRep1, state) == 0) {
                distance = reps[1]
            } else {
                if (bit(isRep2, state) == 0) {
                    distance = reps[2]
                } else {
                    distance = reps[3]
                    reps[3] = reps[2]
                }
                reps[2] = reps[1]
            }
            reps[1] = reps[0]
            reps[0] = distance
        }
        val length = repLength.read(place)
        state = if (state < 7) 8 else 11
        return length
    }

    private fun normalize() {
        if (range and TOP == 0) {
            if (input.position >= chunkEnd) damaged("chunk cut short")
            code = (code shl 8) or input.byte()
            range = range shl 8
        }
    }

    private fun bit(probabilities: IntArray, index: Int): Int {
        normalize()
        val probability = probabilities[index]
        val bound = (range ushr 11) * probability
        return if (code xor Int.MIN_VALUE < bound xor Int.MIN_VALUE) {
            range = bound
            probabilities[index] = probability + ((2048 - probability) ushr 5)
            0
        } else {
            range -= bound
            code -= bound
            probabilities[index] = probability - (probability ushr 5)
            1
        }
    }

    private fun direct(count: Int): Int {
        var result = 0
        repeat(count) {
            normalize()
            range = range ushr 1
            val below = (code - range) ushr 31
            code -= range and (below - 1)
            result = (result shl 1) or (1 - below)
        }
        return result
    }

    private fun tree(probabilities: IntArray, bits: Int, base: Int = 0): Int {
        var symbol = 1
        repeat(bits) { symbol = (symbol shl 1) or bit(probabilities, base + symbol) }
        return symbol - (1 shl bits)
    }

    private fun reverseTree(probabilities: IntArray, base: Int, bits: Int): Int {
        var symbol = 1
        var result = 0
        for (index in 0 until bits) {
            val bit = bit(probabilities, base + symbol)
            symbol = (symbol shl 1) or bit
            result = result or (bit shl index)
        }
        return result
    }

    private inner class Lengths {
        private val choice = IntArray(2)
        private val low = IntArray(16 shl 3)
        private val mid = IntArray(16 shl 3)
        private val high = IntArray(256)

        fun reset() = listOf(choice, low, mid, high).forEach { it.fill(HALF) }

        fun read(place: Int): Int = when {
            bit(choice, 0) == 0 -> 2 + tree(low, 3, place shl 3)
            bit(choice, 1) == 0 -> 10 + tree(mid, 3, place shl 3)
            else -> 18 + tree(high, 8)
        }
    }

    private companion object {
        const val STATES = 12
        const val HALF = 1024
        const val TOP = -0x1000000
    }
}
