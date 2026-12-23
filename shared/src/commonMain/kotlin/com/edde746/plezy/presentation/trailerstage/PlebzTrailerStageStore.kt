package com.edde746.plezy.presentation.trailerstage

import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.browse.toCardUi
import com.edde746.plezy.presentation.libraries.PlebzYearRanges
import com.edde746.plezy.presentation.settings.SettingsPageStore
import com.edde746.plezy.servers.childScope
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Plebz: what the trailer stage asks of the app's one player. */
interface TrailerStagePlayer {
    /** Plays [url] full screen under the stage, in place of what played; nothing reported, nothing remembered. */
    fun play(url: String)

    /** Stops the stage's playback, if it is the one playing. */
    fun stop()

    fun setPaused(paused: Boolean)

    /** The stage's playback of [url] as it goes; null while it opens, and once it stopped or something else plays. */
    fun playback(url: String): Flow<TrailerStagePlayback?>
}

/** Plebz: a trailer's playback: [started] once its picture shows; [ended] at its end; [failed] when it won't play. */
data class TrailerStagePlayback(
    val started: Boolean = false,
    val playing: Boolean = false,
    val ended: Boolean = false,
    val failed: Boolean = false,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double? = null,
)

/** Plebz: the trailer stage's two faces: the questions, then the trailers. */
enum class TrailerStagePhase { SETUP, STAGE }

/** Plebz: the end of the evening and its one honest number: how many titles were looked at, how many had a trailer. */
data class TrailerStageEnd(val title: String, val report: String)

/**
 * Plebz: what the stage shows. [card] is the title in hand (its facts over the picture, its backdrop on the cover);
 * [switching] covers the picture while a trailer opens (the old frame gone, the new one not there yet), [end] in place
 * of everything once no trailer is left.
 */
data class TrailerStageUiState(
    val phase: TrailerStagePhase = TrailerStagePhase.SETUP,
    val card: MediaCardUi? = null,
    val switching: Boolean = true,
    val playing: Boolean = false,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double? = null,
    val hasPrevious: Boolean = false,
    val end: TrailerStageEnd? = null,
)

/**
 * Plebz: the trailer stage under Explore (Plebz 2.x's `TrailerStageScreen`): one trailer after another, full screen,
 * for whatever the viewer asked for ([setup], asked once per run of the app: [remembered] starts at once with this
 * run's answer, which [remember] keeps). Trailers come from [TrailerStageQueue]; a trailer that ends or won't play (an
 * error, or no picture within [openTimeout]) gives way to the next. [next] and [previous] walk the evening (the ones
 * seen are kept, so Back in time replays them), [togglePause] holds the picture, [openTitle] opens the title's page
 * ([openDetail]) and [chooseAgain] goes back to the questions.
 *
 * The playback lives only while the stage is on screen ([shown], [hidden]): a page over it, another destination or the
 * app's going to the background stop it, and the stage starts its trailer again from the top when it comes back
 * (which is the only position a trailer has). [release] when the route goes.
 */
class PlebzTrailerStageStore internal constructor(
    settings: DeviceSettingsRepository,
    libraries: Flow<List<TrailerStageLibrary>>,
    private val player: TrailerStagePlayer,
    remembered: TrailerStageSelection?,
    private val remember: (TrailerStageSelection?) -> Unit,
    private val openDetail: (MediaItem) -> Unit,
    foreground: Flow<Boolean>,
    parentScope: CoroutineScope,
    private val clock: Clock = Clock.System,
    private val random: Random = Random.Default,
    private val openTimeout: Duration = OPEN_TIMEOUT,
) {
    private val scope = parentScope.childScope()
    private val mutableState = MutableStateFlow(TrailerStageUiState())
    val state: StateFlow<TrailerStageUiState> = mutableState.asStateFlow()

    private val upperYear: Int get() = PlebzYearRanges.yearOf(clock.now()) + 1

    private var queue: TrailerStageQueue? = null
    private val history = mutableListOf<TrailerStageEntry>()
    private var index = -1
    private var generation = 0
    private var watch: Job? = null
    private var onScreen = false

    /** The trailer in hand stopped while on screen (the app left): it starts again once the app is back. */
    private var interrupted = false

    // After the evening's own state: a start the page asks for at once finds it there.
    private val setupPage = PlebzTrailerStageSetup(
        settings, libraries, remembered ?: TrailerStageSelection(), { upperYear }, scope, ::start,
    )

    /** The questions' page. */
    val setup: SettingsPageStore get() = setupPage

    init {
        if (remembered != null) setupPage.startWhenReady()
        scope.launch {
            foreground.collect { inFront ->
                if (inFront && interrupted && onScreen) {
                    interrupted = false
                    play()
                }
            }
        }
    }

    /** The stage came on screen: the trailer in hand plays (again, from its top). */
    fun shown() {
        onScreen = true
        play()
    }

    /** The stage left the screen: its playback stops. */
    fun hidden() {
        onScreen = false
        interrupted = false
        halt()
    }

    fun next() {
        if (mutableState.value.phase != TrailerStagePhase.STAGE || mutableState.value.end != null) return
        advance()
    }

    /** The trailer before this one; at the first, this one again from its top. */
    fun previous() {
        val now = mutableState.value
        if (now.phase != TrailerStagePhase.STAGE || index < 0) return
        // After the last one, Back in time is the last one again.
        show(if (now.end == null && index > 0) index - 1 else index)
    }

    fun togglePause() {
        val now = mutableState.value
        if (now.phase != TrailerStagePhase.STAGE || now.switching || now.end != null) return
        player.setPaused(now.playing)
    }

    /** Opens the title in hand's page; its trailer stops and starts again on return. */
    fun openTitle() {
        history.getOrNull(index)?.let { openDetail(it.item) }
    }

    /** Back to the questions, this run's answer forgotten (the page keeps it to edit). */
    fun chooseAgain() {
        remember(null)
        halt()
        queue?.dispose()
        queue = null
        history.clear()
        index = -1
        mutableState.value = TrailerStageUiState(phase = TrailerStagePhase.SETUP)
    }

    fun release() {
        halt()
        queue?.dispose()
        setupPage.release()
        scope.cancel()
    }

    private fun start(selection: TrailerStageSelection, libraries: List<TrailerStageLibrary>) {
        remember(selection)
        queue?.dispose()
        queue = TrailerStageQueue(libraries, selection, scope, upperYear, random)
        history.clear()
        index = -1
        mutableState.value = TrailerStageUiState(phase = TrailerStagePhase.STAGE)
        advance()
    }

    /** The next trailer: one seen already (after [previous]), else the queue's. */
    private fun advance() {
        if (index + 1 < history.size) return show(index + 1)
        val queue = queue ?: return
        halt()
        val asked = generation
        mutableState.update { it.copy(switching = true, playing = false) }
        scope.launch {
            val entry = queue.next()
            if (asked != generation || this@PlebzTrailerStageStore.queue !== queue) return@launch
            if (entry == null) {
                mutableState.update {
                    it.copy(
                        end = TrailerStageEnd(
                            if (queue.found == 0) T.trailerStage.noTrailers else T.trailerStage.allSeen,
                            T.trailerStage.report(queue.examined.toString(), queue.found.toString()),
                        ),
                        switching = false,
                        playing = false,
                    )
                }
                return@launch
            }
            history += entry
            show(history.lastIndex)
        }
    }

    /** Puts the [at]th trailer of the evening in hand, and plays it while on screen. */
    private fun show(at: Int) {
        halt()
        index = at
        val entry = history[at]
        mutableState.update {
            it.copy(
                card = entry.item.toCardUi(entry.client), switching = true, playing = false,
                positionSeconds = 0.0, durationSeconds = null, hasPrevious = at > 0, end = null,
            )
        }
        play()
    }

    /** Plays the trailer in hand, following its playback; nothing while off screen or with none in hand. */
    private fun play() {
        val entry = history.getOrNull(index) ?: return
        if (!onScreen || mutableState.value.phase != TrailerStagePhase.STAGE || mutableState.value.end != null) return
        halt()
        val mine = generation
        mutableState.update { it.copy(switching = true, playing = false, positionSeconds = 0.0) }
        player.play(entry.url)
        watch = scope.launch {
            launch {
                // No picture in time: this one won't play, the next usually does.
                delay(openTimeout)
                if (mine == generation && !mutableState.value.playingSeen) advance()
            }
            var seen = false
            player.playback(entry.url).collect { playback ->
                if (mine != generation) return@collect
                when {
                    playback == null -> if (seen) {
                        // Stopped from outside while on screen (the app left): again once it is back.
                        seen = false
                        interrupted = true
                        mutableState.update { it.copy(switching = true, playing = false) }
                    }
                    playback.failed || playback.ended -> advance()
                    else -> {
                        seen = true
                        mutableState.update {
                            it.copy(
                                switching = !playback.started,
                                playing = playback.playing,
                                positionSeconds = playback.positionSeconds,
                                durationSeconds = playback.durationSeconds,
                            )
                        }
                    }
                }
            }
        }
    }

    /** Stops following and playing the trailer in hand. */
    private fun halt() {
        generation++
        watch?.cancel()
        watch = null
        player.stop()
    }

    /** A picture came of the trailer in hand. */
    private val TrailerStageUiState.playingSeen: Boolean get() = !switching

    companion object {
        /** How long a trailer may take to show its picture before the next one gets its turn. */
        val OPEN_TIMEOUT: Duration = 20.seconds
    }
}
