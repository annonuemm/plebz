package com.edde746.plezy.image

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
 * Which of a channel's logos loaded outlives the app ([rememberIn], for [GOOD_FOR_MILLIS]): each start used to try the dead
 * ones first again, a dead host's for half a minute, and the logos shown before the restart were gone meanwhile (the user,
 * 2027-01-01). Kept by hash, as a playlist's addresses can carry its credentials, and by the channel's first logo: a new
 * one is tried.
 *
 * Only addresses a channel registered ([register]) take part; every other image is left as it is. The maps are replaced
 * whole (copy on write), so the image loader reads them from any thread.
 */
class ChannelLogoChain(private val clock: Clock = Clock.System) {
    // Every address of a chain maps to its whole chain.
    private var chains: Map<String, List<String>> = emptyMap()
    private var deadUntil: Map<String, Long> = emptyMap()

    // Every channel's logos, those without another behind them too ([isLogo]).
    private var logos: Set<String> = emptySet()

    /** The logo after a chain's first that loaded, and when. */
    private class Good(val logo: String, val at: Long)

    // By the hash of the chain's first address.
    private var good: Map<String, Good> = emptyMap()
    private var file: PlebzTextFile? = null
    private var scope: CoroutineScope? = null
    private val restoring = Mutex()
    private var restored = false
    private var writing: Job? = null

    /** What loaded is kept in [file], written by [scope]. */
    fun rememberIn(file: PlebzTextFile, scope: CoroutineScope) {
        this.file = file
        this.scope = scope
        restored = false
    }

    /** Reads what loaded before the app was last closed, once; before the channels show. */
    suspend fun restore() {
        val from = file ?: return
        restoring.withLock {
            if (restored) return
            val oldest = clock.now().toEpochMilliseconds() - GOOD_FOR_MILLIS
            val read = HashMap<String, Good>()
            for (line in from.read().orEmpty().lineSequence()) {
                val (first, logo, at) = line.split(' ').takeIf { it.size == 3 } ?: continue
                val time = at.toLongOrNull()?.takeIf { it > oldest } ?: continue
                read[first] = Good(logo, time)
            }
            good = read + good
            restored = true
        }
    }

    /** [logos] (blank and repeated ones dropped) are one channel's logos, in the order they are tried. */
    fun register(logos: List<String?>) = registerAll(listOf(logos))

    /** Each of [channels] as [register] takes one; a whole playlist in one go. */
    fun registerAll(channels: List<List<String?>>) {
        val known = chains
        val added = HashMap<String, List<String>>()
        val shown = HashSet<String>()
        for (logos in channels) {
            val chain = logos.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.distinct()
            chain.mapTo(shown, ::anyWidthLogoAddress)
            if (chain.size >= 2 && !chain.all { (added[it] ?: known[it]) == chain }) chain.forEach { added[it] = chain }
        }
        if (added.isNotEmpty()) chains = known + added
        if (!logos.containsAll(shown)) logos = logos + shown
    }

    /** Whether [address], as the image loader asks for it, is a channel's logo. */
    fun isLogo(address: String): Boolean = logos.isNotEmpty() && anyWidthLogoAddress(address) in logos

    /** [address] loaded: a channel whose logos before it do not is asked for this one first, after a restart too. */
    fun markLoaded(address: String) {
        val chain = chains[address] ?: return
        val first = hash(chain.first())
        val known = good[first]
        val now = clock.now().toEpochMilliseconds()
        if (address == chain.first()) {
            if (known == null) return
            good = good - first
        } else {
            val logo = hash(address)
            if (known != null && known.logo == logo && now - known.at < GOOD_FOR_MILLIS) return
            good = good + (first to Good(logo, now))
        }
        write()
    }

    /** The changes of a moment together: a guide's page of logos arrives at once. */
    private fun write() {
        val to = file ?: return
        if (writing?.isActive == true) return
        writing = scope?.launch {
            delay(WRITE_AFTER_MILLIS)
            to.write(good.entries.joinToString("\n") { (first, it) -> "$first ${it.logo} ${it.at}" })
        }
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
        logos = emptySet()
        good = emptyMap()
        file = null
        writing?.cancel()
    }

    /** Whether [address] belongs to a registered chain. */
    fun isChained(address: String): Boolean = address in chains

    private fun aliveFrom(address: String, skip: Int): String? {
        val chain = chains[address] ?: return if (skip == 0) address else null
        val now = clock.now().toEpochMilliseconds()
        val dead = deadUntil
        if (skip == 0 && address == chain.first()) {
            // The one known to load, while the ones before it have not been tried for a week.
            val known = good[hash(address)]?.takeIf { now - it.at < GOOD_FOR_MILLIS }
            if (known != null) chain.firstOrNull { hash(it) == known.logo && (dead[it] ?: 0L) <= now }?.let { return it }
        }
        return chain.drop(chain.indexOf(address) + skip).firstOrNull { (dead[it] ?: 0L) <= now }
    }

    companion object {
        /** The app's one chain: the IPTV sources register, the image loader asks. */
        val shared = ChannelLogoChain()

        /** How long a logo that failed is not asked for again (Plebz 2.x's `deadFor`). */
        const val DEAD_FOR_MILLIS = 60L * 60L * 1000L

        /** How long a channel's working logo is asked for before the ones ahead of it get another chance. */
        const val GOOD_FOR_MILLIS = 7L * 24L * 60L * 60L * 1000L

        private const val WRITE_AFTER_MILLIS = 1_500L

        /** FNV-1a, 64 bits: tells addresses apart and gives nothing of them away. */
        private fun hash(address: String): String {
            var hash = 0xcbf29ce484222325uL
            for (byte in address.encodeToByteArray()) hash = (hash xor byte.toUByte().toULong()) * 0x100000001b3uL
            return hash.toString(16)
        }
    }
}
