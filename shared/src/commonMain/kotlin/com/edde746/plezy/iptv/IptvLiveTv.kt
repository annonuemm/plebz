package com.edde746.plezy.iptv

import com.edde746.plezy.backend.TranscodeQualityPreset
import com.edde746.plezy.data.livetv.FavoriteChannel
import com.edde746.plezy.livetv.CaptureBuffer
import com.edde746.plezy.livetv.FavoriteChannelPersistenceMode
import com.edde746.plezy.livetv.LiveProgramInfo
import com.edde746.plezy.livetv.LiveTimelineState
import com.edde746.plezy.livetv.LiveTimelineUpdate
import com.edde746.plezy.livetv.LiveTvBackgroundPolicy
import com.edde746.plezy.livetv.LiveTvChannel
import com.edde746.plezy.livetv.LiveTvDvrSupport
import com.edde746.plezy.livetv.LiveTvPlaybackSession
import com.edde746.plezy.livetv.LiveTvProgram
import com.edde746.plezy.livetv.LiveTvSupport
import com.edde746.plezy.livetv.LiveTvWhatsOn
import com.edde746.plezy.livetv.playback.LiveCopyMemory
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.MediaSubtitleTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** What an IPTV source's Live TV reads its channels and guides with ([IptvLoader] in the app). */
interface IptvCatalog {
    suspend fun channels(source: IptvSource): List<IptvChannel>

    /** The guides' airings overlapping [from]..[to] (epoch seconds) on [channels]. */
    suspend fun guide(source: IptvSource, channels: List<IptvChannel>, from: Long, to: Long): IptvGuide
}

/** Where an IPTV source keeps its favourite channels, in order: this device's Live TV favourites store. */
interface IptvFavoriteStore {
    suspend fun favorites(storeId: String): List<FavoriteChannel>

    suspend fun replace(storeId: String, channels: List<FavoriteChannel>)
}

/**
 * One IPTV source as Live TV: its playlist's channels, its guides' airings, favourites kept on this device, and a
 * channel's stream played as the playlist lists it. No recording, no time-shift, no What's On: those need a server.
 *
 * The playlist is held for [channelsFor], the guide for [guideFor] (with a [diskCache] as long as the playlist) and for a
 * window around now: [GUIDE_BEHIND] back (as far as the archive reaches, [guideBehind]), and ahead as long as it is held and a day more ([GUIDE_AHEAD] at least), so a
 * week between two loads is a week of programmes. A request outside that window reads the guides again; so does a guide
 * whose provider sent less than that, once it runs out ([HeldGuide.runsOut]).
 */
class IptvLiveTvSupport(
    private val source: IptvSource,
    private val serverId: String,
    private val catalog: IptvCatalog,
    private val favorites: IptvFavoriteStore,
    private val clock: Clock = Clock.System,
    private val channelsFor: suspend () -> Duration = { 6.hours },
    private val guideFor: Duration = 2.hours,
    // Plebz: merge duplicate copies of the same station (matched by tvg-id), falling back through siblings on playback failure.
    private val mergeDuplicates: suspend () -> Boolean = { false },
    // Plebz: persistent disk cache + stale-while-revalidate background refresh so Live TV opens immediately on cold start.
    private val diskCache: IptvCacheStore? = null,
    private val backgroundScope: CoroutineScope? = null,
    private val onCacheUpdated: (() -> Unit)? = null,
    // Plebz: opt-in public GitHub tv-logos fallback when both playlist and XMLTV logos are absent.
    private val publicLogos: (suspend () -> PublicLogoIndex?) = { null },
    // Plebz: where each channel's logos are kept in the order they are tried, for the image loader (Plebz 2.x).
    private val logoChain: com.edde746.plezy.image.ChannelLogoChain = com.edde746.plezy.image.ChannelLogoChain.shared,
    // Plebz: where the lists of a whole playlist or guide are made: off the main thread in the app, the caller's in tests.
    private val work: CoroutineContext = EmptyCoroutineContext,
) : LiveTvSupport {
    /** Secondary constructor keeping the fixed [channelsFor] signature for tests. */
    constructor(
        source: IptvSource,
        serverId: String,
        catalog: IptvCatalog,
        favorites: IptvFavoriteStore,
        clock: Clock = Clock.System,
        channelsFor: Duration,
        guideFor: Duration = 2.hours,
    ) : this(source, serverId, catalog, favorites, clock, { channelsFor }, guideFor)

    /**
     * Plebz: the channels as stations, made once per playlist (and setting): their copies and the one with the deepest
     * archive, by the shown channel's key. A playlist of thousands took most of a second to fold, on every read.
     */
    private class Stations(
        val from: List<IptvChannel>,
        val merge: Boolean,
        val shown: List<IptvChannel>,
        val variants: Map<String, List<IptvChannel>> = emptyMap(),
        val archives: Map<String, String> = emptyMap(),
    )

    /** Plebz: the channel list as last answered, and what it was made of. */
    private class Listed(val of: Stations, val logos: Map<String, String>, val publicLogos: Any?, val channels: List<LiveTvChannel>)

    private class HeldGuide(val guide: IptvGuide, val from: Long, val to: Long, val at: Instant) {
        fun hasOverlap(start: Long, end: Long): Boolean =
            guide.programmes.values.any { list -> list.any { it.stop > start && it.start < end } }

        /** Plebz: when each channel's programmes end, the earliest first. */
        private val ends: List<Long> = guide.programmes.values.mapNotNull { it.lastOrNull()?.stop }.sorted()

        /** Plebz: the provider sent nothing near the end of what was asked: asking for more finds nothing either. */
        private val endsEarly: Boolean = ends.isEmpty() || ends.last() < to - GUIDE_GAP.inWholeSeconds

        /** Plebz: how many programmes a day of this guide holds, over all channels; null without any. */
        val perDay: Long? = ends.lastOrNull()?.let { last ->
            val first = guide.programmes.values.minOf { it.first().start }
            guide.programmes.values.sumOf { it.size.toLong() } * 86_400 / (last - first).coerceAtLeast(86_400)
        }

        fun covers(start: Long, end: Long, now: Instant): Boolean {
            // A long list ("the next two days") moves on with the clock: it is covered when it was at the load. A short
            // window (the guide's page, a game's kickoff) has to be there as asked.
            val wanted = if (end - start > 1.days.inWholeSeconds) end - (now - at).inWholeSeconds.coerceAtLeast(0) else end
            return from <= start && (to >= wanted || endsEarly)
        }

        /** Plebz: half of the channels have no programmes left soon: loaded before its time, but once a day at most. */
        fun runsOut(now: Instant): Boolean {
            if (ends.isEmpty()) return now - at >= GUIDE_EMPTY_RETRY
            return now - at >= 1.days && ends[ends.size / 2] < (now + GUIDE_RUNS_OUT).epochSeconds
        }

        fun answers(start: Long, end: Long, now: Instant, ttl: Duration): Boolean =
            now - at < ttl && !runsOut(now) && covers(start, end, now)
    }

    /** Plebz: the channels as loaded [at]; an empty answer counts only until the next try, never for days. */
    private class HeldChannels(val value: List<IptvChannel>, val at: Instant) {
        fun fresh(now: Instant, ttl: Duration): Boolean = now - at < if (value.isEmpty()) minOf(ttl, BACKGROUND_RETRY_PAUSE) else ttl
    }

    private val lock = Mutex()
    private val channelsRestoreLock = Mutex()
    private val guideRestoreLock = Mutex()
    private val channelsDownloadLock = Mutex()
    private val guideDownloadLock = Mutex()
    private var channelsRestored = false
    private var guideRestored = false
    private var generation = 0
    private var channels: HeldChannels? = null
    private var cachedLogos: Map<String, String> = emptyMap()
    private var guide: HeldGuide? = null
    private var channelsRefreshing = false
    private var channelsRetryAt: Instant? = null
    private var guideRefreshing = false

    /** Plebz: [HeldGuide.perDay] of the guide last held: what a longer window would cost ([windowToLoad]). */
    private var programmesPerDay: Long? = null
    private var guideRetryAt: Instant? = null
    private val stationsLock = Mutex()
    private var heldStations: Stations? = null
    private var listed: Listed? = null

    // Plebz: catch-up. A merged station's archive is the deepest of its copies', reached through that copy (a playlist
    // ordered by quality often keeps the archive on a lesser one): [Stations.archives].

    /** How many days back [channel]'s archive reaches, or null for none ([iptvCatchupWindowDays]). */
    private fun archiveDays(channel: IptvChannel): Int? =
        iptvCatchupWindowDays(source.catchupMode, channel.catchup, channel.archiveDays, source.catchupDays)

    override val dvr: LiveTvDvrSupport? get() = null
    override val whatsOn: LiveTvWhatsOn? get() = null

    override suspend fun isAvailable(): Boolean = true

    override suspend fun fetchChannels(lineup: String?): List<LiveTvChannel> {
        val stations = stations(playlist())
        val logos = lock.withLock { guide?.guide?.logos ?: cachedLogos }
        // Plebz: the public collection where switched on, as the last of a channel's logos: also behind a playlist's or
        // a guide's logo that fails to load (Plebz 2.x), not only where a channel names none. Its file list is read at
        // most once a week; a logo from it is asked for only once the ones before it failed.
        val publicIndex = publicLogos()?.also { it.ensureLoaded() }
        logoChain.restore()
        // Plebz: the same playlist, logos and collection make the same list: it is kept, not made anew on every read.
        val collection = publicIndex?.contents
        return stationsLock.withLock {
            listed?.takeIf { it.of === stations && it.logos === logos && it.publicLogos === collection }?.let { return@withLock it.channels }
            withContext(work) {
                val chains = ArrayList<List<String?>>(stations.shown.size)
                stations.shown.map { channel ->
                    val own = channel.logo?.takeIf { it.isNotBlank() }
                    val guideLogo = logos[channel.key]?.takeIf { it.isNotBlank() }
                    val public = publicIndex?.logoFor(channel.name) ?: publicIndex?.logoFor(channel.tvgName)
                    chains += listOf(own, guideLogo, public)
                    channel.toLiveTvChannel(guideLogo ?: public, stations)
                }.also { logoChain.registerAll(chains) }
            }.also { listed = Listed(stations, logos, collection, it) }
        }
    }

    override suspend fun fetchSchedule(from: Instant?, to: Instant?): List<LiveTvProgram> {
        val (start, end) = scheduleWindow(from, to)
        val held = guideCovering(start, end)
        return withContext(work) {
            val airings = ArrayList<LiveTvProgram>()
            for (programmes in held.programmes.values) programmes.collectRunning(start, end, airings)
            airings
        }
    }

    // Plebz: the guide is held by channel, so a few channels are looked up, never the whole guide gone through.
    override suspend fun fetchScheduleOf(channels: List<LiveTvChannel>, from: Instant?, to: Instant?): List<LiveTvProgram> {
        val (start, end) = scheduleWindow(from, to)
        val held = guideCovering(start, end)
        val airings = ArrayList<LiveTvProgram>()
        for (key in channels.mapTo(LinkedHashSet()) { it.key }) held.programmes[key]?.collectRunning(start, end, airings)
        return airings
    }

    private fun scheduleWindow(from: Instant?, to: Instant?): Pair<Long, Long> {
        val now = clock.now().epochSeconds
        return (from?.epochSeconds ?: now) to (to?.epochSeconds ?: (now + GUIDE_AHEAD.inWholeSeconds))
    }

    /** Adds the programmes of this channel's timeline (sorted by start, none overlapping) that run in [start]..[end] to [into]. */
    private fun List<IptvProgramme>.collectRunning(start: Long, end: Long, into: MutableList<LiveTvProgram>) {
        // The first that is not over by [start].
        var low = 0
        var high = size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (this[middle].stop > start) high = middle else low = middle + 1
        }
        while (low < size && this[low].start < end) into += this[low++].toLiveTvProgram()
    }

    override suspend fun startPlayback(channelKey: String, dvrKey: String?, quality: TranscodeQualityPreset): LiveTvPlaybackSession? {
        val list = playlist()
        val stations = stations(list)
        val variants = stations.variants[channelKey]?.takeIf { it.isNotEmpty() }
            ?: listOfNotNull(list.firstOrNull { it.key == channelKey })
        if (variants.isEmpty()) return null
        val memoryKey = if (variants.size > 1) "${source.id}:$channelKey" else null
        val startIndex = memoryKey?.let { LiveCopyMemory.startIndexFor(it, variants.size, clock.now()) } ?: 0
        val archiveIndex = stations.archives[channelKey]?.let { key -> variants.indexOfFirst { it.key == key } }?.takeIf { it >= 0 }
            ?: startIndex
        return IptvPlaybackSession(
            variants = variants.map { IptvStreamVariant(it.streamUrl, it.headers, it.name) },
            index = startIndex,
            copyMemoryKey = memoryKey,
            clock = clock,
            catchup = catchupFor(variants[archiveIndex]),
            archiveIndex = archiveIndex,
        )
    }

    /**
     * Plebz: how [copy]'s archive is reached, or null without one. A panel has no `catchup=` attribute: its archive
     * flag is the declaration and its timeshift path the only address, so "as declared" means Xtream's form there.
     */
    private fun catchupFor(copy: IptvChannel): IptvCatchupAccess? {
        val days = archiveDays(copy) ?: return null
        val mode = if (source.catchupMode == IptvCatchupMode.AUTOMATIC && source.kind == IptvSourceKind.XTREAM) IptvCatchupMode.XTREAM else source.catchupMode
        val xtream = if (source.kind == IptvSourceKind.XTREAM) runCatching { XtreamApi.of(source) }.getOrNull()?.let { XtreamAccess(it.root, it.username, it.password) } else null
        return IptvCatchupAccess(mode, days, copy.catchup, xtream) { start -> archiveSeconds(copy.key, start) }
    }

    /**
     * Plebz: how much archive to ask for from [start] (epoch seconds): to the end of the programme covering it, so the
     * stream stops where the programme does; two hours without a guide. Never past now: a panel answers a request for
     * more than has aired with an error, not with what there is.
     */
    private suspend fun archiveSeconds(channelKey: String, start: Long): Long {
        val available = maxOf(60L, clock.now().epochSeconds - start)
        val programme = lock.withLock { guide?.guide?.programmes?.get(channelKey) }?.firstOrNull { start >= it.start && start < it.stop }
        val wanted = programme?.let { it.stop - start } ?: ARCHIVE_FALLBACK_SECONDS
        return wanted.coerceIn(60L, minOf(ARCHIVE_MAX_SECONDS, available))
    }

    override suspend fun buildFavoriteChannelSource(lineup: String?): String = "server://$serverId/iptv"

    override val favoriteStoreKey: String get() = "iptv:${source.id}"

    override val favoritePersistenceMode: FavoriteChannelPersistenceMode get() = FavoriteChannelPersistenceMode.SERVER_SLICE

    override suspend fun fetchFavoriteChannels(migrate: Boolean, checkCurrent: (() -> Unit)?): List<FavoriteChannel> =
        favorites.favorites(favoriteStoreKey)

    override suspend fun setFavoriteChannels(channels: List<FavoriteChannel>, checkCurrent: (() -> Unit)?) {
        checkCurrent?.invoke()
        favorites.replace(favoriteStoreKey, channels)
    }

    /** Drops what is held in memory and on disk, so the next request reads the playlist and guides again. */
    suspend fun invalidate() {
        lock.withLock {
            generation++
            channelsRestored = true
            guideRestored = true
            channels = null
            cachedLogos = emptyMap()
            programmesPerDay = guide?.perDay ?: programmesPerDay
            guide = null
            channelsRetryAt = null
            guideRetryAt = null
        }
        stationsLock.withLock {
            heldStations = null
            listed = null
        }
        diskCache?.clear(source)
    }

    /** Plebz: restores the compact channels + logo cache from [diskCache] once per session. */
    private suspend fun ensureChannelsRestored() {
        val cache = diskCache ?: return
        if (lock.withLock { channelsRestored }) return
        channelsRestoreLock.withLock {
            if (lock.withLock { channelsRestored }) return
            val gen = lock.withLock { generation }
            val entry = cache.readChannels(source)
            lock.withLock {
                if (generation != gen) return
                channelsRestored = true
                if (entry == null) return
                if (entry.channels.isNotEmpty() && channels == null) {
                    channels = HeldChannels(entry.channels, Instant.fromEpochMilliseconds(entry.savedAtEpochMillis))
                }
                if (entry.logos.isNotEmpty() && cachedLogos.isEmpty()) {
                    cachedLogos = entry.logos
                }
            }
        }
    }

    /**
     * Plebz: how far back the guide is held: an archive is picked from by its programmes, so as far as the deepest one of
     * [list]'s channels reaches (and a day, as the guide's days begin at midnight), else [GUIDE_BEHIND].
     */
    private fun guideBehind(list: List<IptvChannel>): Duration {
        val days = list.maxOfOrNull { archiveDays(it) ?: 0 } ?: 0
        return if (days <= 0) GUIDE_BEHIND else (minOf(days, GUIDE_ARCHIVE_DAYS) + 1).days
    }

    /** Plebz: streams the persisted guide TSV from [diskCache] once per session, skipping what is over ([guideBehind]). */
    private suspend fun ensureGuideRestored(list: List<IptvChannel>) {
        val cache = diskCache ?: return
        if (lock.withLock { guideRestored }) return
        guideRestoreLock.withLock {
            if (lock.withLock { guideRestored }) return
            val gen = lock.withLock { generation }
            val minStop = clock.now().epochSeconds - guideBehind(list).inWholeSeconds
            val entry = cache.readGuide(source, minStopEpochSeconds = minStop)
            lock.withLock {
                if (generation != gen) return
                guideRestored = true
                if (entry == null) return
                if (guide == null) {
                    guide = HeldGuide(entry.guide, entry.from, entry.to, Instant.fromEpochMilliseconds(entry.savedAtEpochMillis))
                }
                if (entry.guide.logos.isNotEmpty()) {
                    cachedLogos = entry.guide.logos
                }
            }
        }
    }

    private suspend fun playlist(): List<IptvChannel> {
        ensureChannelsRestored()
        val now = clock.now()
        val ttl = channelsFor()
        val cached = lock.withLock {
            val held = channels ?: return@withLock null
            if (held.fresh(now, ttl)) return@withLock held.value to false
            if (held.value.isNotEmpty() && backgroundScope != null) return@withLock held.value to true
            null
        }
        if (cached != null) {
            if (cached.second) refreshChannelsInBackground(ttl)
            return cached.first
        }
        return downloadChannels(ttl)
    }

    private suspend fun downloadChannels(ttl: Duration): List<IptvChannel> = channelsDownloadLock.withLock {
        val now = clock.now()
        lock.withLock {
            channels?.takeIf { it.fresh(now, ttl) }?.value
        }?.let { return it }

        val gen = lock.withLock { generation }
        val fetched = catalog.channels(source)
        val entry = lock.withLock {
            if (generation != gen) return fetched
            val held = channels?.value
            if (fetched.isEmpty() && !held.isNullOrEmpty()) {
                Log.w(TAG) { "IPTV ${source.name}: playlist returned empty; keeping ${held.size} cached channels" }
                return held
            }
            val savedAt = clock.now()
            channels = HeldChannels(fetched, savedAt)
            channelsRetryAt = null
            channelsSnapshotLocked()
        }
        persistChannels(entry)
        return fetched
    }

    private fun refreshChannelsInBackground(ttl: Duration) {
        val scope = backgroundScope ?: return
        scope.launch {
            val shouldStart = lock.withLock {
                val now = clock.now()
                if (channelsRefreshing) return@withLock false
                // Loaded since this was asked for.
                if (channels?.fresh(now, ttl) == true) return@withLock false
                val retryAt = channelsRetryAt
                if (retryAt != null && now < retryAt) return@withLock false
                channelsRefreshing = true
                true
            }
            if (!shouldStart) return@launch
            var replaced = false
            try {
                val gen = lock.withLock { generation }
                val fetched = channelsDownloadLock.withLock { catalog.channels(source) }
                val entry = lock.withLock {
                    if (generation != gen) return@withLock null
                    if (fetched.isEmpty()) {
                        // As a failure: the channels held stay, and the provider is not asked again on every look.
                        channelsRetryAt = clock.now() + BACKGROUND_RETRY_PAUSE
                        return@withLock null
                    }
                    val changed = channels?.value != fetched
                    channels = HeldChannels(fetched, clock.now())
                    channelsRetryAt = null
                    replaced = changed
                    channelsSnapshotLocked()
                }
                if (entry != null) persistChannels(entry)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, e) { "IPTV ${source.name}: background playlist refresh failed" }
                lock.withLock { channelsRetryAt = clock.now() + BACKGROUND_RETRY_PAUSE }
            } finally {
                lock.withLock { channelsRefreshing = false }
            }
            if (replaced) onCacheUpdated?.invoke()
        }
    }

    /**
     * Plebz: One channel per station when [mergeDuplicates] is on, grouped by non-blank `tvgId` as Plebz 2.x's `_merged`,
     * and within an id by the name without its tags ([stationName]), so one id given to two stations doesn't fold them. The first copy keeps its key so favourites stay valid; sibling copies are
     * recorded in [Stations.variants] so playback recovery falls through to the next copy. Kept until the playlist or the
     * setting changes.
     */
    private suspend fun stations(list: List<IptvChannel>): Stations {
        val merge = mergeDuplicates()
        return stationsLock.withLock {
            heldStations?.takeIf { it.from === list && it.merge == merge }
                ?: (if (merge) withContext(work) { merged(list) } else Stations(list, merge = false, shown = list)).also { heldStations = it }
        }
    }

    private fun merged(list: List<IptvChannel>): Stations {
        val groups = LinkedHashMap<String, MutableList<IptvChannel>>()
        val stations = HashMap<String, MutableList<Pair<StationName, String>>>()
        for (channel in list) {
            val id = channel.tvgId?.trim()
            // Plebz: copies share their id and are one station by name ([StationName.sameStation]): a playlist that gives
            // one id to two stations (SPIEGEL TV and SPIEGEL Geschichte, seen 2026-12-18) keeps both.
            val groupKey = if (id.isNullOrEmpty()) {
                "key:${channel.key}"
            } else {
                val name = StationName.of(channel.name)
                val known = stations.getOrPut(id) { ArrayList() }
                known.firstOrNull { it.first.sameStation(name) }?.second
                    ?: "id:$id\u0000${known.size}".also { known += name to it }
            }
            groups.getOrPut(groupKey) { ArrayList() }.add(channel)
        }
        val variants = HashMap<String, List<IptvChannel>>()
        val archives = HashMap<String, String>()
        val result = ArrayList<IptvChannel>(groups.size)
        for (group in groups.values) {
            var primary = group.first()
            if (group.size > 1) {
                variants[primary.key] = group
                group.filter { (archiveDays(it) ?: 0) > 0 }.maxByOrNull { archiveDays(it) ?: 0 }?.let { archives[primary.key] = it.key }
                if (primary.logo.isNullOrBlank()) {
                    val siblingLogo = group.firstNotNullOfOrNull { it.logo?.takeIf(String::isNotBlank) }
                    if (siblingLogo != null) primary = primary.copy(logo = siblingLogo)
                }
            }
            result += primary
        }
        return Stations(list, merge = true, shown = result, variants = variants, archives = archives)
    }

    private suspend fun guideCovering(start: Long, end: Long): IptvGuide {
        val list = playlist()
        if (list.isEmpty()) return IptvGuide()
        ensureGuideRestored(list)
        val now = clock.now()
        val guideTtl = if (diskCache != null) maxOf(guideFor, channelsFor()) else guideFor
        val cached = lock.withLock {
            val held = guide ?: return@withLock null
            if (held.answers(start, end, now, guideTtl)) return@withLock held.guide to false
            if (backgroundScope != null && (held.covers(start, end, now) || held.hasOverlap(start, end))) return@withLock held.guide to true
            null
        }
        if (cached != null) {
            if (cached.second) refreshGuideInBackground(list, start, end, guideTtl)
            return cached.first
        }
        return downloadGuide(list, start, end, guideTtl)
    }

    /**
     * Plebz: the window to load for a request of [start]..[end]: around now for as long as the guide is held, wide enough for
     * the request (with a day to spare past the usual end, so paging on doesn't load at every step). A guide still in its
     * time keeps what it was widened to: a game last week and one next week don't take turns loading. Past [GUIDE_AHEAD] it
     * reaches only as far as [GUIDE_MAX_PROGRAMMES] allow: a week of a playlist of thousands would not fit into a box's
     * memory; such a guide is loaded again when it runs out ([HeldGuide.runsOut]). Back it reaches over the archive
     * ([guideBehind]) with what those leave.
     */
    private fun windowToLoad(list: List<IptvChannel>, held: HeldGuide?, start: Long, end: Long, now: Instant, ttl: Duration): Pair<Long, Long> {
        val perDay = held?.perDay ?: programmesPerDay
        val affordable = perDay?.takeIf { it > 0 }?.let { (GUIDE_MAX_PROGRAMMES * 24 / it).hours } ?: Duration.INFINITE
        val ahead = (now + maxOf(GUIDE_AHEAD, minOf(ttl + 1.days, affordable))).epochSeconds
        val expected = (perDay ?: (list.size * GUIDE_TYPICAL_PER_DAY)).coerceAtLeast(1)
        val left = (GUIDE_MAX_PROGRAMMES * 24 / expected).hours - (Instant.fromEpochSeconds(ahead) - now)
        val behind = guideBehind(list).coerceAtMost(maxOf(GUIDE_BEHIND, left))
        val from = minOf(start, (now - behind).epochSeconds)
        val to = if (end > ahead) end + 1.days.inWholeSeconds else ahead
        if (held == null || now - held.at >= ttl) return from to to
        return minOf(from, held.from) to maxOf(to, held.to)
    }

    private suspend fun downloadGuide(list: List<IptvChannel>, start: Long, end: Long, guideTtl: Duration): IptvGuide =
        guideDownloadLock.withLock {
            val now = clock.now()
            lock.withLock {
                guide?.takeIf { it.answers(start, end, now, guideTtl) }?.guide
            }?.let { return it }

            val (gen, held) = lock.withLock { generation to guide }
            val (from, to) = windowToLoad(list, held, start, end, now, guideTtl)
            val fetched = catalog.guide(source, list, from, to)
            val (guideEntry, channelsEntry) = lock.withLock {
                if (generation != gen) return fetched
                val savedAt = clock.now()
                guide = HeldGuide(fetched, from, to, savedAt)
                val logosChanged = fetched.logos.isNotEmpty() && fetched.logos != cachedLogos
                if (fetched.logos.isNotEmpty()) cachedLogos = fetched.logos
                guideRetryAt = null
                IptvCachedGuide(savedAt.toEpochMilliseconds(), from, to, fetched) to
                    if (logosChanged) channelsSnapshotLocked() else null
            }
            persistGuide(guideEntry)
            if (channelsEntry != null) persistChannels(channelsEntry)
            return fetched
        }

    private fun refreshGuideInBackground(list: List<IptvChannel>, start: Long, end: Long, guideTtl: Duration) {
        val scope = backgroundScope ?: return
        scope.launch {
            val shouldStart = lock.withLock {
                val now = clock.now()
                if (guideRefreshing) return@withLock false
                // Loaded since this was asked for.
                if (guide?.answers(start, end, now, guideTtl) == true) return@withLock false
                val retryAt = guideRetryAt
                if (retryAt != null && now < retryAt) return@withLock false
                guideRefreshing = true
                true
            }
            if (!shouldStart) return@launch
            var updated = false
            try {
                val (gen, held) = lock.withLock { generation to guide }
                val (from, to) = windowToLoad(list, held, start, end, clock.now(), guideTtl)
                val fetched = guideDownloadLock.withLock { catalog.guide(source, list, from, to) }
                val (guideEntry, channelsEntry) = lock.withLock {
                    if (generation != gen) return@withLock null to null
                    if (fetched.programmes.isEmpty() && guide?.guide?.programmes?.isNotEmpty() == true) {
                        guideRetryAt = clock.now() + BACKGROUND_RETRY_PAUSE
                        return@withLock null to null
                    }
                    val savedAt = clock.now()
                    guide = HeldGuide(fetched, from, to, savedAt)
                    val logosChanged = fetched.logos.isNotEmpty() && fetched.logos != cachedLogos
                    if (fetched.logos.isNotEmpty()) cachedLogos = fetched.logos
                    guideRetryAt = null
                    updated = fetched.programmes.isNotEmpty() || fetched.logos.isNotEmpty()
                    IptvCachedGuide(savedAt.toEpochMilliseconds(), from, to, fetched) to
                        if (logosChanged) channelsSnapshotLocked() else null
                }
                if (guideEntry != null) persistGuide(guideEntry)
                if (channelsEntry != null) persistChannels(channelsEntry)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, e) { "IPTV ${source.name}: background guide refresh failed" }
                lock.withLock { guideRetryAt = clock.now() + BACKGROUND_RETRY_PAUSE }
            } finally {
                lock.withLock { guideRefreshing = false }
            }
            if (updated) onCacheUpdated?.invoke()
        }
    }

    private fun channelsSnapshotLocked(): IptvCachedChannels? {
        val heldChannels = channels ?: return null
        return IptvCachedChannels(
            savedAtEpochMillis = heldChannels.at.toEpochMilliseconds(),
            channels = heldChannels.value,
            logos = guide?.guide?.logos ?: cachedLogos,
            fallbackLogos = guide?.guide?.fallbackLogos.orEmpty(),
        )
    }

    private suspend fun persistChannels(entry: IptvCachedChannels?) {
        val cache = diskCache ?: return
        if (entry == null || entry.channels.isEmpty()) return
        val scope = backgroundScope
        if (scope != null) {
            scope.launch { cache.writeChannels(source, entry) }
        } else {
            cache.writeChannels(source, entry)
        }
    }

    private suspend fun persistGuide(entry: IptvCachedGuide?) {
        val cache = diskCache ?: return
        if (entry == null) return
        val scope = backgroundScope
        if (scope != null) {
            scope.launch { cache.writeGuide(source, entry) }
        } else {
            cache.writeGuide(source, entry)
        }
    }

    private fun IptvChannel.toLiveTvChannel(guideLogo: String?, stations: Stations): LiveTvChannel = LiveTvChannel(
        // Plebz: the station's archive, the deepest of its copies'.
        catchupDays = (stations.variants[key] ?: listOf(this)).mapNotNull { archiveDays(it) }.maxOrNull(),
        key = key,
        identifier = tvgId,
        title = name,
        thumb = logo?.takeIf { it.isNotBlank() } ?: guideLogo,
        number = number,
        // Plebz: preserve M3U group-title / Xtream category for the Live TV group column and serverId for logo loading.
        lineup = group?.takeIf { it.isNotBlank() },
        serverId = serverId,
        serverName = source.name,
        liveTvSourceTitle = source.name,
    )

    private fun IptvProgramme.toLiveTvProgram(): LiveTvProgram = LiveTvProgram(
        key = "$channelKey@$start",
        title = title,
        summary = description,
        grandparentTitle = null,
        beginsAt = start,
        endsAt = stop,
        thumb = icon,
        channelIdentifier = channelKey,
        serverId = serverId,
        serverName = source.name,
        // Plebz: what the Sport page matches a game's broadcast by.
        subtitle = subTitle,
        genres = listOfNotNull(category),
    )

    companion object {
        private const val TAG = "iptv"
        val GUIDE_BEHIND: Duration = 3.hours
        val GUIDE_AHEAD: Duration = 2.days

        /** Plebz: how many programmes a window longer than [GUIDE_AHEAD] may hold: some 120 MB, thrice that while it is replaced. */
        internal const val GUIDE_MAX_PROGRAMMES = 200_000L

        /** Plebz: how many past days the guide offers at most (its day picker's), however deep the archive. */
        private const val GUIDE_ARCHIVE_DAYS = 8

        /** Plebz: programmes a channel has a day, until a guide told; many channels of a playlist have none. */
        private const val GUIDE_TYPICAL_PER_DAY = 15L

        /** Plebz: programmes ending this much before the window's end mean the provider has no more. */
        private val GUIDE_GAP: Duration = 6.hours

        /** Plebz: how long before its programmes run out a guide is loaded again. */
        private val GUIDE_RUNS_OUT: Duration = 12.hours

        /** Plebz: how often a source that sent no programmes at all is asked for them. */
        private val GUIDE_EMPTY_RETRY: Duration = 6.hours
        val BACKGROUND_RETRY_PAUSE: Duration = 15.minutes
        private const val ARCHIVE_FALLBACK_SECONDS = 2 * 60 * 60L
        private const val ARCHIVE_MAX_SECONDS = 6 * 60 * 60L
    }
}

/** One stream copy of an IPTV channel (several when duplicate channels are merged). */
// Plebz: [label] is the playlist entry's own name ("SAT.1 HD", "SAT.1 HDraw"), shown when choosing a copy (Plebz 2.x).
data class IptvStreamVariant(val url: String, val headers: Map<String, String> = emptyMap(), val label: String = "")

/**
 * A channel's stream: the playlist's URL at the live edge, with the headers the playlist demands. When duplicate
 * channels are merged, [recover] steps to the next copy, from the last one to the first.
 */
class IptvPlaybackSession(
    private val variants: List<IptvStreamVariant>,
    private val index: Int = 0,
    override val copyMemoryKey: String? = null,
    private val clock: Clock = Clock.System,
    // Plebz: the provider's archive (catch-up), reached through the copy [archiveIndex]; fixed at the session's start,
    // [openedAt] is the origin the player turns a moment into an offset against.
    private val catchup: IptvCatchupAccess? = null,
    private val archiveIndex: Int = index,
    private val openedAt: Instant = clock.now(),
) : LiveTvPlaybackSession {
    constructor(url: String, streamHeaders: Map<String, String>) : this(listOf(IptvStreamVariant(url, streamHeaders)), 0)

    init {
        require(variants.isNotEmpty()) { "IptvPlaybackSession requires at least one stream variant" }
    }

    private val clampedIndex: Int get() = index.coerceIn(variants.indices)
    private val current: IptvStreamVariant get() = variants[clampedIndex]

    override val variantIndex: Int get() = clampedIndex
    override val variantCount: Int get() = variants.size
    override val variantLabels: List<String>
        get() = if (variants.size > 1) variants.mapIndexed { i, v -> v.label.ifBlank { (i + 1).toString() } } else emptyList()
    /** Plebz: while the archive plays, the headers are its copy's. */
    private var playingArchive = false
    override val streamHeaders: Map<String, String> get() = if (playingArchive) variants[archiveIndex.coerceIn(variants.indices)].headers else current.headers
    override val program: LiveProgramInfo get() = LiveProgramInfo.NONE

    /** An address holds nothing at a server: a TV let go of it in the background and opens it again on return. */
    override val backgroundPolicy: LiveTvBackgroundPolicy get() = LiveTvBackgroundPolicy.RETAIN_SESSION

    /**
     * Plebz: the archive as a seekable window, from the oldest day the provider keeps up to now: the shape a recording
     * server reports, so the seek bar and the live edge work on it unchanged.
     */
    override val captureBuffer: CaptureBuffer?
        get() {
            val access = catchup ?: return null
            val origin = openedAt.epochSeconds - access.windowDays * 86_400L
            return CaptureBuffer(origin.toDouble(), 0.0, (clock.now().epochSeconds - origin).toDouble())
        }
    override val subtitleTracks: List<MediaSubtitleTrack> get() = emptyList()
    override val canTimeShift: Boolean get() = catchup != null

    override suspend fun streamUrlAt(offsetSeconds: Long?, subtitleTrack: MediaSubtitleTrack?): String? {
        if (subtitleTrack != null) return null
        if (offsetSeconds == null) {
            playingArchive = false
            return current.url
        }
        // A requested moment fails rather than quietly playing the live edge, which would look like a seek that jumped.
        val access = catchup ?: return null
        val buffer = captureBuffer ?: return null
        val start = buffer.startedAt.toLong() + offsetSeconds
        val url = buildIptvCatchupUrl(
            access.mode,
            // The archive copy's live address: the stream id and container are read from it.
            liveUrl = variants[archiveIndex.coerceIn(variants.indices)].url,
            start = Instant.fromEpochSeconds(start),
            durationSeconds = access.durationAt(start),
            now = clock.now(),
            info = access.info,
            xtream = access.xtream,
        ) ?: return null
        playingArchive = true
        return url
    }

    override suspend fun reportTimeline(state: LiveTimelineState, positionMs: Long, durationMs: Long): LiveTimelineUpdate? = null

    override suspend fun discard() = Unit

    override suspend fun selectVariant(index: Int): LiveTvPlaybackSession {
        val target = index.coerceIn(variants.indices)
        if (target == clampedIndex) return this
        return IptvPlaybackSession(variants, target, copyMemoryKey, clock, catchup, archiveIndex, openedAt)
    }

    override suspend fun recover(directStream: Boolean, directStreamAudio: Boolean): LiveTvPlaybackSession {
        // Plebz: the copies go round; the player paces that itself (LivePlayerSession.moveToNextCopy).
        return selectVariant((clampedIndex + 1) % variants.size)
    }
}

/**
 * Plebz: a channel's archive: how its provider addresses the past ([mode]), how many days back it keeps, what its
 * playlist entry declared ([info]), the panel's login for Xtream's form, and how many seconds to ask for from a moment
 * (epoch seconds; to the end of the programme there).
 */
class IptvCatchupAccess(
    val mode: IptvCatchupMode,
    val windowDays: Int,
    val info: M3uCatchup?,
    val xtream: XtreamAccess?,
    val durationAt: suspend (start: Long) -> Long,
)

/**
 * Plebz: a channel's name as its station's words, to tell a station's copies from another station that shares their
 * tvg-id: lower case, without a leading country ("DE: ", "DE • ", "|DE| "), bracketed notes, superscripts ("²") and
 * the copies' tags (HD, FHD, HDRAW, SDRAW, RAW, CABLE, SAT, WEB, LOW, 4K, HEVC, 50fps, …). [tagLike] are the words left that read like
 * a provider's tag (short, all capitals in the playlist), which a copy may carry beyond the station's name.
 */
internal class StationName private constructor(
    val words: List<String>,
    private val tagLike: List<Boolean>,
    private val divider: Boolean = false,
) {
    /**
     * The same station: the same words, or one name the other's with only tag-like words after it ("Das Erste HDRAW
     * CABLE" beside "Das Erste HDRAW"). "SPIEGEL TV" and "SPIEGEL Geschichte" differ. The rows a provider puts between
     * its stations ("✦●✦ LOCAL RAW ✦●✦") are one, as in 2.x: they share a tvg-id, and hiding one hides them all.
     */
    fun sameStation(other: StationName): Boolean {
        if (words == other.words || spelledAlike(other)) return true
        if (divider || other.divider) return divider && other.divider
        val (short, long) = if (words.size <= other.words.size) this to other else other to this
        if (short.words.isEmpty() || long.words.subList(0, short.words.size) != short.words) return false
        return long.tagLike.subList(short.words.size, long.words.size).all { it }
    }

    /** The same name written differently: spaces ("NatGeo", "Nat Geo") or one letter ("Documentaris"), never a digit. */
    private fun spelledAlike(other: StationName): Boolean {
        val (one, two) = toString() to other.toString()
        if (one == two) return true
        if (one.length < TYPO_MIN_LENGTH || two.length < TYPO_MIN_LENGTH) return false
        return one.filter { it.isDigit() } == two.filter { it.isDigit() } && oneLetterApart(one, two)
    }

    override fun toString() = words.joinToString("")

    companion object {
        /** Shorter names can be a letter apart and still be two stations. */
        private const val TYPO_MIN_LENGTH = 14

        private fun oneLetterApart(one: String, two: String): Boolean {
            val start = one.commonPrefixWith(two).length
            val end = one.substring(start).commonSuffixWith(two.substring(start)).length
            return maxOf(one.length, two.length) - start - end <= 1
        }

        fun of(name: String): StationName {
            var text = name.trim().withoutSmallCapitals().replace(CountryPrefix, "").replace(Bracketed, " ").replace(Superscripts, " ")
            val kept = text.split(WordBreak).filter { it.isNotEmpty() }.filterNot { CopyTag.matches(it.lowercase()) }
            val words = kept.map { word -> word.lowercase().filter { it.isLetterOrDigit() } }.filter { it.isNotEmpty() }
            val tagLike = kept.filter { word -> word.any { it.isLetterOrDigit() } }
                .map { word -> word.length <= 6 && word.none { it.isLowerCase() } }
            val divider = Divider.matches(name.trim())
            return if (words.isEmpty()) StationName(listOf(name.lowercase()), listOf(false), divider) else StationName(words, tagLike, divider)
        }
    }
}

/**
 * Plebz: a channel's name as words to show, without what tells its copies apart: the leading country, bracketed notes,
 * superscripts and the copies' tags ("Sky Bundesliga HDraw" gives "Sky Bundesliga", "DE: Das Erste HDRAW²" "Das Erste");
 * the name as it came when nothing would be left.
 */
fun stationDisplayName(name: String): String {
    val text = name.trim().withoutSmallCapitals().replace(CountryPrefix, "").replace(Bracketed, " ").replace(Superscripts, " ")
    val kept = text.split(Whitespace).filter { it.isNotEmpty() && !CopyTag.matches(it.lowercase()) }
    return kept.joinToString(" ").ifBlank { name.trim() }
}

/** [StationName] in one word, as tests and logs read it: "Das Erste HDRAW²" gives "daserste". */
internal fun stationName(name: String): String = StationName.of(name).toString()

/** The small capitals some playlists write their tags in ("UHDʀᴀᴡ") as plain ones, so the tags are known. */
private fun String.withoutSmallCapitals(): String = if (none { it in SMALL_CAPITALS }) this else map { letter ->
    SMALL_CAPITALS.indexOf(letter).let { if (it < 0) letter else PLAIN_CAPITALS[it] }
}.joinToString("")

private const val SMALL_CAPITALS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘʀꜱᴛᴜᴠᴡʏᴢ"
private const val PLAIN_CAPITALS = "ABCDEFGHIJKLMNOPRSTUVWYZ"

private val CountryPrefix = Regex("""^(\|[A-Za-z]{2,3}\|\s*|[A-Za-z]{2,3}\s*[:|•\-]\s+|[A-Za-z]{2,3}:\s*)""")
// Framed in ornaments on both sides; bars and brackets are left out, as real names carry them ("|DE| Das Erste |HD|").
private val Divider = Regex("""[^\p{L}\p{N}\s|()\[\]]{2,}.*[^\p{L}\p{N}\s|()\[\]]{2,}""")
private val Bracketed = Regex("""[(\[][^)\]]*[)\]]""")
private val Superscripts = Regex("""[⁰¹²³⁴⁵⁶⁷⁸⁹⁺ᴬ-ᵡ]+""")
private val WordBreak = Regex("""[\s_/|•\-]+""")
private val Whitespace = Regex("""\s+""")
private val CopyTag = Regex(
    """(f|u|q)?hd(raw)?\+?|raw|sd(raw)?|web|low|[48]k|hevc|h\.?26[45]|\d{2,3}fps|\d{3,4}p|backup|cable|kabel|sat|ott|iptv|dvb[cst]?|multi|alt|hq|lq""",
)
