package com.edde746.plezy.app

import com.edde746.plezy.playback.markers.PlebzWebMarkers
import kotlinx.coroutines.Dispatchers
import com.edde746.plezy.backend.ScrubPreviewSource
import com.edde746.plezy.backend.TranscodeQualityPreset
import com.edde746.plezy.crash.Breadcrumb
import com.edde746.plezy.crash.CrashCapture
import com.edde746.plezy.crash.MemoryPressure
import com.edde746.plezy.crash.RuntimeUiState
import com.edde746.plezy.crash.StartupMarks
import com.edde746.plezy.data.settings.DeviceSettings
import com.edde746.plezy.downloads.DownloadedVideo
import com.edde746.plezy.downloads.DownloadedVideoSource
import com.edde746.plezy.input.VideoClickAction
import com.edde746.plezy.livetv.playback.LivePlayerSession
import com.edde746.plezy.livetv.scopeKey
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.FormFactor
import com.edde746.plezy.music.CarUxRestrictionState
import com.edde746.plezy.music.CarUxRestrictions
import com.edde746.plezy.music.automotivePlaybackAllowed
import com.edde746.plezy.model.BackendKind
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.MediaSourceInfo
import com.edde746.plezy.model.ServerId
import com.edde746.plezy.playback.AmbientLightingController
import com.edde746.plezy.playback.follow
import com.edde746.plezy.playback.of
import com.edde746.plezy.playback.output.PlaybackOutput
import com.edde746.plezy.playback.players.ExternalLaunchOutcome
import com.edde746.plezy.playback.players.ExternalPlayerService
import com.edde746.plezy.playback.queue.EpisodeQueue
import com.edde746.plezy.playback.queue.SleepTimer
import com.edde746.plezy.playback.report.OfflineProgressQueue
import com.edde746.plezy.playback.session.PlayRequest
import com.edde746.plezy.playback.session.PlaybackEnvironment
import com.edde746.plezy.playback.session.PlaybackSession
import com.edde746.plezy.playback.session.PlayerSession
import com.edde746.plezy.playback.session.SidecarFetcher
import com.edde746.plezy.playback.session.UrlPlaybackSession
import com.edde746.plezy.playback.session.VideoSessions
import com.edde746.plezy.playback.source.PlaybackSourceResolver
import com.edde746.plezy.playback.source.playbackServers
import com.edde746.plezy.playback.source.PlaybackServers
import com.edde746.plezy.servers.childScope
import com.edde746.plezy.servers.LocalPlaybackHistory
import com.edde746.plezy.servers.LocalPlaybackHistoryStore
import com.edde746.plezy.servers.OnlineServers
import com.edde746.plezy.servers.PlaybackStateStore
import com.edde746.plezy.servers.WatchStateNotifier
import dev.edde746.mpv.engine.EngineState
import dev.edde746.mpv.engine.PlaybackOptions
import dev.edde746.mpv.engine.PlayerEngine
import dev.edde746.mpv.engine.SubtitleStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import com.edde746.plezy.presentation.navigation.PlezyNavigator
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.presentation.player.DeviceLevels
import com.edde746.plezy.presentation.player.DiscordPresence
import com.edde746.plezy.presentation.player.KeepAwakeController
import com.edde746.plezy.presentation.player.MediaControls
import com.edde746.plezy.presentation.player.PlayerConfig
import com.edde746.plezy.presentation.player.BackgroundPolicy
import com.edde746.plezy.presentation.player.PlayerHost
import com.edde746.plezy.presentation.player.PlayerLifecycle
import com.edde746.plezy.presentation.player.PlayerStore
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.settings.AccountPreferencesController
import com.edde746.plezy.settings.PreferencesAccount
import com.edde746.plezy.presentation.settings.JellyfinAccountPreferencesSource
import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.jellyfin.JellyfinClient
import com.edde746.plezy.model.AccountPreferenceKey
import com.edde746.plezy.model.AccountRef
import com.edde746.plezy.playback.tracks.TrackType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * One playback: the OS side ([platform], with its [engine]), the shared [session] over the engine, the player screen's
 * [store] over the session, and where the platform has them the OS media [controls], Discord's Rich Presence
 * ([discord]) and the display output following it. [config] is the store's keymap profile and timings; [request] what
 * was played.
 */
class ActivePlayback internal constructor(
    val request: PlayRequest,
    val platform: PlatformPlayback,
    val session: PlayerSession,
    val store: PlayerStore,
    val config: PlayerConfig,
    internal val controls: MediaControls?,
    internal val discord: DiscordPresence?,
    internal val output: PlaybackOutput?,
    internal val lifecycle: PlayerLifecycle,
    internal val scope: CoroutineScope,
    /**
     * Plebz: the video draws on the app's one video plane (the TV guide's preview, grown to full screen on the second
     * OK and shrunk back on Back) instead of the player screen's own surface.
     */
    val onPlane: Boolean = false,
    /**
     * Plebz: the trailer stage's playback ([PlaybackController.play]'s stage): on the video plane under the stage's own
     * controls, never the player route's.
     */
    val onStage: Boolean = false,
) {
    val engine: PlayerEngine get() = platform.engine

    private val mutableExiting = MutableStateFlow(false)

    /** The player waits for the display to go back to its own mode before it closes: it shows black, and nothing plays. */
    val exiting: StateFlow<Boolean> = mutableExiting.asStateFlow()

    internal fun exit() {
        mutableExiting.value = true
    }

    /** The video stays in sight as the app leaves now ([videoStaysInSight]). */
    internal val videoStaysInSight: Boolean get() = videoStaysInSight(store, platform, session.engineState.value)

    /**
     * The app is out of sight with the video not staying in sight ([videoStaysInSight]), as [foreground] and the ways
     * the video stays in sight change.
     */
    internal fun outOfSight(foreground: Flow<Boolean>): Flow<Boolean> =
        combine(foreground, store.inPictureInPicture, store.videoOnExternalScreen) { inFront, _, _ -> !inFront && !videoStaysInSight }
}

/**
 * Starts and ends the playbacks of one [AppSession]. [play] opens the player ([Route.Player]) over a new
 * [PlatformPlayback] as this device's settings pick it; leaving the player (its route popped by Back or Close, or
 * replaced) ends the playback, which saves the progress and releases the engine. One playback at a time: a play ends
 * the one before it, and a play of what is already playing or opening (the same item, version, source, quality and
 * offline choice, or the same URL) only shows the player. Main thread only.
 *
 * A server's item plays in a [PlaybackSession] over [servers], from its downloaded copy in [downloads] where the
 * source rules pick it; a URL in a [UrlPlaybackSession].
 *
 * In a car (Android Automotive) video follows the vehicle's driving restrictions ([car]): a play waits for the vehicle's
 * verdict before it opens, nothing plays while the car forbids it, and a restriction that comes while the video plays
 * pauses it ([PlayerStore.onPlaybackAllowedChanged]). The required profile picker shown over the player holds it the
 * same way ([holdForProfilePick]).
 *
 * @param scope the app's: each playback runs in a child of it, cancelled as the playback ends.
 * @param notify shows a message over the app ([AppSession.notify]), an error when it says so: why a playback that left
 *   the player stopped, or why the external player didn't start.
 * @param playExternally plays a server's item, as a play asked for it ([PlayRequest.Item]), in the external player.
 * @param car the vehicle's restrictions, shared with the music session (one observer of the car service).
 * @param accountPreferences the active profile's account preferences: track defaults, and Jellyfin's memory of picks.
 */
internal class PlaybackController(
    private val graph: AppGraph,
    private val servers: AppServers,
    private val downloads: DownloadedVideoSource,
    private val downloadedEpisodes: suspend (showGlobalKey: String) -> List<MediaItem>,
    private val platform: AppPlatform,
    private val navigator: PlezyNavigator,
    private val scope: CoroutineScope,
    private val notify: (text: String, isError: Boolean) -> Unit,
    private val externalPlayers: ExternalPlayerService? = null,
    private val playExternally: (suspend (MediaItem, PlayRequest.Item) -> ExternalLaunchOutcome)? = null,
    private val car: () -> CarUxRestrictions? = { null },
    private val accountPreferences: AccountPreferencesController,
) {
    private val mutableActive = MutableStateFlow<ActivePlayback?>(null)

    /** The playback the player shows, or null. */
    val active: StateFlow<ActivePlayback?> = mutableActive.asStateFlow()

    private val mutablePlayingKey = MutableStateFlow<String?>(null)

    /** The global key (`serverId:itemId`) of the server item playing; null for none or a URL's video. */
    val playingKey: StateFlow<String?> = mutablePlayingKey.asStateFlow()

    // Plebz: the TV guide's live preview (as TiviMate and Plebz 2.x): the playback runs without the player route, its
    // picture in the guide's box on the video plane; the second OK shows the player over that very playback, Back from
    // it returns the picture to the box. Nothing reopens either way.
    private val mutablePreviewing = MutableStateFlow(false)

    /** Plebz: the active playback is the guide's preview, not shown by the player route. */
    val previewing: StateFlow<Boolean> = mutablePreviewing.asStateFlow()

    /** Plebz: the player's store rests while the guide previews, and is up to date before the player shows. */
    private fun setPreviewing(on: Boolean) {
        mutableActive.value?.store?.quiet = on
        mutablePreviewing.value = on
    }

    /** Plebz: the play opening now (or last opened) opens as the guide's preview. */
    private var openAsPreview = false

    /** Plebz: the play opening now (or last opened) is the trailer stage's. */
    private var openOnStage = false

    /** Plebz: the guide's preview boxes on screen; the preview stops once none is left. */
    private var previewHosts = 0

    /** Plebz: a popped player keeps its live playback as the guide's preview (the guide is under it); else it stops. */
    var keepAsPreview: (() -> Boolean)? = null

    /** Plebz: told the channel and the group (null: every channel) a live player was on as it left the screen. */
    var liveLeft: ((channel: com.edde746.plezy.livetv.LiveTvChannel, group: String?) -> Unit)? = null

    /** A play waiting for the device settings it opens with. */
    private var opening: Job? = null
    private var openingIdentity: Any? = null
    private var closed = false

    /** The one video at a time, and the last reports of each that ended. */
    private val videoSessions = VideoSessions()

    /** The disposal of the playback stopped last, while its watch-together room still holds its player. */
    private var disposing: Job? = null

    private var exiting: Job? = null

    /** Plebz: intro and credits times for titles whose server has none, when the viewer switched that on. */
    private val webMarkers = PlebzWebMarkers(graph.http)

    /**
     * What every server item's playback shares. Its last reports finish in the graph's scope: after the player closed,
     * and after the app session closed with a playback open.
     */
    private val environment by lazy {
        val playbackServers = servers.manager.playbackServers()
        PlaybackEnvironment(
            servers = playbackServers,
            serverStatus = servers.manager.statusUpdates,
            resolver = PlaybackSourceResolver(playbackServers, downloads, servers.cachedPlaybackMetadata),
            queue = EpisodeQueue(servers.playbackState, servers.manager),
            playbackState = servers.playbackState,
            settings = graph.data.deviceSettings,
            notifier = servers.watchStates,
            offlineQueue = OfflineProgressQueue { serverId, itemId, viewOffsetMs, durationMs ->
                servers.offlineWatchSync.queueProgressUpdate(serverId, itemId, viewOffsetMs, durationMs)
            },
            history = servers.playbackHistory,
            trackers = graph.trackers.playback { servers.profiles.active.value?.id },
            trackerMarks = graph.trackers.watchMarks { servers.profiles.active.value?.id },
            videoSessions = videoSessions,
            sleepTimer = SleepTimer(scope),
            reportScope = graph.scope,
            sidecars = SidecarFetcher(graph.http),
            clock = graph.clock,
            profile = { accountPreferences.activePreferences.value },
            awaitProfile = { accountPreferences.awaitActive() },
            trackSelectionMemory = ::rememberSelections,
            meteredNetwork = { graph.network.value.metered },
            playbackAllowed = ::playbackAllowed,
            downloadedEpisodes = downloadedEpisodes,
            requests = graph.requestDispatcher,
            webMarkers = { backend, item ->
                PlebzWebMarkers.titleIdOf(item)?.let { webMarkers.markers(PlebzWebMarkers.subjectOf(item, backend.fetchExternalIds(it))) }.orEmpty()
            },
        )
    }

    /**
     * Lets a watch-together room go of a playback's player before the player is disposed of ([replaced] by another
     * one or not): the job completes once the room no longer commands it; null when the room never had it.
     */
    var roomRelease: ((playback: ActivePlayback, replaced: Boolean) -> Job?)? = null

    /** Turns on the memory of [type] picks of the Jellyfin account [backend] plays as; false for any other server. */
    private suspend fun rememberSelections(backend: MediaBackend, type: TrackType): Boolean {
        val client = backend as? JellyfinClient ?: return false
        val account = PreferencesAccount(AccountRef.mediaBrowser(client.connection.kind, client.connection.id), JellyfinAccountPreferencesSource(client))
        val key = when (type) {
            TrackType.AUDIO -> AccountPreferenceKey.REMEMBER_AUDIO_SELECTIONS
            TrackType.SUBTITLE -> AccountPreferenceKey.REMEMBER_SUBTITLE_SELECTIONS
        }
        return accountPreferences.ensureRemembersTrackSelections(account, key)
    }

    private val automotive = platform.musicSystem.car != null

    private val mutableHeldForProfile = MutableStateFlow(false)

    /** The required profile picker covers the player ([holdForProfilePick]): nothing plays meanwhile. */
    val heldForProfile: StateFlow<Boolean> = mutableHeldForProfile.asStateFlow()
    private var profileHolds = 0

    /**
     * Runs [pick] (the required profile picker, shown over the player) with the video held: a video that plays pauses,
     * and nothing starts one until [pick] returns ([playbackAllowed]); the same profile chosen, it stays paused for the
     * viewer to resume. Whoever woke the device chooses a profile, and passes its PIN, before the last one's video
     * plays again.
     */
    suspend fun <T> holdForProfilePick(pick: suspend () -> T): T {
        setProfileHolds(profileHolds + 1)
        try {
            return pick()
        } finally {
            setProfileHolds(profileHolds - 1)
        }
    }

    private fun setProfileHolds(holds: Int) {
        profileHolds = holds
        if (mutableHeldForProfile.value == holds > 0) return
        mutableHeldForProfile.value = holds > 0
        val active = mutableActive.value ?: return
        lifecycle(if (holds > 0) "Held for the profile picker" else "Released by the profile picker")
        active.store.onPlaybackAllowedChanged()
    }

    /**
     * Video may play now: the car allows it (or this isn't a car), the profile picker doesn't cover the player
     * ([holdForProfilePick]), a TV in the background isn't holding the video ([PlayerLifecycle.holdsPlayback]), and
     * the player isn't on its way out ([ActivePlayback.exiting]).
     */
    private fun playbackAllowed(): Boolean {
        val active = mutableActive.value
        return vehicleAllows() && !mutableHeldForProfile.value && active?.lifecycle?.holdsPlayback != true && active?.exiting?.value != true
    }

    /** The active playback's video stays in sight as the app leaves now ([ActivePlayback.videoStaysInSight]). */
    val videoStaysInSight: Boolean get() = mutableActive.value?.videoStaysInSight == true

    private fun vehicleAllows(): Boolean =
        automotivePlaybackAllowed(automotive, graph.foreground.value, car()?.state?.value ?: CarUxRestrictionState.UNKNOWN)

    init {
        navigator.addRemovalListener {
            if (it == Route.Player) {
                // Plebz: the guide under the player moves to the channel and group it was left on.
                (mutableActive.value?.session as? LivePlayerSession)?.let { live -> liveLeft?.invoke(live.viewed, live.viewedGroup) }
                if (!returnToPreview()) stop()
            }
        }
    }

    /**
     * What the player store asks of the app: closing the player, fullscreen, always on top, the brightness and the
     * system's volume.
     */
    private val host = object : PlayerHost {
        override fun close() = closePlayer()

        // Plebz: the end card's suggestion: the player closes and the title's page opens (Plebz 2.x).
        override fun openDetails(item: com.edde746.plezy.model.MediaItem) {
            closePlayer()
            val server = com.edde746.plezy.model.ServerId.tryParse(item.serverId) ?: return
            navigator.navigate(Route.MediaDetail(server, item.id).seeded(item))
        }

        override fun setFullscreen(fullscreen: Boolean) = platform.setFullscreen(fullscreen)

        override val keepsOnTop: Boolean get() = platform.keepsOnTop

        override fun setAlwaysOnTop(onTop: Boolean) = platform.setAlwaysOnTop(onTop)

        override val levels: DeviceLevels? get() = platform.deviceLevels

        override val playbackAllowed: Boolean get() = this@PlaybackController.playbackAllowed()
    }

    /**
     * Plays [request] in the player, once this device's settings are read (they pick the engine). Nothing happens once
     * the app is closed.
     *
     * [access] is a server this device isn't signed into, handed over by a cast for a [PlayRequest.Item] of it: the
     * playback resolves, queues and reports on it alone ([handedOverEnvironment]), and nothing of it outlives the
     * playback. Such a play always opens anew.
     */
    fun play(request: PlayRequest, access: MediaBackend? = null, preview: Boolean = false, stage: Boolean = false) {
        if (closed) return
        val identity = playIdentity(request, access)
        // Plebz: a programme picked from the archive starts there, also on the channel already playing: shown as "already
        // playing", the guide's preview brought its live picture instead (2.2.0 and before).
        val fromArchive = (request as? PlayRequest.Live)?.launch?.startAtEpoch != null
        if (identity == openingIdentity || access == null && !fromArchive && identity == mutableActive.value?.let(::activeIdentity)) {
            // Plebz: the guide's preview asked again plays on as it is; a play of it shows the player over it. The
            // trailer stage's plays on as well (it stops first to start a trailer again).
            if (preview || stage) return
            Log.i(TAG) { "Already playing ${request.globalKey ?: "this URL"}: showing the player" }
            openAsPreview = false
            setPreviewing(false)
            if (mutableActive.value != null) navigator.navigate(Route.Player)
            return
        }
        openAsPreview = preview
        openOnStage = stage
        opening?.cancel()
        openingIdentity = identity
        opening = scope.launch {
            val settings = graph.data.deviceSettings.settings()
            val playbackScope = scope.childScope()
            try {
                // Plebz: the trailer stage's trailers always play here, under its controls.
                if (!stage && handOff(request, access)) return@launch playbackScope.cancel()
                // A server item's source resolves first, while the rest gets ready around it.
                val environment = if (access != null) handedOverEnvironment(access) else environment
                val launch = (request as? PlayRequest.Item)?.let { PlaybackSession.prepare(it, environment, playbackScope) }
                // A car mustn't start video before the vehicle said whether it may (bounded by the car service's wait).
                if (automotive) car()?.ensureResolved()
                if (closed) return@launch playbackScope.cancel()
                // The one before goes first, once its room let go of it: two engines never play at once. The fullscreen
                // it entered stays on, and stays the player's.
                val ownsFullscreen = mutableActive.value?.store?.ownsFullscreen == true
                stopPlayback(replaced = true)?.join()
                // One native player at a time: the music session's core is gone before the video's is built.
                graph.playbackCoordinator.claimVideo()
                // Plebz: a bitstream's audio output closes before the next player opens its own.
                platform.awaitAudioOutputFree()
                opening = null
                openingIdentity = null
                // A stop (leaving, a profile switch) while it waited cancelled this launch: it opens nothing.
                if (closed) return@launch playbackScope.cancel()
                ensureActive()
                open(request, environment, settings, playbackScope, launch, ownsFullscreen)
            } catch (e: CancellationException) {
                playbackScope.cancel()
                throw e
            } finally {
                if (opening === coroutineContext[Job]) {
                    opening = null
                    openingIdentity = null
                }
            }
        }
    }

    /** Cancels [play] of [request] with [access] while it still waits to open: it then opens nothing. */
    fun cancelOpening(request: PlayRequest, access: MediaBackend?) {
        if (playIdentity(request, access) != openingIdentity) return
        opening?.cancel()
        opening = null
        openingIdentity = null
    }

    /**
     * Hands [request]'s video to the external player while `use_external_player` is on ([ExternalPlayerService.launch]);
     * false when it didn't start, which an error over the app says why, and the video plays here. A URL's video starts
     * where the link says, as video links do (`t=<seconds>` in its fragment or its query); a server's item at the
     * request's start, else its resume point ([playExternally]). Live TV, a cast's item ([access]) and a watch-together
     * room's file always play here, where they can be followed.
     */
    private suspend fun handOff(request: PlayRequest, access: MediaBackend?): Boolean {
        val players = externalPlayers ?: return false
        if (access != null || (request as? PlayRequest.Item)?.roomStart == true) return false
        if (!graph.data.deviceSettings.value(AppSettings.useExternalPlayer)) return false
        val outcome = when (request) {
            is PlayRequest.Url -> {
                val url = request.url.substringBefore('#')
                val startSeconds = request.url.split('#', '?', '&').drop(1).firstNotNullOfOrNull { if (it.startsWith("t=")) it.drop(2).toDoubleOrNull() else null }
                val name = url.substringBefore('?').substringAfterLast('/')
                val item = MediaItem(
                    id = "url", backend = BackendKind.PLEX, kind = MediaKind.CLIP, title = name,
                    viewOffsetMs = startSeconds?.let { (it * 1000).toLong() },
                )
                players.launch(item, backend = null, videoUrl = url)
            }
            is PlayRequest.Item -> {
                val play = playExternally ?: return false
                // The app's plays carry their item; only a cast's and a room's come without one.
                val item = request.item ?: return false
                play(request.startPosition?.let { item.copy(viewOffsetMs = it.inWholeMilliseconds) } ?: item, request)
            }
            is PlayRequest.Live -> return false
        }
        return when (outcome) {
            ExternalLaunchOutcome.Launched -> true
            is ExternalLaunchOutcome.NotLaunched -> {
                Log.w(TAG) { "The external player didn't start (${outcome.message}): playing here" }
                outcome.message?.let { notify(it, true) }
                false
            }
        }
    }

    /** [ownsFullscreen]: the fullscreen on now is the replaced player's, which this one takes over. */
    private fun open(
        request: PlayRequest,
        environment: PlaybackEnvironment,
        settings: DeviceSettings,
        playbackScope: CoroutineScope,
        launch: PlaybackSession.Launch?,
        ownsFullscreen: Boolean,
    ) {
        // Plebz: Live TV uses createLivePlayback so Live-Puffer mpv config applies only to live streams.
        val playback = if (request is PlayRequest.Live) platform.createLivePlayback(settings) else platform.createPlayback(settings)
        val session = session(request, environment, playback, playbackScope, ::closePlayer)
        val passthrough = platform.deviceFeatures().audioPassthrough
        val config = graph.playerConfig(platform.playerConfig).copy(
            audioPassthrough = passthrough,
            audioPassthroughOn = passthrough && settings.audioPassthroughOn(platform.formFactor),
        )
        val ambientLighting = platform.shaderFiles?.takeIf { playback.runsAmbientLighting }?.let { files ->
            AmbientLightingController(playback.engine, files, graph.playerPreferences::setAmbientLighting, playbackScope)
        }
        // A server item's store commands the session's engine: its seeks are in the item's time (a stacked item's other
        // part opens), and a pause or play while a file reopens (the next episode) is how the new file opens.
        val store = PlayerStore(
            (session as? PlaybackSession)?.engine ?: playback.engine, session, host, graph.playerPreferences, config, playbackScope,
            shaderFiles = platform.shaderFiles, importsShaders = platform.hasFileDialogs, ambientLighting = ambientLighting,
            fullscreen = platform.isFullscreen, ownsFullscreen = ownsFullscreen && platform.isFullscreen,
            upscalerLimits = graph.upscalerLimits,
        )
        store.quiet = openAsPreview
        val controls = playback.mediaControls?.let { MediaControls(store, session, it, playbackScope) }
        val discord = platform.discordPresence?.let {
            DiscordPresence(
                store, session, graph.data.deviceSettings.observe(AppSettings.enableDiscordRpc),
                it, playbackScope, graph.clock,
                poster = { item -> ServerId.tryParse(item.serverId)?.let(servers.manager::client)?.let { b -> graph.discordPosters.posterFor(item, b) } },
            )
        }
        val output = playback.output?.let {
            // Plebz: respect separate Live-TV frame-rate matching switch so zapping avoids HDMI mode handshakes unless enabled.
            // The trailer stage never switches the display's rate: a black second between every two trailers.
            val outputSettings = if (openOnStage) {
                graph.data.deviceSettings.observe().map { s -> s.copy(matchFrameRate = false) }
            } else if (session is LivePlayerSession) {
                graph.data.deviceSettings.observe().map { s -> s.copy(matchFrameRate = s.matchFrameRate && s.matchFrameRateLiveTv) }
            } else {
                graph.data.deviceSettings.observe()
            }
            PlaybackOutput(
                session.engineState, store.state.map { s -> s.fullscreen }, platform.formFactor,
                outputSettings, it, playbackScope,
            ).also { output -> store.followOutput(output.negotiating, output::setHdr, output::setDolbyVisionConversion) }
        }
        playback.attach(store)
        if (session is PlaybackSession && output != null) session.beforeOpen = output::preOpen
        if (session is PlaybackSession && launch != null) session.start(launch)
        KeepAwakeController(playbackScope) { playback.keepDisplayAwake(it) }.follow(store.state)
        val background = PlayerLifecycle(
            store, session, controls, output,
            BackgroundPolicy.of(platform.formFactor, platform.appleTv, automotive),
            videoStaysInSight = { videoStaysInSight(store, playback, session.engineState.value) },
            close = ::closePlayer,
            foreground = graph.foreground,
            scope = playbackScope,
        )
        val active = ActivePlayback(request, playback, session, store, config, controls, discord, output, background, playbackScope, onPlane = openAsPreview || openOnStage, onStage = openOnStage)
        mutableActive.value = active
        car()?.takeIf { automotive }?.let { vehicle ->
            playbackScope.launch {
                vehicle.state.map { vehicleAllows() }.distinctUntilChanged().drop(1).collect { store.onPlaybackAllowedChanged() }
            }
        }
        // Something but the viewer started the video (audio focus back) while the car or a TV in the background
        // forbids it: it pauses again at once.
        playbackScope.launch {
            session.engineState.map { it.loaded && !it.paused && !it.eof }.distinctUntilChanged().collect { playing ->
                if (!playing || playbackAllowed()) return@collect
                lifecycle("Playback started while not allowed: paused")
                playback.engine.setPaused(true)
            }
        }
        lifecycle("Player opened", "engine" to playback.engine::class.simpleName.orEmpty(), "url" to (request is PlayRequest.Url))
        playbackScope.launch {
            session.engineState.first { it.video != null }
            lifecycle("First frame")
        }
        StartupMarks.uiState(RuntimeUiState.PLAYER)
        // What a memory warning reports of the playback.
        MemoryPressure.playback = {
            val state = session.engineState.value
            val positionMs = (state.positionSeconds * 1000).toLong()
            MemoryPressure.playbackData(true, !state.paused, positionMs, state.cacheEndSeconds?.let { (it * 1000).toLong() } ?: positionMs)
        }
        mutablePlayingKey.value = request.globalKey
        // A server item's key follows the session: the next episode, a queue's entry played in place.
        if (session is PlaybackSession) {
            playbackScope.launch { session.playingKey.drop(1).collect { if (mutableActive.value?.session === session) mutablePlayingKey.value = it } }
        }
        // Plebz: the guide's preview opens in its box; the player route comes with the second OK ([promotePreview]).
        if (openAsPreview) {
            setPreviewing(true)
            if (previewHosts == 0) stopPreviewSoon()
        } else if (!openOnStage) {
            // Plebz: the trailer stage is its own screen; it shows no player.
            navigator.navigate(Route.Player)
        }
    }

    /** Plebz: the guide's preview plays or opens [request]'s channel (its zaps followed): a second OK on it. */
    fun previewPlays(request: PlayRequest.Live): Boolean {
        if (openAsPreview && opening != null && openingIdentity == playIdentity(request, null)) return true
        return previewChannelKey() == request.launch.channel.scopeKey
    }

    /**
     * Plebz: the channel the guide's preview plays now (its zaps followed), or null without a preview, also while one
     * opens.
     */
    fun previewChannelKey(): String? {
        if (!mutablePreviewing.value && !(openAsPreview && opening != null)) return null
        val request = (mutableActive.value?.request ?: return null) as? PlayRequest.Live ?: return null
        val session = mutableActive.value?.session as? com.edde746.plezy.livetv.playback.LivePlayerSession
        return (session?.viewed ?: request.launch.channel).scopeKey
    }

    /**
     * Plebz: shows the player over the guide's preview, which plays on; false when no preview runs or opens. Its zap
     * list is narrowed to the guide's [group] (null: every channel).
     */
    fun promotePreview(group: String?): Boolean {
        if (!mutablePreviewing.value && !(openAsPreview && opening != null)) return false
        (mutableActive.value?.session as? LivePlayerSession)?.followGuide(group)
        openAsPreview = false
        setPreviewing(false)
        if (mutableActive.value != null) navigator.navigate(Route.Player)
        return true
    }

    /** Plebz: whether a guide preview box is on screen (a phone on its side shows none: its tune opens the player). */
    val hasPreviewHost: Boolean get() = previewHosts > 0

    /** Plebz: the channel the guide's preview plays (its zaps followed), or null without a preview. */
    fun previewChannel(): com.edde746.plezy.livetv.LiveTvChannel? {
        if (!mutablePreviewing.value && !(openAsPreview && opening != null)) return null
        val request = (mutableActive.value?.request ?: return null) as? PlayRequest.Live ?: return null
        val session = mutableActive.value?.session as? com.edde746.plezy.livetv.playback.LivePlayerSession
        return session?.viewed ?: request.launch.channel
    }

    /** Plebz: a guide preview box came on screen; the returned function takes it off. The last one off ends the preview. */
    fun attachPreviewHost(): () -> Unit {
        previewHosts++
        var attached = true
        return {
            if (attached) {
                attached = false
                previewHosts--
                if (previewHosts == 0) stopPreviewSoon()
            }
        }
    }

    /** Plebz: ends the guide's preview, unless a box takes it back on screen within a moment (a recomposition). */
    private fun stopPreviewSoon() {
        scope.launch {
            kotlinx.coroutines.delay(PREVIEW_HOST_GRACE)
            if (previewHosts == 0 && (mutablePreviewing.value || openAsPreview && opening != null)) stop()
        }
    }

    /** Plebz: the trailer stage's playback plays or opens. */
    private fun stagePlays(): Boolean = mutableActive.value?.onStage == true || openOnStage && opening != null

    /** Plebz: stops the trailer stage's playback, playing or opening; another playback plays on. */
    fun stopStage() {
        if (stagePlays()) stop()
    }

    /** Plebz: closing the player gives [playback] back to the guide's box instead of ending it. */
    private fun returnsToPreview(playback: ActivePlayback): Boolean =
        playback.request is PlayRequest.Live && playback.onPlane && (playback.session as? LivePlayerSession)?.endedAway != true &&
            keepAsPreview?.invoke() == true

    /** Plebz: the popped player's live playback goes back into the guide's box. */
    private fun returnToPreview(): Boolean {
        val active = mutableActive.value ?: return false
        if (!returnsToPreview(active)) return false
        setPreviewing(true)
        if (previewHosts == 0) stopPreviewSoon()
        return true
    }

    /**
     * The session of [request] over [playback]'s engine, running in [scope], a server item's in [environment]; [close]
     * leaves the player (a session that can't go on: a live start that failed, a playback stopped in the background).
     */
    private fun session(request: PlayRequest, environment: PlaybackEnvironment, playback: PlatformPlayback, scope: CoroutineScope, close: () -> Unit): PlayerSession =
        when (request) {
            is PlayRequest.Url -> UrlPlaybackSession(
                playback.engine,
                request.url,
                { PlaybackOptions.of(graph.data.deviceSettings.settings(), playback.hardwareDecoder) },
                SubtitleStyle.follow(graph.data.deviceSettings.observe()),
                scope,
                playbackAllowed = ::playbackAllowed,
            )
            is PlayRequest.Item -> PlaybackSession(playback.engine, playback.hardwareDecoder, environment, scope)
            is PlayRequest.Live -> LivePlayerSession(
                engine = playback.engine,
                launch = request.launch,
                servers = { request.servers.entries },
                client = request.servers::client,
                playbackOptions = { PlaybackOptions.of(graph.data.deviceSettings.settings(), playback.hardwareDecoder) },
                quality = ::defaultQuality,
                subtitleStyle = SubtitleStyle.follow(graph.data.deviceSettings.observe()),
                videoClick = graph.data.deviceSettings.observe(AppSettings.clickVideoTogglesPlayback).map(VideoClickAction::of),
                foreground = graph.foreground,
                tv = platform.formFactor == FormFactor.TV,
                leave = { notice ->
                    notice?.let { notify(it, false) }
                    close()
                },
                playbackAllowed = ::playbackAllowed,
                parentScope = scope,
                backgroundScope = this.scope,
                clock = graph.clock,
                // Plebz: enable mpv live buffer lead, stall guard and fast variant fallback for Live TV.
                liveBuffer = { graph.data.deviceSettings.value(AppSettings.liveTvBuffer) },
                enablePlaybackGuards = true,
                compute = Dispatchers.Default,
            )
        }

    /**
     * Where a handed-over server's item plays ([play]'s access): that server alone, always online and visible; its own
     * queue state; its reports to that server only, with no trackers, no offline queue, no watch-state events for this
     * device's screens and a history of its own; the tracks its user's account preferences pick; nothing stored on this
     * device.
     */
    private suspend fun handedOverEnvironment(server: MediaBackend): PlaybackEnvironment {
        // The handed-over user's track defaults (language, subtitle mode), as a play on their own device applies them;
        // in memory for this playback only. Plex folds them into the stream its server marks selected already.
        val preferences = (server as? JellyfinClient)?.let { client ->
            try {
                withTimeoutOrNull(AccountPreferencesController.ACTIVE_WAIT) { client.fetchAccountPreferences() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, e) { "The handed-over account's preferences didn't load: the file's defaults apply" }
                null
            }
        }
        val only = object : PlaybackServers, OnlineServers {
            override fun client(serverId: ServerId): MediaBackend? = server.takeIf { it.serverId == serverId }

            override fun isServerVisible(serverId: ServerId): Boolean = true

            override val refusedServerIds: Set<ServerId> get() = emptySet()

            override fun isClientOnline(serverId: ServerId): Boolean = serverId == server.serverId

            override val visibleOnlineClients: Map<ServerId, MediaBackend> get() = mapOf(server.serverId to server)

            override val onlineClients: Map<ServerId, MediaBackend> get() = visibleOnlineClients

            override val changes: Flow<Unit> get() = emptyFlow()
        }
        val playbackState = PlaybackStateStore()
        val history = object : LocalPlaybackHistoryStore {
            private var entries = emptyMap<String, Long>()

            override suspend fun read(): Map<String, Long> = entries

            override suspend fun write(history: Map<String, Long>) {
                entries = history
            }
        }
        return PlaybackEnvironment(
            servers = only,
            serverStatus = emptyFlow(),
            resolver = PlaybackSourceResolver(only, NoDownloadedVideos, servers.cachedPlaybackMetadata),
            queue = EpisodeQueue(playbackState, only),
            playbackState = playbackState,
            settings = graph.data.deviceSettings,
            notifier = WatchStateNotifier(),
            offlineQueue = null,
            history = LocalPlaybackHistory(history, graph.clock),
            trackers = null,
            trackerMarks = null,
            videoSessions = videoSessions,
            sleepTimer = SleepTimer(scope),
            reportScope = graph.scope,
            sidecars = SidecarFetcher(graph.http),
            clock = graph.clock,
            meteredNetwork = { graph.network.value.metered },
            profile = { preferences },
            playbackAllowed = ::playbackAllowed,
            requests = graph.requestDispatcher,
        )
    }

    /**
     * The quality playback starts at, a live tune's cap too: the cellular preset on a metered network when one is set,
     * else the default.
     */
    internal suspend fun defaultQuality(): TranscodeQualityPreset {
        val settings = graph.data.deviceSettings
        val cellular = if (graph.network.value.metered) settings.value(AppSettings.cellularQualityPreset) else null
        return cellular ?: settings.value(AppSettings.defaultQualityPreset)
    }

    /** Leaves the player: pops it. A late Back while it goes does nothing. */
    private fun closePlayer() {
        // Plebz: the guide's preview and the trailer stage's playback have no player route to pop: they stop.
        if (mutablePreviewing.value || openAsPreview && opening != null || stagePlays()) return stop()
        if (exiting != null) return
        val playback = mutableActive.value
        val output = playback?.output
        // Plebz: a channel going back into the guide's box plays on, so its display mode stays.
        if (output == null || !output.restoresBeforeExit || returnsToPreview(playback)) {
            navigator.pop(Route.Player)
            return
        }
        exiting = scope.launch {
            playback.engine.setPaused(true)
            playback.exit()
            playback.store.onPlaybackAllowedChanged()
            withTimeoutOrNull(EXIT_RESTORE_TIMEOUT) { output.releaseBeforeExit() }
            exiting = null
            if (mutableActive.value === playback) navigator.pop(Route.Player)
        }
    }

    /**
     * Ends the current playback, if any, and cancels a play still opening, which then opens nothing: leaves
     * fullscreen when Exit fullscreen on player close is on (a playback replaced at once keeps it), takes down the
     * media controls, Discord's activity and the display output, lets the display sleep, lets a watch-together room go
     * of the player ([roomRelease], waiting up to [ROOM_RELEASE_TIMEOUT] for it), then releases the platform's side,
     * stops the store, closes the session (which saves the progress and releases the engine), and last stops what the
     * playback ran. The player closing with it gives the screen its own brightness back; a playback replaced at once
     * keeps the one the viewer swiped to.
     */
    fun stop() {
        opening?.cancel()
        opening = null
        openingIdentity = null
        openAsPreview = false
        openOnStage = false
        stopPlayback(replaced = false)
    }

    /** The job that disposes of the playback once its room let go of it; null when it is disposed of already. */
    private fun stopPlayback(replaced: Boolean): Job? {
        exiting?.cancel()
        exiting = null
        val playback = mutableActive.value ?: return null
        mutableActive.value = null
        mutablePreviewing.value = false
        mutablePlayingKey.value = null
        MemoryPressure.playback = null
        StartupMarks.uiState(RuntimeUiState.MAIN_SCREEN)
        lifecycle("Player disposed", "replaced" to replaced)
        if (!replaced && platform.isFullscreen) {
            // Closing the player leaves fullscreen only with Exit fullscreen on player close (off by default).
            scope.launch {
                if (graph.data.deviceSettings.value(AppSettings.exitFullscreenOnPlayerClose)) platform.setFullscreen(false)
            }
        }
        if (!replaced) platform.deviceLevels?.restoreBrightness()
        val roomReleased = roomRelease?.invoke(playback, replaced)
        playback.controls?.release()
        playback.discord?.release()
        playback.output?.release()
        playback.platform.keepDisplayAwake(false)
        if (roomReleased == null || roomReleased.isCompleted) {
            dispose(playback)
            return null
        }
        return scope.launch {
            if (withTimeoutOrNull(ROOM_RELEASE_TIMEOUT) { roomReleased.join() } == null) Log.w(TAG) { "The room didn't let go of the player in time" }
            dispose(playback)
        }.also { disposing = it }
    }

    private fun dispose(playback: ActivePlayback) {
        playback.platform.release()
        playback.store.release()
        playback.session.close()
        playback.scope.cancel()
    }

    /**
     * Stops the playback (as [stop], once its room let go of it) and waits for its native stop and last reports, and
     * any earlier playback's.
     */
    suspend fun shutdownVideo() {
        stopPlayback(replaced = false)?.join()
        videoSessions.shutdownVideo()
    }

    /**
     * Waits for the last reports of the playbacks that ended, a playback stopped while its room held its player
     * included: what the screens read after a playback is then what the server took of it.
     */
    suspend fun awaitEnded() {
        disposing?.join()
        videoSessions.awaitRetirements()
    }

    /** Ends the playback for good, and any play still opening: the app is closing. */
    fun close() {
        closed = true
        stop()
    }

    /** What makes two [play]s the same: a handed-over server's [access] opens anew each time. */
    private fun playIdentity(request: PlayRequest, access: MediaBackend?): Any = if (access != null) identity(request) to access else identity(request)

    /** What makes two plays the same launch (the item, version, source, quality and offline choice; a URL). */
    private fun identity(request: PlayRequest): Any = when (request) {
        is PlayRequest.Item -> ItemIdentity(request.globalKey, request.mediaIndex, request.mediaSourceId, request.qualityPreset, request.offline)
        is PlayRequest.Url -> request.url
        // Plebz: and the moment in the archive it starts at (IPTV catch-up); null live.
        is PlayRequest.Live -> LiveIdentity(request.launch.channel.scopeKey, request.launch.startAtEpoch)
    }

    /** The launch [active] plays now: its request, moved on by the in-place reloads that opened ([PlaybackSession.launched]). */
    private fun activeIdentity(active: ActivePlayback): Any {
        // Plebz: a live playback is the channel it was zapped to, not the one it opened with.
        val launched = (active.request as? PlayRequest.Live)?.launch?.channel?.scopeKey
        val viewed = (active.session as? LivePlayerSession)?.viewed?.scopeKey
        if (viewed != null && viewed != launched) return LiveIdentity(viewed, null)
        return identity((active.session as? PlaybackSession)?.launched ?: active.request)
    }

    /** Plebz: what makes two live plays the same: the channel, and where in its archive they start. */
    private data class LiveIdentity(val channel: String, val startAtEpoch: Long?)

    /** A `player.lifecycle` breadcrumb: what the crash report's trail says the player did. */
    private fun lifecycle(message: String, vararg data: Pair<String, Any>) {
        CrashCapture.breadcrumb(Breadcrumb("player.lifecycle", message, mapOf(*data)))
    }

    private data class ItemIdentity(
        val key: String,
        val mediaIndex: Int,
        val mediaSourceId: String?,
        val qualityPreset: TranscodeQualityPreset?,
        val offline: Boolean,
    )
}

/** A device without downloads (Apple TV), and the music session: every item streams from its server. */
internal object NoDownloadedVideos : DownloadedVideoSource {
    override suspend fun resolve(
        serverId: ServerId,
        itemId: String,
        mediaIndex: Int?,
        mediaSourceId: String?,
        allowAnyVersion: Boolean,
        partIndex: Int,
    ): DownloadedVideo? = null

    override suspend fun sidecarSubtitles(video: DownloadedVideo, metadata: MediaItem?): List<String> = emptyList()

    override suspend fun artworkUrl(serverId: ServerId, path: String): String? = null

    override suspend fun scrubPreview(serverId: ServerId, itemId: String, mediaInfo: MediaSourceInfo?): ScrubPreviewSource? = null
}

private const val TAG = "playback"

/**
 * Plebz: how long the guide's preview waits for a box to show it again before it stops: a recomposition, or the guide
 * coming back as the player closes, takes a frame or two; leaving the guide shouldn't leave its sound playing on.
 */
private val PREVIEW_HOST_GRACE = kotlin.time.Duration.parse("0.5s")

/** The longest a player's disposal waits for its watch-together room to let go of it. */
private val ROOM_RELEASE_TIMEOUT = 2.seconds

private val EXIT_RESTORE_TIMEOUT = 4.seconds

/**
 * The video stays in sight as the app leaves: picture in picture shows it (its window up, or opening as the app leaves
 * while it plays: auto picture in picture opens for a playing video only), or an external screen does.
 */
private fun videoStaysInSight(store: PlayerStore, playback: PlatformPlayback, state: EngineState): Boolean =
    store.inPictureInPicture.value || store.videoOnExternalScreen.value ||
        playback.pictureInPictureStarting && state.loaded && !state.paused && !state.eof
