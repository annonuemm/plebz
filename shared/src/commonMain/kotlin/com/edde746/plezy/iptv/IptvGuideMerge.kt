package com.edde746.plezy.iptv

// Ported from Plebz 2.x: the guide merge and the guide logos of lib/services/iptv/iptv_live_tv_source.dart
// (_loadXmltvGuides, withEpgLogo) and the timeline of lib/screens/livetv/tabs/guide_tab_fork.dart (guideTimeline).

/**
 * Builds one [IptvGuide] for [channels] out of XMLTV guides [add]ed in order, read for [channelIds] and
 * [channelNames].
 *
 * The first guide to describe a channel owns its timeline: a later guide only fills the holes it leaves. Within one
 * guide, a guide channel matched by id goes before one matched by name, by the same rule. So a second guide adds the
 * channels the first lacks without laying a second timetable over the ones it has (two timetables a few minutes apart
 * printed their titles over each other in the grid). A channel is found in a guide by its tvg-id, or else by its name
 * ([xmltvChannelNameVariants]); channels sharing a tvg-id share their airings. Logos follow the same order.
 *
 * Airings come out as one timeline per channel ([guideTimeline]) and only where they run into [from]..[to].
 */
class IptvGuideMerger(channels: List<IptvChannel>, private val from: Long? = null, private val to: Long? = null) {
    /** Channel keys under each guide identity: the tvg-id, or the key of a channel without one. */
    private val keysByIdentity = LinkedHashMap<String, MutableList<String>>()
    private val ownLogos = HashMap<String, String?>()
    private val byXmltvId = LinkedHashMap<String, String>()
    private val byName = LinkedHashMap<String, String>()

    private val taken = HashMap<String, List<Span>>()
    private val seenStarts = HashMap<String, MutableSet<Long>>()
    private val kept = LinkedHashMap<String, MutableList<XmltvProgramme>>()
    private val logos = LinkedHashMap<String, String>()
    private var guidesRead = 0

    init {
        for (channel in channels) {
            val tvgId = channel.tvgId?.takeIf { it.isNotEmpty() }
            val identity = tvgId ?: channel.key
            keysByIdentity.getOrPut(identity) { ArrayList() } += channel.key
            ownLogos[channel.key] = channel.logo
            if (tvgId != null) byXmltvId[tvgId] = identity
            // The name is the fallback route into a guide: providers ship playlists whose tvg-ids match nothing they
            // also serve as XMLTV.
            for (variant in xmltvChannelNameVariants(channel.name)) byName.getOrPut(variant) { identity }
        }
    }

    /** The XMLTV ids a guide is read for: the channels' tvg-ids. */
    val channelIds: Set<String> get() = byXmltvId.keys

    /** The normalized names a guide's channel blocks are matched against. */
    val channelNames: Set<String> get() = byName.keys

    /** Whether a guide can attach anything at all; reading one is pointless otherwise. */
    val canMatch: Boolean get() = byXmltvId.isNotEmpty() || byName.isNotEmpty()

    /** Merges the next guide, read for [channelIds] and [channelNames]. */
    fun add(guide: XmltvGuide) {
        guidesRead++
        val resolved = HashMap<String, String>(byXmltvId)
        for ((guideId, variant) in guide.matchedChannelNames) {
            val identity = byName[variant] ?: continue
            resolved.getOrPut(guideId) { identity }
        }
        // Logos by the programmes' rule: the first guide first, and in one guide the id match before the name match.
        for (byId in listOf(true, false)) {
            for ((guideId, logo) in guide.channelIcons) {
                if ((guideId in byXmltvId) != byId) continue
                val identity = resolved[guideId] ?: continue
                logos.getOrPut(identity) { logo }
            }
        }
        val byGuideChannel = LinkedHashMap<String, MutableList<XmltvProgramme>>()
        for (programme in guide.programmes) byGuideChannel.getOrPut(programme.channelId) { ArrayList() } += programme
        val guideChannels = byGuideChannel.keys.filter { it in byXmltvId } + byGuideChannel.keys.filterNot { it in byXmltvId }
        for (guideChannel in guideChannels) {
            val identity = resolved[guideChannel] ?: continue
            val served = ArrayList<Span>()
            val earlier = taken[identity]
            val starts = seenStarts.getOrPut(identity) { HashSet() }
            for (programme in byGuideChannel.getValue(guideChannel).sortedBy { it.start }) {
                if (overlaps(earlier, programme.start, programme.stop)) continue
                if (!starts.add(programme.start)) continue
                kept.getOrPut(identity) { ArrayList() } += programme
                served += Span(programme.start, programme.stop)
            }
            if (served.isNotEmpty()) taken[identity] = union(earlier.orEmpty() + served)
        }
    }

    /**
     * The guide merged so far: each channel's airings as one timeline in the window, and the logos the guides name.
     * A logo goes to [IptvGuide.logos] for a channel whose entry has none, and to [IptvGuide.fallbackLogos] for one
     * whose own logo differs (a playlist's logo can be dead). With no guide read, no logos.
     */
    fun result(): IptvGuide {
        val programmes = LinkedHashMap<String, List<IptvProgramme>>()
        for ((identity, entries) in kept) {
            for (key in keysByIdentity[identity].orEmpty()) {
                val timeline = guideTimeline(entries.map { it.toIptvProgramme(key) }).filter { it.runsInto(from, to) }
                if (timeline.isNotEmpty()) programmes[key] = timeline
            }
        }
        val ownLogo = LinkedHashMap<String, String>()
        val fallback = LinkedHashMap<String, String>()
        if (guidesRead > 0) {
            for ((identity, logo) in logos) {
                for (key in keysByIdentity[identity].orEmpty()) {
                    val own = ownLogos[key]?.trimText()
                    when {
                        own.isNullOrEmpty() -> ownLogo[key] = logo
                        own != logo -> fallback[key] = logo
                    }
                }
            }
        }
        return IptvGuide(programmes = programmes, logos = ownLogo, fallbackLogos = fallback)
    }

    private data class Span(val start: Long, val stop: Long)

    private companion object {
        /** [spans] sorted and merged into disjoint ones, so [overlaps] can search them. */
        fun union(spans: List<Span>): List<Span> {
            val union = ArrayList<Span>()
            for (span in spans.sortedBy { it.start }) {
                val last = union.lastOrNull()
                if (last != null && span.start <= last.stop) {
                    if (span.stop > last.stop) union[union.lastIndex] = Span(last.start, span.stop)
                } else {
                    union += span
                }
            }
            return union
        }

        /** Whether [start]..[stop] runs into any of [union], disjoint and sorted. */
        fun overlaps(union: List<Span>?, start: Long, stop: Long): Boolean {
            if (union.isNullOrEmpty()) return false
            // The last span starting before [stop]: disjoint and sorted, it is also the one reaching furthest.
            var low = 0
            var high = union.size
            while (low < high) {
                val middle = (low + high) ushr 1
                if (union[middle].start < stop) low = middle + 1 else high = middle
            }
            return low > 0 && union[low - 1].stop > start
        }
    }
}

/** [guides], read for [channels] in this order, merged ([IptvGuideMerger]). */
fun mergeGuides(channels: List<IptvChannel>, guides: List<XmltvGuide>, from: Long? = null, to: Long? = null): IptvGuide {
    val merger = IptvGuideMerger(channels, from, to)
    guides.forEach(merger::add)
    return merger.result()
}

/**
 * One channel's airings as a single line through time, the way the grid draws them. Guides overlap: an entry runs
 * past the start of the next (a match listed until 14:56 when the next begins at 14:50), or two guides describe the
 * channel. So an entry ends where the next begins, and one that begins in the same second as an earlier one is
 * dropped (the earlier keeps its slot). Sorted by start; entries that only touch are left alone.
 */
fun guideTimeline(programmes: List<IptvProgramme>): List<IptvProgramme> {
    val timeline = ArrayList<IptvProgramme>(programmes.size)
    for (programme in programmes.sortedBy { it.start }) {
        val previous = timeline.lastOrNull()
        if (previous != null) {
            if (programme.start == previous.start) continue
            if (previous.stop > programme.start) timeline[timeline.lastIndex] = previous.copy(stop = programme.start)
        }
        timeline += programme
    }
    return timeline
}

/** [programmes] as [guideTimeline]s per channel, kept where they run into [from]..[to]. */
internal fun timelinesByChannel(programmes: List<IptvProgramme>, from: Long?, to: Long?): Map<String, List<IptvProgramme>> =
    programmes.groupBy { it.channelKey }
        .mapValues { (_, list) -> guideTimeline(list).filter { it.runsInto(from, to) } }
        .filterValues { it.isNotEmpty() }

/** This channel with the guide's logo where its own entry names none. */
fun IptvChannel.withGuideLogo(guide: IptvGuide): IptvChannel =
    if (logo.isNullOrBlank()) guide.logos[key]?.let { copy(logo = it) } ?: this else this

/** An XMLTV airing on the channel [channelKey]. */
fun XmltvProgramme.toIptvProgramme(channelKey: String): IptvProgramme = IptvProgramme(
    channelKey = channelKey,
    start = start,
    stop = stop,
    title = title,
    subTitle = subTitle,
    description = description,
    category = categories.firstOrNull(),
    icon = icon,
    episode = episodeLabel(season, episode),
)

/** `S2 E5`, `E5` or `S2`; null without either. */
internal fun episodeLabel(season: Int?, episode: Int?): String? = when {
    season != null && episode != null -> "S$season E$episode"
    episode != null -> "E$episode"
    season != null -> "S$season"
    else -> null
}

private fun IptvProgramme.runsInto(from: Long?, to: Long?): Boolean = (from == null || stop >= from) && (to == null || start <= to)
