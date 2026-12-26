package com.edde746.plezy.ui.trackers

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.format.clockTime
import com.edde746.plezy.presentation.settings.SettingToggleRow
import com.edde746.plezy.strings.T
import com.edde746.plezy.trackerprogress.TrackerSyncStatus
import com.edde746.plezy.ui.components.GroupRow
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.settings.SettingToggleItem
import com.edde746.plezy.ui.settings.SettingsItem
import com.edde746.plezy.ui.settings.settingsGroup
import dev.edde746.focus.FocusMemory
import dev.edde746.focus.rememberFocus

/**
 * Plebz: Simkl's own-progress group (Plebz 2.x's tracker-led profiles): the switch, and while it is on, how the last
 * sync went and Sync now; [paused] while Simkl has to be reconnected first. The note under it says what the shared server account still does.
 *
 * Harness names: `tracker.ownProgress`, `tracker.syncStatus`, `tracker.syncNow`.
 */
internal fun LazyListScope.plebzSimklProgressGroup(
    app: AppSession,
    on: Boolean,
    status: TrackerSyncStatus,
    use24HourClock: Boolean,
    memory: FocusMemory,
    paused: Boolean = false,
    onSyncNow: () -> Unit,
) {
    settingsGroup(
        "plebzSimkl",
        null,
        listOf(
            SettingsItem("ownProgress") { shape ->
                SettingToggleItem(
                    SettingToggleRow("ownProgress", T.plebzSimkl.ownProgress, T.plebzSimkl.ownProgressDescription, on),
                    { app.setPlebzSimklLed(it) },
                    shape,
                    Modifier.rememberFocus(memory, "ownProgress").layoutProbe("tracker.ownProgress"),
                )
            },
            if (!on) null else SettingsItem("syncStatus") { shape ->
                GroupRow(
                    T.plebzSimkl.syncStatusTitle,
                    null,
                    Modifier.layoutProbe("tracker.syncStatus"),
                    shape,
                    if (paused) T.plebzSimkl.syncStatusPaused else plebzSimklStatusText(status, use24HourClock),
                    icon = PlezyIcons.Sync,
                )
            },
            if (!on || paused) null else SettingsItem("syncNow") { shape ->
                GroupRow(
                    T.plebzSimkl.syncNow,
                    { if (!status.syncing) onSyncNow() },
                    Modifier.rememberFocus(memory, "syncNow").layoutProbe("tracker.syncNow"),
                    shape,
                    T.plebzSimkl.syncNowDescription,
                    icon = PlezyIcons.Refresh,
                )
            },
        ),
        footer = T.plebzSimkl.ownProgressNote,
    )
}

/** How the last sync with Simkl went, in Plebz 2.x's words. */
internal fun plebzSimklStatusText(status: TrackerSyncStatus, use24HourClock: Boolean): String {
    val last = status.lastSyncAtMs
    return when {
        status.syncing -> T.plebzSimkl.syncStatusRunning
        status.failed -> T.plebzSimkl.syncStatusFailed
        last == null -> T.plebzSimkl.syncStatusNever
        else -> T.plebzSimkl.syncStatusOk(
            time = clockTime(last / 1000, use24HourClock),
            shows = status.shows.toString(),
            movies = status.movies.toString(),
        )
    }
}
