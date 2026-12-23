package com.edde746.plezy.image

import kotlin.time.Clock

/**
 * Plebz: a channel's logos in the order they are tried, as Plebz 2.x's `LiveTvChannelLogo`: the playlist's own, then
 * the one its guide names, then the public collection's ([com.edde746.plezy.iptv.PublicLogoIndex], where switched on).
 * Providers list plenty of dead logos, and to the viewer a dead logo is no logo at all: one that fails to load gives way
 * to the next ([nextAlive]).
 *
 * An address that failed is left alone for [DEAD_FOR_MILLIS] ([markDead]): a guide row is composed anew every time it scrolls
 * into view, and each fresh attempt would wait for the dead address again. Long enough that scrolling does not keep
 * asking, short enough that a logo host that was down for a moment gets another chance while a TV app stays open.
 *
 * Only addresses a channel registered ([register]) take part; every other image is left as it is. The maps are replaced
 * whole (copy on write), so the image loader reads them from any thread.
 */
class ChannelLogoChain(private val clock: Clock = Clock.System) {
    // Every address of a chain maps to its whole chain.
    private var chains: Map<String, List<String>> = emptyMap()
    private var deadUntil: Map<String, Long> = emptyMap()

    /** [logos] (blank and repeated ones dropped) are one channel's logos, in the order they are tried. */
    fun register(logos: List<String?>) {
        val chain = logos.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.distinct()
        if (chain.size < 2) return
        val known = chains
        if (chain.all { known[it] == chain }) return
        chains = known + chain.associateWith { chain }
    }

    /** [address] or the first address after it in its chain that is not resting; null when every one of them is. */
    fun firstAlive(address: String): String? = aliveFrom(address, skip = 0)

    /** The first address after [address] in its chain that is not resting, or null. */
    fun nextAlive(address: String): String? = aliveFrom(address, skip = 1)

    /** [address] failed to load: it rests for [DEAD_FOR_MILLIS] (only an address a chain holds). */
    fun markDead(address: String) {
        if (address !in chains) return
        deadUntil = deadUntil + (address to clock.now().toEpochMilliseconds() + DEAD_FOR_MILLIS)
    }

    /** Forgets every chain and every resting address (tests). */
    fun clear() {
        chains = emptyMap()
        deadUntil = emptyMap()
    }

    /** Whether [address] belongs to a registered chain. */
    fun isChained(address: String): Boolean = address in chains

    private fun aliveFrom(address: String, skip: Int): String? {
        val chain = chains[address] ?: return if (skip == 0) address else null
        val now = clock.now().toEpochMilliseconds()
        val dead = deadUntil
        return chain.drop(chain.indexOf(address) + skip).firstOrNull { (dead[it] ?: 0L) <= now }
    }

    companion object {
        /** The app's one chain: the IPTV sources register, the image loader asks. */
        val shared = ChannelLogoChain()

        /** How long a logo that failed is not asked for again (Plebz 2.x's `deadFor`). */
        const val DEAD_FOR_MILLIS = 60L * 60L * 1000L
    }
}
