package com.edde746.plezy.iptv

// Ported from Plebz 2.x's lib/services/iptv/xmltv_parser.dart and xmltv_stream_reader.dart: an XMLTV guide read as a
// stream of events, never as a document.

import com.edde746.plezy.presentation.livetv.localUtcOffsetSeconds

/** One `<programme>` of an XMLTV guide, still keyed by its XMLTV channel id. Times are epoch seconds. */
data class XmltvProgramme(
    /** The `channel` attribute: what a channel's `tvg-id` matches. */
    val channelId: String,
    val title: String,
    val start: Long,
    val stop: Long,
    /** `<sub-title>`: the episode's title, or for a sports broadcast often the pairing under the competition's name. */
    val subTitle: String? = null,
    val description: String? = null,
    /** `<category>` tags, in document order. */
    val categories: List<String> = emptyList(),
    val country: String? = null,
    /** `<date>`, reduced to its year (guides write `2019` or `20190411`). */
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val icon: String? = null,
)

/** What one guide yielded for the channels it was read for. */
data class XmltvGuide(
    val programmes: List<XmltvProgramme> = emptyList(),
    /** XMLTV channel id → the normalized display name that matched; only ids not already asked for by tvg-id. */
    val matchedChannelNames: Map<String, String> = emptyMap(),
    /** XMLTV channel id → the logo its `<channel>` block names in `<icon>`, for the ids asked for or matched by name. */
    val channelIcons: Map<String, String> = emptyMap(),
)

/**
 * An XMLTV time (`YYYYMMDDhhmm[ss] [±hhmm]`) as epoch seconds, or null for anything else. The offset is optional in
 * the wild; without one the time is the guide's local time, the best assumption there is ([utcOffset], the device's
 * zone by default).
 */
fun parseXmltvTime(value: String?, utcOffset: (epochMillis: Long) -> Int = ::localUtcOffsetSeconds): Long? {
    val match = XMLTV_TIME.matchEntire(value?.trimText() ?: return null) ?: return null
    val parts = match.groupValues
    val wall = wallClockSeconds(
        parts[1].toInt(),
        parts[2].toInt(),
        parts[3].toInt(),
        parts[4].toInt(),
        parts[5].toInt(),
        parts[6].ifEmpty { "0" }.toInt(),
    )
    val offset = parts[7]
    if (offset.isEmpty()) return localWallClockToEpoch(wall, utcOffset)
    val minutes = offset.substring(1, 3).toInt() * 60 + offset.substring(3, 5).toInt()
    return wall - (if (offset[0] == '-') -minutes else minutes) * 60L
}

/**
 * The keys a channel [name] may be known by: its words lowercased and joined, and every form with a trailing quality
 * word removed. One side writing "ZDF HD" where the other writes "ZDF" is the commonest reason a guide and a playlist
 * disagree about a name, and either side may carry the marker, so both register every variant and meet in the middle.
 *
 * Stripping works on whole words, never on letters: "ZDF HD" joins to `zdfhd`, which ends with `fhd` without carrying
 * that marker. Markers written together ("HDraw", "FHDraw") are one marker word; a name is never stripped to nothing.
 */
fun xmltvChannelNameVariants(name: String): Set<String> {
    val words = name.lowercase().split(NAME_SEPARATOR).filter { it.isNotEmpty() }.toMutableList()
    val variants = LinkedHashSet<String>()
    while (words.isNotEmpty()) {
        variants += words.joinToString("")
        if (!GLUED_QUALITY.matches(words.last()) || words.size == 1) break
        words.removeAt(words.lastIndex)
    }
    return variants
}

/**
 * Reads an XMLTV guide as its text arrives ([feed] the pieces in order, then [finish]), event by event: providers ship
 * guides of tens of megabytes (100+ unpacked) covering a fortnight, and a document tree of one would hold it all.
 *
 * [channelIds], when given, keeps only those XMLTV ids (a playlist carries a few hundred channels, the guide
 * thousands). [channelNames] widens that: an id whose `<channel>` block declares one of these normalized names
 * ([xmltvChannelNameVariants]) is kept too, which rescues a playlist whose tvg-ids don't line up with its guide (it
 * relies on the `<channel>` blocks preceding the programmes, as every guide writes them). [from]..[to] (epoch seconds,
 * either open) keeps only airings that run into that window.
 */
class XmltvReader(
    private val channelIds: Set<String>? = null,
    private val channelNames: Set<String> = emptySet(),
    private val from: Long? = null,
    private val to: Long? = null,
    private val utcOffset: (epochMillis: Long) -> Int = ::localUtcOffsetSeconds,
) {
    private val programmes = ArrayList<XmltvProgramme>()
    private val matchedChannelNames = LinkedHashMap<String, String>()
    private val channelIcons = LinkedHashMap<String, String>()
    private val tokenizer = XmlTokenizer(Events())

    private var channelId: String? = null
    private var start: Long? = null
    private var stop: Long? = null
    private var title: String? = null
    private var subTitle: String? = null
    private var description: String? = null
    private var categories: MutableList<String>? = null
    private var country: String? = null
    private var year: Int? = null
    private var icon: String? = null
    private var episode: Int? = null
    private var season: Int? = null
    private var episodeSystem: String? = null
    private val text = StringBuilder()
    private var hasText = false
    private var inProgramme = false
    private var keep = false

    /** The `<channel>` block being read for its names, when names are asked for. */
    private var channelBlockId: String? = null

    /** Every declaration block, not only those read for their names: the logo is wanted for channels known by id too. */
    private var declaredChannelId: String? = null

    fun feed(text: CharSequence) = tokenizer.feed(text)

    /** The guide read: what [feed] brought, the channel logos narrowed to the channels it was read for. */
    fun finish(): XmltvGuide {
        tokenizer.finish()
        val icons = channelIcons.filterKeys { id -> channelIds?.contains(id) != false || id in matchedChannelNames }
        return XmltvGuide(programmes.toList(), matchedChannelNames.toMap(), icons)
    }

    private fun reset() {
        channelId = null
        start = null
        stop = null
        title = null
        subTitle = null
        description = null
        categories = null
        country = null
        year = null
        icon = null
        episode = null
        season = null
        episodeSystem = null
        clearText()
    }

    private fun clearText() {
        text.clear()
        hasText = false
    }

    private fun wanted(begins: Long?, ends: Long?): Boolean {
        if (begins == null || ends == null) return false
        return (from == null || ends >= from) && (to == null || begins <= to)
    }

    private inner class Events : XmlEvents {
        override val wantsText: Boolean get() = (inProgramme && keep) || channelBlockId != null

        override fun start(name: String, attributes: XmlAttributes, selfClosing: Boolean) {
            when (name) {
                // The declaration block, not an airing: read for the names this id answers to and its logo.
                "channel" -> if (!selfClosing) {
                    declaredChannelId = attributes.value("id")
                    if (channelNames.isNotEmpty()) channelBlockId = attributes.value("id")
                }
                // An empty programme has neither title nor end tag: nothing to read.
                "programme" -> if (!selfClosing) {
                    inProgramme = true
                    reset()
                    val id = attributes.value("channel")
                    channelId = id
                    start = parseXmltvTime(attributes.value("start"), utcOffset)
                    stop = parseXmltvTime(attributes.value("stop"), utcOffset)
                    keep = id != null &&
                        (channelIds == null || id in channelIds || id in matchedChannelNames) &&
                        wanted(start, stop)
                }
                "icon" -> if (inProgramme) {
                    if (keep && icon == null) icon = attributes.value("src")
                } else {
                    val id = declaredChannelId
                    val src = attributes.value("src")
                    if (id != null && src != null && id !in channelIcons) channelIcons[id] = src
                }
                "episode-num" -> if (inProgramme && keep) episodeSystem = attributes.value("system")
            }
            // A self-closing element has no end, so its text can never arrive: a sibling's text must not leak in.
            clearText()
        }

        override fun text(text: String) {
            this@XmltvReader.text.append(text)
            hasText = true
        }

        override fun end(name: String) {
            val value = if (hasText) text.toString().trimText().ifEmpty { null } else null
            clearText()
            when (name) {
                "display-name" -> {
                    val id = channelBlockId
                    if (id != null && channelIds?.contains(id) != true && value != null) {
                        val variant = xmltvChannelNameVariants(value).firstOrNull { it in channelNames }
                        if (variant != null && id !in matchedChannelNames) matchedChannelNames[id] = variant
                    }
                }
                "channel" -> {
                    channelBlockId = null
                    declaredChannelId = null
                }
                "title" -> if (keep && title == null) title = value
                "sub-title" -> if (keep && subTitle == null) subTitle = value
                "desc" -> if (keep && description == null) description = value
                // Several per airing, so collected rather than kept once.
                "category" -> if (keep && value != null) (categories ?: ArrayList<String>().also { categories = it }).add(value)
                "country" -> if (keep && country == null) country = value
                // "2019" or "20190411": the year is the first four digits either way.
                "date" -> if (keep && year == null && value != null && value.length >= 4) year = value.substring(0, 4).toIntOrNull()
                "episode-num" -> if (keep && value != null) {
                    val (parsedSeason, parsedEpisode) = episodeNumbers(value, episodeSystem)
                    if (season == null) season = parsedSeason
                    if (episode == null) episode = parsedEpisode
                }
                "programme" -> {
                    val id = channelId
                    val begins = start
                    val ends = stop
                    val heading = title
                    if (keep && id != null && begins != null && ends != null && heading != null) {
                        programmes += XmltvProgramme(
                            channelId = id,
                            title = heading,
                            start = begins,
                            stop = ends,
                            subTitle = subTitle,
                            description = description,
                            categories = categories.orEmpty(),
                            country = country,
                            year = year,
                            season = season,
                            episode = episode,
                            icon = icon,
                        )
                    }
                    inProgramme = false
                    keep = false
                    reset()
                }
            }
        }
    }
}

/** The guide [text] whole; see [XmltvReader]. */
fun parseXmltvGuide(
    text: String,
    channelIds: Set<String>? = null,
    channelNames: Set<String> = emptySet(),
    from: Long? = null,
    to: Long? = null,
    utcOffset: (epochMillis: Long) -> Int = ::localUtcOffsetSeconds,
): XmltvGuide = XmltvReader(channelIds, channelNames, from, to, utcOffset).run {
    feed(text)
    finish()
}

/** The airings of the guide [text], without the name matching. */
fun parseXmltv(text: String, channelIds: Set<String>? = null): List<XmltvProgramme> = parseXmltvGuide(text, channelIds).programmes

/**
 * An XMLTV guide read off bytes as they arrive ([write] each piece, then [finish]): plain, gzip or xz ([IptvUnpacker]),
 * UTF-8, at most [maxBytes] as it arrives and unpacked, never held whole as bytes or as text.
 */
internal class XmltvBytesReader(
    channelIds: Set<String>?,
    channelNames: Set<String>,
    from: Long?,
    to: Long?,
    maxBytes: Long,
    utcOffset: (epochMillis: Long) -> Int = ::localUtcOffsetSeconds,
) {
    private val reader = XmltvReader(channelIds, channelNames, from, to, utcOffset)
    private val text = Utf8Chunks { reader.feed(it) }
    private val unpacker = IptvUnpacker(maxBytes) { bytes, offset, length -> text.write(bytes, offset, length) }

    val packedBytes: Long get() = unpacker.packedBytes
    val unpackedBytes: Long get() = unpacker.unpackedBytes

    fun write(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size) = unpacker.write(bytes, offset, length)

    fun finish(): XmltvGuide {
        unpacker.finish()
        text.finish()
        return reader.finish()
    }

    fun close() = unpacker.close()
}

/** Seconds since the epoch of a wall-clock time read as UTC. Out-of-range fields run over, as Dart's DateTime does. */
internal fun wallClockSeconds(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int): Long =
    epochDay(year, month, day) * 86_400L + hour * 3_600L + minute * 60L + second

/** A wall-clock time ([wallClockSeconds]) in the zone [utcOffset] describes, as epoch seconds. */
internal fun localWallClockToEpoch(wallSeconds: Long, utcOffset: (epochMillis: Long) -> Int): Long {
    val guess = wallSeconds - utcOffset(wallSeconds * 1000)
    return wallSeconds - utcOffset(guess * 1000)
}

/** Days from 1970-01-01 to a proleptic Gregorian date (Howard Hinnant's days_from_civil). */
private fun epochDay(year: Int, month: Int, day: Int): Long {
    val normalizedYear = year.toLong() + (month - 1).floorDiv(12)
    val normalizedMonth = (month - 1).mod(12) + 1
    val y = if (normalizedMonth <= 2) normalizedYear - 1 else normalizedYear
    val era = (if (y >= 0) y else y - 399) / 400
    val yearOfEra = y - era * 400
    val dayOfYear = (153 * ((normalizedMonth + 9) % 12) + 2) / 5 + day - 1
    val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
    return era * 146_097 + dayOfEra - 719_468
}

/**
 * `xmltv_ns` is zero-based (`0.4.` is season 1, episode 5) — the trap of the format; `onscreen` and anything else is
 * read as free text (`S02E05`).
 */
private fun episodeNumbers(value: String, system: String?): Pair<Int?, Int?> {
    if (system == "xmltv_ns") {
        val match = XMLTV_NS.find(value) ?: return null to null
        val season = match.groupValues[1].takeIf { it.isNotEmpty() }?.toIntOrNull()?.plus(1)
        val episode = match.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull()?.plus(1)
        return season to episode
    }
    val match = ONSCREEN.find(value) ?: return null to null
    return match.groupValues[1].toIntOrNull() to match.groupValues[2].toIntOrNull()
}

private val XMLTV_TIME = Regex("""^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})?\s*([+-]\d{4})?$""")
private val XMLTV_NS = Regex("""^\s*(\d+)?\s*\.\s*(\d+)?\s*\.""")
private val ONSCREEN = Regex("""S(\d+)\s*E(\d+)""", RegexOption.IGNORE_CASE)
private val NAME_SEPARATOR = Regex("[^a-z0-9]+")

/** Words that say how a channel is encoded rather than which channel it is. */
private val QUALITY_WORDS = listOf("fullhd", "hevc", "h265", "fhd", "uhd", "shd", "hd", "sd", "4k", "raw")

/** A word of nothing but those markers, written together: guides name whole line-ups "… HDraw". */
private val GLUED_QUALITY = Regex("^(?:${QUALITY_WORDS.joinToString("|")})+$")

// -- XML events --

/** What [XmlTokenizer] reports. Text comes decoded (entities, CDATA), possibly in several pieces. */
internal interface XmlEvents {
    /** Whether text is wanted now: text nobody wants is never decoded. */
    val wantsText: Boolean

    fun start(name: String, attributes: XmlAttributes, selfClosing: Boolean)

    fun text(text: String)

    fun end(name: String)
}

/** A start tag's attributes, read when asked for: most tags of a guide are never asked about theirs. */
internal class XmlAttributes {
    private var source = ""
    private var from = 0
    private var until = 0

    internal fun reset(source: String, from: Int, until: Int) {
        this.source = source
        this.from = from
        this.until = until
    }

    /** The attribute [name], decoded and trimmed; null when absent or empty. */
    fun value(name: String): String? = raw(name)?.trimText()?.ifEmpty { null }

    private fun raw(name: String): String? {
        var index = from
        while (index < until) {
            while (index < until && source[index].isWhitespace()) index++
            val nameStart = index
            while (index < until && source[index] != '=' && !source[index].isWhitespace()) index++
            val nameEnd = index
            while (index < until && source[index].isWhitespace()) index++
            if (index >= until || source[index] != '=') return null
            index++
            while (index < until && source[index].isWhitespace()) index++
            if (index >= until) return null
            val quote = source[index]
            if (quote != '"' && quote != '\'') return null
            val valueEnd = source.indexOf(quote, index + 1)
            if (valueEnd < 0 || valueEnd >= until) return null
            if (nameEnd - nameStart == name.length && source.regionMatches(nameStart, name, 0, name.length)) {
                return decodeXmlEntities(source, index + 1, valueEnd)
            }
            index = valueEnd + 1
        }
        return null
    }
}

/**
 * A forgiving XML tokenizer fed text in pieces: a tag, comment, CDATA section or entity split across two pieces waits
 * for the rest. Comments, processing instructions and the doctype are skipped; a `<` that starts no markup is text.
 * A self-closing element reports its start only, as Dart's `xml` events did. What is left unterminated at [finish]
 * is dropped.
 */
internal class XmlTokenizer(private val events: XmlEvents) {
    private val attributes = XmlAttributes()
    private var pending = ""

    // How far the markup at the start of [pending] was scanned without finding its end, and the scan's state then.
    private var scanned = 0
    private var scanQuote = NO_QUOTE
    private var scanDepth = 0

    fun feed(text: CharSequence) {
        if (text.isEmpty()) return
        pending = if (pending.isEmpty()) text.toString() else pending + text
        drain(final = false)
    }

    fun finish() {
        drain(final = true)
        pending = ""
    }

    private fun drain(final: Boolean) {
        val text = pending
        val end = text.length
        var position = 0
        while (position < end) {
            if (text[position] != '<') {
                val open = text.indexOf('<', position)
                if (open >= 0) {
                    emitText(text, position, open)
                    position = open
                    continue
                }
                // No markup follows yet: the text so far, short of an entity that may still be arriving.
                var until = end
                if (!final) {
                    val amp = text.lastIndexOf('&')
                    if (amp >= position && end - amp <= MAX_ENTITY && text.indexOf(';', amp) < 0) until = amp
                }
                emitText(text, position, until)
                position = until
                break
            }
            if (position + 1 >= end) {
                // A `<` alone at the end: the start of markup still arriving, or at the very end a stray one.
                if (final) {
                    emitText(text, position, end)
                    position = end
                }
                break
            }
            if (!startsMarkup(text[position + 1])) {
                emitText(text, position, position + 1)
                position++
                continue
            }
            val close = markupEnd(text, position, end)
            if (close < 0) {
                // Unterminated: wait for more, unless it can't be markup any more (a stray `<` in a broken file).
                if (!final && end - position <= MAX_MARKUP) break
                resetScan()
                if (final) {
                    position = end
                    break
                }
                emitText(text, position, position + 1)
                position++
                continue
            }
            markup(text, position, close)
            resetScan()
            position = close
        }
        pending = if (position >= end) "" else text.substring(position)
    }

    private fun startsMarkup(char: Char): Boolean =
        char == '/' || char == '!' || char == '?' || char == '_' || char == ':' || char.isLetter() || char.code > 0x7F

    private fun resetScan() {
        scanned = 0
        scanQuote = NO_QUOTE
        scanDepth = 0
    }

    /** The index after the markup starting at [start], or -1 while its end has not arrived. */
    private fun markupEnd(text: String, start: Int, end: Int): Int {
        if (text[start + 1] == '!') {
            if (text.startsWith(COMMENT_OPEN, start)) return terminated(text, start, end, COMMENT_OPEN.length, COMMENT_CLOSE)
            if (text.startsWith(CDATA_OPEN, start)) return terminated(text, start, end, CDATA_OPEN.length, CDATA_CLOSE)
            if (isCutPrefix(text, start, end, COMMENT_OPEN) || isCutPrefix(text, start, end, CDATA_OPEN)) return -1
            return closingBracket(text, start, end, brackets = true)
        }
        if (text[start + 1] == '?') return terminated(text, start, end, 2, PI_CLOSE)
        return closingBracket(text, start, end, brackets = false)
    }

    private fun isCutPrefix(text: String, start: Int, end: Int, literal: String): Boolean {
        val available = end - start
        return available < literal.length && text.regionMatches(start, literal, 0, available)
    }

    private fun terminated(text: String, start: Int, end: Int, openLength: Int, close: String): Int {
        val from = maxOf(start + openLength, start + scanned - (close.length - 1))
        val at = text.indexOf(close, from)
        if (at < 0) {
            scanned = end - start
            return -1
        }
        return at + close.length
    }

    /** The `>` closing a tag (or a declaration, whose `[…]` subset may hold `>`), outside quoted values. */
    private fun closingBracket(text: String, start: Int, end: Int, brackets: Boolean): Int {
        var index = start + maxOf(1, scanned)
        var quote = scanQuote
        var depth = scanDepth
        while (index < end) {
            val char = text[index]
            if (quote != NO_QUOTE) {
                if (char == quote) quote = NO_QUOTE
            } else {
                when (char) {
                    '"', '\'' -> quote = char
                    '[' -> if (brackets) depth++
                    ']' -> if (brackets && depth > 0) depth--
                    '>' -> if (depth == 0) return index + 1
                }
            }
            index++
        }
        scanned = end - start
        scanQuote = quote
        scanDepth = depth
        return -1
    }

    private fun markup(text: String, start: Int, close: Int) {
        when (text[start + 1]) {
            '!' -> if (text.startsWith(CDATA_OPEN, start) && events.wantsText) {
                events.text(text.substring(start + CDATA_OPEN.length, close - CDATA_CLOSE.length))
            }
            '?' -> Unit
            '/' -> events.end(text.substring(start + 2, close - 1).trimText())
            else -> {
                var last = close - 2
                while (last > start && text[last].isWhitespace()) last--
                val selfClosing = text[last] == '/'
                val inner = if (selfClosing) last else close - 1
                var nameEnd = start + 1
                while (nameEnd < inner && !text[nameEnd].isWhitespace()) nameEnd++
                attributes.reset(text, nameEnd, inner)
                events.start(text.substring(start + 1, nameEnd), attributes, selfClosing)
            }
        }
    }

    private fun emitText(text: String, from: Int, until: Int) {
        if (until > from && events.wantsText) events.text(decodeXmlEntities(text, from, until))
    }

    private companion object {
        const val NO_QUOTE = '\u0000'
        const val COMMENT_OPEN = "<!--"
        const val COMMENT_CLOSE = "-->"
        const val CDATA_OPEN = "<![CDATA["
        const val CDATA_CLOSE = "]]>"
        const val PI_CLOSE = "?>"

        /** Longer than any tag a guide writes: past it, an unterminated `<` is taken for text. */
        const val MAX_MARKUP = 1024 * 1024
    }
}

/** [text] from [from] until [until] with its entity and character references resolved; unknown ones stay as written. */
internal fun decodeXmlEntities(text: String, from: Int, until: Int): String {
    var amp = text.indexOf('&', from)
    if (amp < 0 || amp >= until) return text.substring(from, until)
    val out = StringBuilder(until - from)
    var index = from
    while (amp in index until until) {
        out.appendRange(text, index, amp)
        val semicolon = text.indexOf(';', amp + 1)
        val resolved = if (semicolon in amp + 2 until minOf(until, amp + MAX_ENTITY + 1)) entity(text.substring(amp + 1, semicolon)) else null
        if (resolved == null) {
            out.append('&')
            index = amp + 1
        } else {
            out.append(resolved)
            index = semicolon + 1
        }
        amp = text.indexOf('&', index)
        if (amp < 0) break
    }
    if (index < until) out.appendRange(text, index, until)
    return out.toString()
}

private fun entity(name: String): String? = when (name) {
    "amp" -> "&"
    "lt" -> "<"
    "gt" -> ">"
    "quot" -> "\""
    "apos" -> "'"
    else -> {
        val code = when {
            name.startsWith("#x") || name.startsWith("#X") -> name.substring(2).toIntOrNull(16)
            name.startsWith("#") -> name.substring(1).toIntOrNull()
            else -> null
        }
        if (code == null || code <= 0 || code > 0x10FFFF || code in 0xD800..0xDFFF) {
            null
        } else if (code < 0x10000) {
            code.toChar().toString()
        } else {
            val offset = code - 0x10000
            charArrayOf((0xD800 + (offset shr 10)).toChar(), (0xDC00 + (offset and 0x3FF)).toChar()).concatToString()
        }
    }
}

/** The longest entity reference looked for (`&#x10FFFF;`), the `&` and `;` included. */
private const val MAX_ENTITY = 12
