package com.edde746.plezy.ui.iptv

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.edde746.plezy.presentation.iptv.Plebz2IptvImportStore
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.app.LocalPlezyPlatform
import com.edde746.plezy.ui.components.BusyOverlay
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.ModalOverlay
import com.edde746.plezy.ui.components.OverlayActions
import com.edde746.plezy.ui.components.PasswordField
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.focus.rememberKeyboardOnSelect
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.settings.PlebzTvFiles
import com.edde746.plezy.ui.settings.SettingsToasts
import com.edde746.plezy.ui.settings.TvFileTask
import com.edde746.plezy.ui.theme.PlezyColors
import dev.edde746.focus.inViewAboveKeyboard
import dev.edde746.focus.remoteLeavesField

/**
 * Plebz: the 2.x import's file and password ([Plebz2IptvImportStore]). [pick] (from the IPTV page's row) opens the
 * system's file dialog, or the TV's own file browser where a remote can't work that; the backup's password follows in
 * a dialog, then a busy overlay while the key is stretched. Its messages go to [toasts]. Harness names `iptv.import.*`.
 */
internal class PlebzIptvImportUi(val store: Plebz2IptvImportStore) {
    var browsing by mutableStateOf(false)
}

@Composable
internal fun rememberPlebzIptvImport(store: Plebz2IptvImportStore, toasts: SettingsToasts): Pair<PlebzIptvImportUi, () -> Unit> {
    val ui = remember(store) { PlebzIptvImportUi(store) }
    val platform = LocalPlezyPlatform.current
    LaunchedEffect(store) { store.messages.collect { toasts.show(it) } }
    val pick = remember(store, platform) {
        {
            if (platform.hasFileDialogs) {
                platform.openFile(opened = { _, text -> store.opened(text.encodeToByteArray()) }, failed = { store.opened(null) })
            } else if (platform.tvFiles != null) {
                ui.browsing = true
            } else {
                store.opened(null)
            }
        }
    }
    return ui to pick
}

@Composable
internal fun PlebzIptvImportDialogs(ui: PlebzIptvImportUi) {
    val store = ui.store
    val tvFiles = LocalPlezyPlatform.current.tvFiles
    if (ui.browsing && tvFiles != null) {
        PlebzTvFiles(
            TvFileTask.Open,
            tvFiles,
            onSaved = {},
            onOpened = { text ->
                ui.browsing = false
                store.opened(text?.encodeToByteArray())
            },
            onDismiss = { ui.browsing = false },
        )
    }
    val state by store.state.collectAsState()
    if (state.busy) {
        BusyOverlay(T.plebzIptv.importFrom2, onCancel = null, probe = "iptv.import.busy")
    } else if (state.asking) {
        PasswordDialog(state.error, onSubmit = store::submit, onCancel = store::cancel)
    }
}

@Composable
private fun PasswordDialog(error: String?, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    val password = remember { TextFieldState() }
    val keyboard = rememberKeyboardOnSelect()
    val field = remember { FocusRequester() }
    val submit = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    ModalOverlay(T.plebzIptv.importFrom2, onCancel, modifier = Modifier.layoutProbe("iptv.import", reportsFocus = false), initialFocus = field, maxWidth = 480.dp) {
        Text(T.plebzIptv.importFrom2Description, color = PlezyColors.TextMuted)
        PasswordField(
            state = password,
            label = T.plebzIptv.importPassword,
            modifier = Modifier
                .focusRequester(field)
                .then(keyboard.modifier)
                // Down leaves the single-line field for the buttons (D-pad, arrows), as in the app's one-field forms.
                .onPreviewKeyEvent { event ->
                    event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && focusManager.moveFocus(FocusDirection.Down)
                }
                .remoteLeavesField(password, keyboard)
                .inViewAboveKeyboard()
                .layoutProbe("iptv.import.password"),
            readOnly = keyboard.readOnly,
            error = error,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            onKeyboardAction = { onSubmit(password.text.toString()) },
        )
        OverlayActions(primary = submit) {
            PlezyButton(T.common.cancel, onCancel, Modifier.layoutProbe("iptv.import.cancel"), style = ButtonStyle.TEXT)
            PlezyButton(
                T.plebzIptv.importAction,
                { onSubmit(password.text.toString()) },
                Modifier.focusRequester(submit).layoutProbe("iptv.import.submit"),
                style = ButtonStyle.PRIMARY,
            )
        }
    }
}
