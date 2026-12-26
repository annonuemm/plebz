package com.edde746.plezy.ui.settings

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.presentation.settings.SettingsPageId
import com.edde746.plezy.presentation.settings.SettingsPageStore
import com.edde746.plezy.ui.components.LocalPaneRoot
import com.edde746.plezy.ui.components.SystemBackHandler
import com.edde746.plezy.ui.navigation.LocalPlebzPlaces
import com.edde746.plezy.ui.probe.layoutProbe
import dev.edde746.focus.focusGate
import kotlinx.coroutines.delay

/**
 * Plebz: the settings on a TV as Plebz 2.x has them (its `PlebzSettingsShell`): the topics' column
 * ([com.edde746.plezy.presentation.settings.PlebzSettingsHub]) [listWidth] wide at the start, the page of the topic on
 * show beside it. Resting on a topic shows its page ([PlebzTopicPreview]) while the cursor stays in the column, the
 * page taking no focus; Right or OK goes into the page, Left off its start edge or Back on it ([paneRoot]: the topic's
 * own page, not one it opened) comes back to the topic. Left or Back off the column goes on to the app's navigation. What a
 * page opens (a sub-page, a source to edit) opens beside the column too, Back closing it first. Harness names:
 * `settings.column`, `settings.pane`.
 */
@Composable
internal fun PlebzTvSplit(app: AppSession, route: Route, listWidth: Dp, paneRoot: Boolean, content: @Composable () -> Unit) {
    val selection = hubSelection(app)
    if (selection == null) {
        // The settings are leaving: drawn as they were, the page alone.
        content()
        return
    }
    // The hub alone shows the first topic's page: picked anew in the navigation, the column starts there too.
    if (route == Route.Settings) remember(selection) { selection.startAnew() }
    // A topic's own screen opened from elsewhere (the hint to connect Simkl again): the column stands on its topic.
    if (paneRoot && route != Route.Settings) remember(selection) { plebzTopicOf(route)?.let(selection::standOn) }
    // A page opened from the first topic's page closed again: the cursor goes back into that page.
    val backInPane = remember { selection.inPane }
    val places = LocalPlebzPlaces.current
    val column = remember { FocusRequester() }
    val pane = remember { FocusRequester() }

    val paneFocus = remember { PaneFocus() }
    // Right or OK on a topic: into its page as it comes, once it has rows to take the cursor and keeps them (a page
    // still loading swaps its spinner for its rows, which drops the cursor).
    val columnFocus = remember { PaneFocus() }
    val shownRoute = remember { arrayOfNulls<Route>(1) }
    LaunchedEffect(route, selection.enterRequest) {
        if (shownRoute[0] != route) {
            shownRoute[0] = route
            val picked = selection.awaitingPage
            selection.awaitingPage = false
            if (picked && !selection.enterPending && !selection.inPane) {
                // A topic with a screen of its own (IPTV, services) draws the column anew: the cursor stays on it.
                repeat(ENTER_FRAMES) {
                    withFrameNanos {}
                    if (columnFocus.held || selection.inPane) return@LaunchedEffect
                    val topic = selection.focusTopic
                    if (topic != null) topic() else runCatching { column.requestFocus() }
                }
                return@LaunchedEffect
            }
        }
        // A topic just picked: its page is on its way, the cursor waits for it rather than going into the one leaving.
        if (!selection.enterPending || selection.awaitingPage) return@LaunchedEffect
        selection.enterPending = false
        selection.inPane = true
        var held = 0
        repeat(ENTER_FRAMES) {
            withFrameNanos {}
            if (!selection.inPane) return@LaunchedEffect
            if (paneFocus.held) {
                if (++held >= HELD_FRAMES) return@LaunchedEffect
            } else {
                held = 0
                runCatching { pane.requestFocus() }
            }
        }
    }
    val sliders = remember { PlebzPaneSliders() }
    val focusManager = LocalFocusManager.current
    // The cursor fell into the column without the user sending it (the page's focused control went: Android hands the
    // focus to the window's first control, a topic). Counted, so the page takes it back.
    var fallen by remember { mutableIntStateOf(0) }
    LaunchedEffect(fallen) {
        if (fallen == 0) return@LaunchedEffect
        // The page's own hand-over (the next step's control) first; the pane's first control only if none came.
        repeat(FALLEN_FRAMES) { withFrameNanos {} }
        if (columnFocus.held && selection.inPane) runCatching { pane.requestFocus() }
        // The topic it fell on keeps no plate (its row may mark itself after the column's own callback).
        if (selection.inPane) selection.focusedRow = selection.id
    }
    val backToTopic: () -> Unit = {
        selection.leaving = true
        selection.inPane = false
        val topic = selection.focusTopic
        if (topic != null) topic() else column.requestFocus()
        selection.leaving = false
    }
    SystemBackHandler(enabled = selection.inPane && paneRoot, onBack = backToTopic)
    // Back in the column: on to the navigation, the topic staying on show, not the topic off the stack (at the hub alone
    // the navigation's own handler does it).
    SystemBackHandler(enabled = !selection.inPane && paneRoot && route != Route.Settings && places != null) {
        places?.openNavigation?.invoke()
    }

    Row(Modifier.fillMaxSize()) {
        Box(
            Modifier.width(listWidth).fillMaxHeight()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || event.key != Key.DirectionRight) return@onPreviewKeyEvent false
                    val row = selection.focusedRow
                    if (row == null || row == selection.id) {
                        selection.enter()
                    } else {
                        // Its page not shown yet: shown now, the cursor following it there as it comes.
                        selection.enterPending = true
                        selection.showTopic?.invoke(row)
                    }
                    true
                }
                .onFocusChanged {
                    columnFocus.held = it.hasFocus
                    if (!it.hasFocus) return@onFocusChanged
                    // Plebz: the page in use keeps its place when the cursor only fell here (see fallen); a topic's
                    // page took its place before, and the page's own hand-over was shut out by the pane's gate.
                    if (selection.inPane && !selection.leaving && paneFocus.last) {
                        // The topic it fell on is not marked: the plate stays on the topic on show.
                        selection.focusedRow = selection.id
                        selection.heldBy = null
                        fallen++
                    } else {
                        paneFocus.last = false
                        selection.inPane = false
                    }
                }
                .focusRequester(column)
                // Back from the navigation: to the topic on show, which its restore missed (the column's first took it).
                // Not while a column drawn anew hands the cursor to the row it rested on (keepCursor), which may be past
                // the topic whose page just came: it would jump back to that one; nor for a focus already sent there.
                .focusProperties {
                    onEnter = {
                        if (!selection.inPane && !selection.leaving && !selection.keepCursor && !selection.sending) selection.focusTopic?.invoke()
                    }
                }
                .focusRestorer()
                .focusGroup()
                .layoutProbe("settings.column", reportsFocus = false),
        ) {
            RowsPage(app, Route.Settings, SettingsPageId.HUB, null, beside = true, restore = !selection.inPane)
        }
        Box(
            Modifier.weight(1f).fillMaxHeight()
                .onPreviewKeyEvent { event ->
                    // Left walks left in the page first (a row's own buttons); off its start edge it comes back to the
                    // topic, not to whichever topic stands level with the row.
                    if (event.type != KeyEventType.KeyDown || event.key != Key.DirectionLeft || !selection.inPane) return@onPreviewKeyEvent false
                    // A slider takes Left for itself, or a remote could only ever raise it; Back and Up or Down leave it.
                    if (sliders.held) return@onPreviewKeyEvent false
                    selection.leaving = true
                    val moved = try {
                        focusManager.moveFocus(FocusDirection.Left)
                    } finally {
                        selection.leaving = false
                    }
                    if (!moved || !selection.inPane) backToTopic()
                    true
                }
                .onFocusChanged {
                    paneFocus.held = it.hasFocus
                    if (it.hasFocus) {
                        paneFocus.last = true
                        selection.inPane = true
                        selection.keepCursor = false
                    }
                }
                .focusGate { selection.inPane }
                .focusRequester(pane)
                .focusRestorer()
                .focusGroup()
                .layoutProbe("settings.pane", reportsFocus = false),
        ) {
            CompositionLocalProvider(LocalPaneRoot provides paneRoot, LocalPlebzPaneSliders provides sliders) {
                if (route == Route.Settings) DefaultPane(app, restore = backInPane) else content()
            }
        }
    }
}

/**
 * Plebz: shows the page of the topic the cursor rests on in the TV's column, [PREVIEW_MILLIS] after it came there (so
 * walking past a heavy page does not build it on the way), through the hub's [store] as OK would, the cursor staying
 * in the column. On the reduced effects tier (a box) it waits [REDUCED_PREVIEW_MILLIS]: building a page there takes
 * some 0.15 s, which a cursor walking the topics at an ordinary pace met on every step (box, 2026-12-19).
 */
@Composable
internal fun PlebzTopicPreview(selection: HubSelection, store: SettingsPageStore) {
    val rest = if (com.edde746.plezy.ui.image.reducedEffects) REDUCED_PREVIEW_MILLIS else PREVIEW_MILLIS
    LaunchedEffect(selection.focusedRow) {
        val row = selection.focusedRow ?: return@LaunchedEffect
        if (row == selection.id || selection.inPane) return@LaunchedEffect
        delay(rest)
        // The column is drawn anew with the page: its row keeps the cursor without a frame between.
        selection.keepCursor = selection.heldBy != null && !selection.inPane
        selection.awaitingPage = true
        selection.id = row
        store.activate(row)
    }
}

/** Plebz 2.x's rest on a topic before its page shows. */
private const val PREVIEW_MILLIS = 120L

/** The rest on a topic before its page shows on the reduced effects tier ([PlebzTopicPreview]). */
internal const val REDUCED_PREVIEW_MILLIS = 350L

/** Whether the page beside the column, or the column, holds the cursor. */
private class PaneFocus {
    var held = false

    /** Plebz: the pane held the cursor last (the column's [held] since it gave it up only by falling there). */
    var last = false
}

/** The frames the cursor waits for a page's rows to go into it, and the frames it must stay there. */
private const val ENTER_FRAMES = 150
private const val HELD_FRAMES = 30

/** The frames a page has to hand the cursor on itself before the column gives it back to the pane's first control. */
private const val FALLEN_FRAMES = 3

/** Plebz: whether the cursor rests on a slider of the settings page, which then takes Left for itself. */
internal class PlebzPaneSliders {
    private var holder: Any? = null
    val held: Boolean get() = holder != null

    fun report(slider: Any, focused: Boolean) {
        if (focused) holder = slider else if (holder === slider) holder = null
    }
}

internal val LocalPlebzPaneSliders = androidx.compose.runtime.staticCompositionLocalOf<PlebzPaneSliders?> { null }
