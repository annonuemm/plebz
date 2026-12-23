package com.edde746.plezy.livetv.playback

import com.edde746.plezy.livetv.LiveTvChannel
import com.edde746.plezy.livetv.LiveTvProgram
import com.edde746.plezy.livetv.liveTvProgramMatchesChannel
import com.edde746.plezy.livetv.scopeKey

/**
 * Plebz: a programme as the live player's channel strip shows it (Plebz 2.x's `LiveChannelStrip` info block): its title
 * (a series' name for an episode), its slot in epoch seconds and its summary.
 */
data class LiveStripProgram(val title: String, val beginsAt: Long?, val endsAt: Long?, val summary: String?)

/**
 * Plebz: a channel of the live player's strip: its [name] (the viewer's rename included), [number], logo address
 * ([logoUrl], null without one: the strip sets the name in the tile) and what airs on it [now] and [next], as last read.
 */
data class LiveStripChannel(
    val key: String,
    val name: String,
    val number: String?,
    val logoUrl: String?,
    val now: LiveStripProgram? = null,
    val next: LiveStripProgram? = null,
)

/** Plebz: a group of the live player's group list: its [name] (the channels' lineup, an IPTV `group-title`) and size. */
data class LiveStripGroup(val name: String, val count: Int)

/**
 * Plebz: the live player's channel and group strips (Plebz 2.x's `LiveChannelStrip` and `LiveGroupStrip`), worked out from
 * the launch's channels: one group narrows the zap list as 2.x's `LiveTvSessionState.activeGroup` does.
 */
object LiveChannelStrip {
    /** The groups of [channels] in the order they first appear, with their sizes; none when they make fewer than two. */
    fun groups(channels: List<LiveTvChannel>): List<LiveStripGroup> {
        val counts = LinkedHashMap<String, Int>()
        for (channel in channels) {
            val lineup = channel.lineup?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            counts[lineup] = (counts[lineup] ?: 0) + 1
        }
        if (counts.size < 2) return emptyList()
        return counts.map { (name, count) -> LiveStripGroup(name, count) }
    }

    /** [channels] narrowed to [group]; all of them without a group, or when the group matches none (never an empty list). */
    fun narrowed(channels: List<LiveTvChannel>, group: String?): List<LiveTvChannel> {
        if (group == null) return channels
        return channels.filter { it.lineup?.trim() == group }.ifEmpty { channels }
    }

    /**
     * What airs at [now] and next on each of [channels] (by [scopeKey]) among [programs]: the guide indexed once by its
     * channel identifier, so thousands of IPTV channels cost one pass rather than a scan each.
     */
    fun airings(programs: List<LiveTvProgram>, channels: List<LiveTvChannel>, now: Long): Map<String, Pair<LiveTvProgram?, LiveTvProgram?>> {
        val byChannel = HashMap<String, MutableList<LiveTvProgram>>()
        for (program in programs) {
            val id = program.channelIdentifier?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            byChannel.getOrPut(id) { mutableListOf() }.add(program)
        }
        val result = HashMap<String, Pair<LiveTvProgram?, LiveTvProgram?>>()
        for (channel in channels) {
            val candidates = (byChannel[channel.key].orEmpty() + channel.identifier?.let { byChannel[it] }.orEmpty())
                .filter { liveTvProgramMatchesChannel(it, channel) }
                .distinct()
                .sortedBy { it.beginsAt ?: Long.MAX_VALUE }
            if (candidates.isEmpty()) continue
            val airing = candidates.firstOrNull { it.isAiringAt(now) }
            val next = candidates.firstOrNull { (it.beginsAt ?: Long.MIN_VALUE) >= (airing?.endsAt ?: now) && it !== airing }
            result[channel.scopeKey] = airing to next
        }
        return result
    }

    /** [program] as the strip shows it. */
    fun program(program: LiveTvProgram?): LiveStripProgram? {
        program ?: return null
        val title = (program.grandparentTitle ?: program.title).takeIf { it.isNotBlank() } ?: return null
        return LiveStripProgram(title, program.beginsAt, program.endsAt, program.summary?.trim()?.takeIf { it.isNotEmpty() })
    }
}
