package com.edde746.plezy.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.ui.app.LocalPlezyPlatform
import com.edde746.plezy.ui.components.SystemBackHandler
import com.edde746.plezy.ui.components.use24HourClock

/**
 * The player route of [app]: its current playback's store ([AppSession.player]), rendered over the platform's video
 * surface. Each playback gets a player of its own: nothing of the last one's (its state, its callbacks, focus, the open
 * menu) carries over, not even for a frame.
 */
@Composable
fun PlayerRoute(app: AppSession) {
    val platform = LocalPlezyPlatform.current
    // Null for the frames the route animates out after its playback ended.
    val playback by app.player.collectAsState()
    val active = playback ?: return
    val stack by app.navigator.backStack.collectAsState()
    val castingFrom = app.castReceiver.state.collectAsState().value.castingFrom
    key(active) {
        // Plebz: a preview growing to full screen gets its controls once the picture has arrived; built during the glide,
        // they froze the box for its whole length. Meanwhile a stand-in holds focus and takes Back.
        val slot = LocalVideoPlaneSlot.current
        var ready by remember { mutableStateOf(!active.onPlane || slot == null) }
        if (!ready) {
            LaunchedEffect(Unit) {
                withTimeoutOrNull(GLIDE_START_WAIT_MS) { snapshotFlow { slot?.gliding == true }.first { it } }
                snapshotFlow { slot?.gliding == true }.first { !it }
                ready = true
            }
            val hold = remember { FocusRequester() }
            Box(Modifier.fillMaxSize().focusRequester(hold).focusable().onPreviewKeyEvent { it.key != Key.Back })
            LaunchedEffect(Unit) { hold.requestFocus() }
            SystemBackHandler(enabled = stack.lastOrNull() == Route.Player) { app.navigator.back() }
        } else {
            val store = active.store
            val state by store.state.collectAsState()
            val exiting by active.exiting.collectAsState()
            PlayerScreen(
                state = state,
                timeline = store.timeline,
                config = active.config,
                onCommand = store::dispatch,
                onInput = store::onInput,
                onTimelineFocusChanged = store::onTimelineFocusChanged,
                onControlsHeightChanged = store::onControlsHeightChanged,
                backEnabled = stack.lastOrNull() == Route.Player,
                pictureInPicture = platform.inPictureInPicture,
                onPictureInPictureFailed = store::onPictureInPictureFailed,
                pictureInPictureHost = platform.pictureInPicture,
                playbackInfo = store.playbackInfo.sections,
                onPlaybackInfoFrame = store.playbackInfo::onFrame,
                castingFrom = castingFrom,
            ) {
                // Plebz: a playback the guide's preview started draws on the app's video plane, under this screen.
                if (!active.onPlane && !exiting) platform.VideoSurface(active.engine, Modifier.fillMaxSize())
            }
            // On its way out the player is black whole: no video, no controls, until the display is back in its own mode.
            if (exiting) Box(Modifier.fillMaxSize().background(Color.Black))
            // A picture-in-picture window shows the whole picture; the fit and zoom come back with the player.
            LaunchedEffect(platform.inPictureInPicture) { store.onPictureInPictureChanged(platform.inPictureInPicture) }
            // Out of sight (a minimized window) the display may sleep.
            LaunchedEffect(platform.windowVisible) { store.onVisibleChanged(platform.windowVisible) }
            // An assistive technology walking the controls one at a time: they stay up.
            LaunchedEffect(platform.assistiveTechnology) { store.onAssistiveTechnologyChanged(platform.assistiveTechnology) }
            // The user's time to act on controls that hide by themselves: they stay at least that long.
            LaunchedEffect(platform.controlsTimeout) { store.onControlsTimeoutChanged(platform.controlsTimeout) }
            // Plebz: a film as large as the window needs no upscaler.
            val window = LocalWindowInfo.current.containerSize
            val small = platform.inPictureInPicture
            LaunchedEffect(store, window, small) { if (!small) store.onWindowSize(window.width, window.height) }
            // The end time and a live window's clock times on the platform's 12/24-hour clock.
            val clock24 = use24HourClock()
            LaunchedEffect(clock24) { store.setUse24HourClock(clock24) }
        }
    }
}

/**
 * Plebz: whether the player closed over the guide ([overGuide] no longer) is still to stay composed, unseen: until its
 * picture has glided back into the preview box. Taken down as the glide began, it held up the box's first three frames
 * for 45 to 90 ms each (measured 2026-12-23). A playback that ended with the player ([onPlane] false) lets it go at once.
 */
@Composable
internal fun playerOverGuide(overGuide: Boolean, onPlane: Boolean, slot: VideoPlaneSlot): PlayerOverGuide {
    val openings = remember(slot) { IntArray(1) }
    val opening = remember(slot, overGuide) { if (overGuide) ++openings[0] else openings[0] }
    var stays by remember(slot) { mutableStateOf(false) }
    LaunchedEffect(slot, overGuide) {
        if (overGuide) {
            stays = true
        } else if (stays) {
            withTimeoutOrNull(GLIDE_START_WAIT_MS) { snapshotFlow { slot.gliding }.first { it } }
            snapshotFlow { slot.gliding }.first { !it }
            stays = false
        }
    }
    return PlayerOverGuide(leaves = stays && !overGuide && onPlane, opening = opening)
}

/**
 * Plebz: [leaves]: closed, but still composed. [opening] counts the openings and stays the same while it leaves: opened
 * again by an OK in mid-glide, the player must be a new one. The leaving one had handed the keys to the guide and never
 * took them back, so the next Back moved the guide's cursor under it (2026-12-23).
 */
internal data class PlayerOverGuide(val leaves: Boolean, val opening: Int)

/** Plebz: how long a promoted preview's player waits for the picture's glide to begin before it shows anyway. */
private const val GLIDE_START_WAIT_MS = 150L
