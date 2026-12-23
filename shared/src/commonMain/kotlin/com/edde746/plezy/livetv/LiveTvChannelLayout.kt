package com.edde746.plezy.livetv

import com.edde746.plezy.strings.T
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull

/**
 * Plebz: per-profile Live TV channel & group arrangement (ported from Plebz 2.x's `LiveTvChannelLayout`):
 * which groups and channels are hidden, custom user names for groups and channels, and custom ordering.
 * Provider keys stay intact so renamed items survive reloads and hidden items can always be restored.
 */
data class LiveTvChannelLayout(
    val groupOrder: List<String> = emptyList(),
    val hiddenGroups: Set<String> = emptySet(),
    val channelOrder: Map<String, List<String>> = emptyMap(),
    val hiddenChannels: Set<String> = emptySet(),
    val groupNames: Map<String, String> = emptyMap(),
    val channelNames: Map<String, String> = emptyMap(),
) {
    val isEmpty: Boolean
        get() = groupOrder.isEmpty() &&
            hiddenGroups.isEmpty() &&
            channelOrder.isEmpty() &&
            hiddenChannels.isEmpty() &&
            groupNames.isEmpty() &&
            channelNames.isEmpty()

    fun isGroupHidden(groupKey: String): Boolean = groupKey in hiddenGroups

    fun isChannelHidden(channelKey: String): Boolean = channelKey in hiddenChannels

    /** Whether [channel] is hidden directly or via its group. */
    fun hides(channel: LiveTvChannel): Boolean =
        isGroupHidden(liveTvLayoutGroupKey(channel)) || isChannelHidden(liveTvLayoutChannelKey(channel))

    fun withGroupHidden(groupKey: String, hidden: Boolean): LiveTvChannelLayout = copy(
        hiddenGroups = if (hidden) hiddenGroups + groupKey else hiddenGroups - groupKey,
    )

    fun withChannelHidden(channelKey: String, hidden: Boolean): LiveTvChannelLayout = copy(
        hiddenChannels = if (hidden) hiddenChannels + channelKey else hiddenChannels - channelKey,
    )

    /** Renames [groupKey] to [name], or restores the provider's original name when [name] is null/blank. */
    fun withGroupName(groupKey: String, name: String?): LiveTvChannelLayout {
        val trimmed = name?.trim().orEmpty()
        val updated = if (trimmed.isEmpty()) groupNames - groupKey else groupNames + (groupKey to trimmed)
        return copy(groupNames = updated)
    }

    /** Renames [channelKey] to [name], or restores the provider's original name when [name] is null/blank. */
    fun withChannelName(channelKey: String, name: String?): LiveTvChannelLayout {
        val trimmed = name?.trim().orEmpty()
        val updated = if (trimmed.isEmpty()) channelNames - channelKey else channelNames + (channelKey to trimmed)
        return copy(channelNames = updated)
    }

    fun withGroupOrder(order: List<String>): LiveTvChannelLayout = copy(groupOrder = order.toList())

    fun withChannelOrder(groupKey: String, order: List<String>): LiveTvChannelLayout =
        copy(channelOrder = channelOrder + (groupKey to order.toList()))

    fun encode(): String {
        val obj = buildJsonObject {
            if (groupOrder.isNotEmpty()) {
                put("groupOrder", buildJsonArray { groupOrder.forEach { add(JsonPrimitive(it)) } })
            }
            if (hiddenGroups.isNotEmpty()) {
                put("hiddenGroups", buildJsonArray { hiddenGroups.forEach { add(JsonPrimitive(it)) } })
            }
            if (channelOrder.isNotEmpty()) {
                put(
                    "channelOrder",
                    buildJsonObject {
                        for ((group, order) in channelOrder) {
                            if (order.isNotEmpty()) {
                                put(group, buildJsonArray { order.forEach { add(JsonPrimitive(it)) } })
                            }
                        }
                    },
                )
            }
            if (hiddenChannels.isNotEmpty()) {
                put("hiddenChannels", buildJsonArray { hiddenChannels.forEach { add(JsonPrimitive(it)) } })
            }
            if (groupNames.isNotEmpty()) {
                put("groupNames", buildJsonObject { groupNames.forEach { (k, v) -> put(k, JsonPrimitive(v)) } })
            }
            if (channelNames.isNotEmpty()) {
                put("channelNames", buildJsonObject { channelNames.forEach { (k, v) -> put(k, JsonPrimitive(v)) } })
            }
        }
        return obj.toString()
    }

    companion object {
        val EMPTY = LiveTvChannelLayout()

        /** Tolerant JSON decode: corrupted or unexpected data falls back to [EMPTY] instead of hiding channels. */
        fun decode(raw: String?): LiveTvChannelLayout {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return EMPTY
            val parsed = runCatching { Json.parseToJsonElement(trimmed) }.getOrNull() as? JsonObject ?: return EMPTY
            fun stringList(key: String): List<String> =
                (parsed[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }
                    ?: emptyList()
            fun stringMap(key: String): Map<String, String> {
                val obj = parsed[key] as? JsonObject ?: return emptyMap()
                return buildMap {
                    for ((k, v) in obj) {
                        val value = (v as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull
                        if (!value.isNullOrEmpty()) put(k, value)
                    }
                }
            }
            val channelOrderMap = buildMap {
                val obj = parsed["channelOrder"] as? JsonObject ?: return@buildMap
                for ((groupKey, v) in obj) {
                    val list = (v as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }.orEmpty()
                    if (list.isNotEmpty()) put(groupKey, list)
                }
            }
            return LiveTvChannelLayout(
                groupOrder = stringList("groupOrder"),
                hiddenGroups = stringList("hiddenGroups").toSet(),
                channelOrder = channelOrderMap,
                hiddenChannels = stringList("hiddenChannels").toSet(),
                groupNames = stringMap("groupNames"),
                channelNames = stringMap("channelNames"),
            )
        }
    }
}

/** The stable key under which [channel] is stored in [LiveTvChannelLayout]. */
fun liveTvLayoutChannelKey(channel: LiveTvChannel): String = channel.scopeKey

/** The group key [channel] belongs to (empty string for ungrouped Plex/Jellyfin channels). */
fun liveTvLayoutGroupKey(channel: LiveTvChannel): String = liveTvNonEmpty(channel.lineup) ?: ""

/**
 * Applies [layout] to [channels]: drops hidden groups/channels, stamps custom channel display names, and applies
 * custom group and per-group channel ordering while leaving unarranged channels in their original order.
 */
fun applyLiveTvChannelLayout(
    channels: List<LiveTvChannel>,
    layout: LiveTvChannelLayout,
): List<LiveTvChannel> {
    if (layout.isEmpty) return channels
    val visible = buildList(channels.size) {
        for (channel in channels) {
            if (layout.hides(channel)) continue
            val customName = layout.channelNames[liveTvLayoutChannelKey(channel)]
            add(if (customName != null) channel.copy(nameOverride = customName) else channel)
        }
    }
    if (layout.groupOrder.isEmpty() && layout.channelOrder.isEmpty()) return visible

    val groupRanks = layout.groupOrder.withIndex().associate { (index, key) -> key to index }
    val firstAppearance = LinkedHashMap<String, Int>()
    for (channel in visible) {
        val groupKey = liveTvLayoutGroupKey(channel)
        if (groupKey !in firstAppearance) firstAppearance[groupKey] = firstAppearance.size
    }
    fun groupRank(groupKey: String): Int =
        groupRanks[groupKey] ?: (layout.groupOrder.size + (firstAppearance[groupKey] ?: 0))

    data class RankedChannel(val channel: LiveTvChannel, val groupRank: Int, val channelRank: Int)
    val ranked = visible.mapIndexed { index, channel ->
        val groupKey = liveTvLayoutGroupKey(channel)
        val order = layout.channelOrder[groupKey].orEmpty()
        val pos = order.indexOf(liveTvLayoutChannelKey(channel))
        RankedChannel(
            channel = channel,
            groupRank = groupRank(groupKey),
            channelRank = if (pos >= 0) pos else order.size + index,
        )
    }
    return ranked
        .sortedWith(compareBy<RankedChannel> { it.groupRank }.thenBy { it.channelRank })
        .map { it.channel }
}

/** One group entry for the Channel & Group Management sheet (includes hidden groups). */
data class LiveTvManagedGroup(
    val key: String,
    val label: String,
    val originalLabel: String,
    val count: Int,
    val hiddenCount: Int,
    val isHidden: Boolean,
    val isRenamed: Boolean,
)

/** Builds the ordered list of ALL groups (including hidden ones) from unfiltered [channels]. */
fun liveTvManagedGroups(
    channels: List<LiveTvChannel>,
    layout: LiveTvChannelLayout,
    stripCountryPrefix: Boolean = false,
): List<LiveTvManagedGroup> {
    val counts = LinkedHashMap<String, Int>()
    val hiddenCounts = HashMap<String, Int>()
    for (channel in channels) {
        val key = liveTvLayoutGroupKey(channel)
        counts[key] = (counts[key] ?: 0) + 1
        if (layout.isChannelHidden(liveTvLayoutChannelKey(channel))) {
            hiddenCounts[key] = (hiddenCounts[key] ?: 0) + 1
        }
    }
    val ranks = layout.groupOrder.withIndex().associate { (index, key) -> key to index }
    val keys = counts.keys.toList()
    val appearance = keys.withIndex().associate { (index, key) -> key to index }
    val ordered = keys.sortedBy { key -> ranks[key] ?: (ranks.size + (appearance[key] ?: 0)) }
    return ordered.map { key ->
        val original = if (key.isEmpty()) T.liveTv.ungrouped else liveTvGroupLabel(key, stripCountryPrefix = stripCountryPrefix)
        val custom = layout.groupNames[key]
        val label = if (key.isEmpty()) T.liveTv.ungrouped else custom?.takeIf { it.isNotBlank() } ?: original
        LiveTvManagedGroup(
            key = key,
            label = label,
            originalLabel = original,
            count = counts[key] ?: 0,
            hiddenCount = hiddenCounts[key] ?: 0,
            isHidden = layout.isGroupHidden(key),
            isRenamed = custom != null,
        )
    }
}

/** Returns ALL channels belonging to [groupKey] (including hidden ones), in the user's arranged order. */
fun liveTvManagedChannelsInGroup(
    channels: List<LiveTvChannel>,
    groupKey: String,
    layout: LiveTvChannelLayout,
): List<LiveTvChannel> {
    val inGroup = channels.filter { liveTvLayoutGroupKey(it) == groupKey }
    val order = layout.channelOrder[groupKey].orEmpty()
    if (order.isEmpty()) return inGroup
    val ranks = order.withIndex().associate { (index, key) -> key to index }
    return inGroup
        .withIndex()
        .sortedBy { (index, channel) -> ranks[liveTvLayoutChannelKey(channel)] ?: (order.size + index) }
        .map { it.value }
}
