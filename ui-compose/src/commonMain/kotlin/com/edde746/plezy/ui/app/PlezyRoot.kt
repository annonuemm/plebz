package com.edde746.plezy.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.edde746.plezy.format.localToday
import com.edde746.plezy.presentation.home.PlebzSeason
import com.edde746.plezy.app.RootScreen
import com.edde746.plezy.app.RootSession
import com.edde746.plezy.presentation.theme.Appearance
import com.edde746.plezy.settings.StartIntroStyle
import com.edde746.plezy.ui.components.appArea
import com.edde746.plezy.ui.components.beyond
import com.edde746.plezy.ui.components.PlebzLoader // Plebz: its loader in place of Material's spinners
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.updates.UpdateDialog
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/**
 * The product app: [root] on [platform], the splash while the database opens, the startup failure screen when it can't
 * or the earlier releases' data can't be imported ([RootScreen.Failed], whose Retry starts again), then the app. They
 * switch without a cross-fade. The splash and the failure screen paint the theme the app will start in
 * ([RootSession.startupAppearance]) once the stored settings are read, the device's default before. With
 * [transparentWhileLoading] the splash paints no background, so the platform's launch screen under the window stays on
 * display (Android, whose window already holds the user's launch colour); the failure screen is always opaque. Where
 * the platform has [PlezyPlatform.updates], their launch check runs once the app shows and their dialog shows over it.
 * [onResetData] resets the app's saved data when the start failed for it ([StartupFailureScreen]'s Reset app data) and
 * starts the app again; null where the platform's database never fails here.
 *
 * Plebz: with [intro] (the product app on Android) the start intro ([StartIntro]) plays over all of that, once per
 * activity (a rotation doesn't replay it): the app starts underneath, keys and taps go to the intro's skip until it has
 * handed over. A title opened from outside brings its picture instead ([arrival]).
 */
@Composable
fun PlezyRoot(
    root: RootSession,
    platform: PlezyPlatform,
    modifier: Modifier = Modifier,
    transparentWhileLoading: Boolean = false,
    onResetData: (suspend () -> Unit)? = null,
    storageRepair: PlebzStorageRepair? = null, // Plebz: "Speicher reparieren" on the failure screen
    intro: Boolean = false,
    arrival: PlebzArrival? = null,
) {
    val screen by root.screen.collectAsState()
    val app = (screen as? RootScreen.Main)?.app
    val appearance = shownAppearance(root)
    val loading = screen == RootScreen.Starting && transparentWhileLoading
    val player = app != null && key(app) { playerShown(app) }
    // Plebz: the start intro, while it shows.
    var introUp by rememberSaveable { mutableStateOf(intro) }
    var introSkipped by remember { mutableStateOf(false) }
    // Plebz: the app composes once the intro's logo stands, not while it moves (the box drops frames meanwhile).
    var appComposes by rememberSaveable { mutableStateOf(!intro) }
    PlezyFrame(root.graph, platform, appearance, modifier, transparent = loading || player, playerShown = player) {
        Box(
            Modifier.fillMaxSize().onPreviewKeyEvent { event ->
                // Plebz: keys skip the intro and never reach the app starting under it.
                if (introUp && event.type == KeyEventType.KeyDown) introSkipped = true
                introUp || arrival?.onKey(event.type == KeyEventType.KeyDown) == true
            },
        ) {
            when (val shown = screen) {
                RootScreen.Starting -> {
                    val startup by root.startup.state.collectAsState()
                    if (!introUp) StartingScreen(startup.status, transparent = loading)
                }
                is RootScreen.Failed -> StartupFailureScreen(shown.record, root::retry, onResetData, storageRepair)
                is RootScreen.Main -> if (appComposes || !introUp) key(shown.app) { AppContent(shown.app) }
            }
            // Plebz: the picture a launcher opened a title with, until its page stands.
            arrival?.let { PlebzArrivalCover(it, screen) }
            if (introUp) {
                val startup by root.startup.state.collectAsState()
                StartIntro(
                    appearance = appearance,
                    ready = screen is RootScreen.Failed || screen is RootScreen.Main && appComposes,
                    skipped = introSkipped,
                    status = startup.status,
                    platform = platform,
                    onSkip = { introSkipped = true },
                    onDone = { introUp = false },
                    onSettled = { appComposes = true },
                )
            }
        }
        platform.updates?.let { updates ->
            LaunchedEffect(updates) { updates.checkAtLaunch(root) }
            // Plebz: never over the start intro; a window found meanwhile waits for it.
            if (!introUp) UpdateDialog(updates)
        }
    }
}

/**
 * The appearance [root] paints ([PlezyRoot]): the running app's, else the one it will start in
 * ([RootSession.startupAppearance]); null before that is known.
 */
@Composable
fun shownAppearance(root: RootSession): Appearance? {
    val app = (root.screen.collectAsState().value as? RootScreen.Main)?.app
    val startupAppearance by root.startupAppearance.collectAsState()
    return app?.let { key(it) { it.appearance.collectAsState().value } } ?: startupAppearance
}

/**
 * Plebz: the start intro once the stored appearance is read (the intro picked and the ground it hands over to), or
 * after [APPEARANCE_WAIT] without it, short then; black until either. The film ([PlebzIntroFilmPlayer]) or
 * the short intro ([PlebzIntro], also where the film can't play or motion is unwanted), or none ([StartIntroStyle]).
 * Always silent (the user's call 2026-12-22). [christmas]: the film wears its Christmas dress, as long as the home screen's
 * Christmas row stands.
 */
@Composable
internal fun StartIntro(
    appearance: Appearance?,
    ready: Boolean,
    skipped: Boolean,
    status: String?,
    platform: PlezyPlatform,
    onSkip: () -> Unit,
    onDone: () -> Unit,
    onSettled: () -> Unit,
    christmas: Boolean = remember { PlebzSeason.on(localToday()) == PlebzSeason.CHRISTMAS },
) {
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(APPEARANCE_WAIT)
        waited = true
    }
    // The whole window, under the system bars too: no strips of the app's ground above and below.
    val whole = Modifier.fillMaxSize().beyond(WindowInsets.appArea)
    if (appearance == null && !waited) {
        Box(whole.background(Color.Black))
        return
    }
    val style = remember { appearance?.startIntro ?: StartIntroStyle.SHORT }
    var film by remember { mutableStateOf(style == StartIntroStyle.FILM && platform.playsStartFilm && !platform.reducedMotion) }
    if (style == StartIntroStyle.OFF) {
        LaunchedEffect(Unit) {
            onSettled()
            onDone()
        }
        Box(whole.background(Color.Black))
        return
    }
    val skips = whole.pointerInput(Unit) { detectTapGestures { onSkip() } }
    if (film) {
        PlebzIntroFilmPlayer(
            platform = platform,
            ready = ready,
            skipped = skipped,
            christmas = christmas,
            status = status,
            onDone = onDone,
            onSettled = onSettled,
            onFailed = { film = false },
            modifier = skips,
        )
        return
    }
    PlebzIntro(
        ready = ready,
        skipped = skipped,
        room = MaterialTheme.colorScheme.background,
        reducedMotion = platform.reducedMotion,
        status = status,
        onDone = onDone,
        onSettled = onSettled,
        modifier = skips,
    )
}

private val APPEARANCE_WAIT = 1200.milliseconds

private val LoaderSize = 56.dp

/**
 * The splash, while the app starts: the loader in the middle of the screen and, under it, [status], the step the
 * start is on (`StartupUiState.status`: null until the start has taken half a second). The loader stays where it is
 * when the line comes. In the theme of the caller: the app's frame, or the desktop window's before the frame; on the
 * theme's background, or none while [transparent] (the platform's launch screen shows under it).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StartingScreen(status: String?, transparent: Boolean = false) {
    val background = if (transparent) Color.Transparent else MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize().background(background), contentAlignment = Alignment.Center) {
        PlebzLoader(Modifier.size(LoaderSize))
        if (status != null) {
            // The lower half of the screen, the line at its top just under the loader.
            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.weight(1f).fillMaxWidth().padding(start = 32.dp, top = LoaderSize / 2 + 20.dp, end = 32.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Text(
                        status,
                        Modifier.layoutProbe("startup.status"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}
