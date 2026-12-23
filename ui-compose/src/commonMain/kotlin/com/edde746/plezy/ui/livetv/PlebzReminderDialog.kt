package com.edde746.plezy.ui.livetv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.format.clockTime
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.ModalOverlay
import com.edde746.plezy.ui.components.OverlayActions
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.components.use24HourClock
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.PlezyColors

/**
 * Plebz: a programme reminder come due ([com.edde746.plezy.livetv.reminders.ProgramReminderHost]), over whatever is on
 * screen, the player included (Plebz 2.x's reminder dialog): "Starting soon" or "On now", the programme, its channel
 * and start; Switch over (focused) tunes it, Close (and Back) lets it go.
 */
@Composable
fun PlebzReminderDialog(app: AppSession) {
    val reminder by app.reminderHost.shown.collectAsState()
    val shown = reminder ?: return
    val clock24 = use24HourClock()
    key(shown.key) {
        val tune = remember { FocusRequester() }
        ModalOverlay(
            title = if (app.reminderHost.started(shown)) T.plebzLiveTv.reminderRunning else T.plebzLiveTv.reminderSoon,
            onDismiss = app.reminderHost::dismiss,
            modifier = Modifier.layoutProbe("reminder", reportsFocus = false),
            initialFocus = tune,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(shown.title, style = MaterialTheme.typography.titleLarge)
                Text(
                    listOf(shown.channelTitle, clockTime(shown.beginsAt, clock24)).filter(String::isNotBlank).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = PlezyColors.TextMuted,
                )
            }
            OverlayActions(primary = tune) {
                PlezyButton(T.common.close, app.reminderHost::dismiss, Modifier.layoutProbe("reminder.close"), style = ButtonStyle.TEXT)
                PlezyButton(
                    T.plebzLiveTv.reminderTune,
                    { app.tuneReminder(shown) },
                    Modifier.focusRequester(tune).layoutProbe("reminder.tune"),
                    style = ButtonStyle.PRIMARY,
                )
            }
        }
    }
}
