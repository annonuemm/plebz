package com.edde746.plezy.ui.settings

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
import com.edde746.plezy.presentation.settings.PlebzBackupAsk
import com.edde746.plezy.presentation.settings.PlebzBackupEvent
import com.edde746.plezy.presentation.settings.PlebzFullBackupStore
import com.edde746.plezy.presentation.settings.SettingsEvent
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.app.LocalPlezyPlatform
import com.edde746.plezy.ui.app.SaveResult
import com.edde746.plezy.ui.components.BusyOverlay
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.ModalOverlay
import com.edde746.plezy.ui.components.OverlayActions
import com.edde746.plezy.ui.components.PasswordField
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.focus.rememberKeyboardOnSelect
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.PlezyColors
import dev.edde746.focus.inViewAboveKeyboard
import dev.edde746.focus.remoteLeavesField

/**
 * Plebz: the full backup's dialogs over Settings ([PlebzFullBackupStore]): the password (twice to create one, once to
 * restore one), a busy overlay while the key is stretched, then the file saved through the system's dialog or, on a
 * TV, its own file browser. Its messages go to [toasts]. Harness names `backup.*`.
 */
@Composable
internal fun PlebzFullBackupDialogs(store: PlebzFullBackupStore, toasts: SettingsToasts) {
    val platform = LocalPlezyPlatform.current
    var saving by remember { mutableStateOf<TvFileTask.Save?>(null) }
    LaunchedEffect(store, platform) {
        store.events.collect { event ->
            when (event) {
                is PlebzBackupEvent.Message -> toasts.show(SettingsEvent.Message(event.text, event.error))
                is PlebzBackupEvent.Save -> when {
                    platform.hasFileDialogs -> platform.saveFile(event.fileName, event.bytes.decodeToString()) { result ->
                        store.saved(result == SaveResult.SAVED, if (result == SaveResult.FAILED) T.settings.saveFailed else null)
                    }
                    platform.tvFiles != null -> saving = TvFileTask.Save(event.fileName, event.bytes.decodeToString())
                    else -> store.saved(false, T.settings.saveFailed)
                }
            }
        }
    }
    val tvFiles = platform.tvFiles
    val task = saving
    if (task != null && tvFiles != null) {
        PlebzTvFiles(
            task,
            tvFiles,
            onSaved = { file ->
                saving = null
                store.saved(file != null, if (file == null) T.settings.saveFailed else null)
            },
            onOpened = {},
            onDismiss = { saving = null },
        )
    }
    val state by store.state.collectAsState()
    val busy = state.busy
    val asking = state.asking
    if (busy != null) {
        BusyOverlay(busy, onCancel = null, probe = "backup.busy")
    } else if (asking != null) {
        BackupPasswordDialog(asking, state.error, onSubmit = store::submit, onCancel = store::cancel)
    }
}

@Composable
private fun BackupPasswordDialog(asking: PlebzBackupAsk, error: String?, onSubmit: (String, String) -> Unit, onCancel: () -> Unit) {
    val creating = asking == PlebzBackupAsk.CREATE
    val password = remember(asking) { TextFieldState() }
    val repeat = remember(asking) { TextFieldState() }
    val keyboard = rememberKeyboardOnSelect()
    val repeatKeyboard = rememberKeyboardOnSelect()
    val field = remember { FocusRequester() }
    val submit = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val send = { onSubmit(password.text.toString(), if (creating) repeat.text.toString() else password.text.toString()) }
    // Down leaves a single-line field for the next one or the buttons (D-pad, arrows), as in the app's one-field forms.
    val downLeaves = Modifier.onPreviewKeyEvent { event ->
        event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && focusManager.moveFocus(FocusDirection.Down)
    }
    ModalOverlay(
        if (creating) T.plebzBackup.passwordTitle else T.plebzBackup.restoreTitle,
        onCancel,
        modifier = Modifier.layoutProbe("backup.password", reportsFocus = false),
        initialFocus = field,
        maxWidth = 480.dp,
    ) {
        if (creating) Text(T.plebzBackup.passwordMessage, color = PlezyColors.TextMuted)
        PasswordField(
            state = password,
            label = if (creating) T.plebzBackup.password else T.plebzBackup.restorePrompt,
            modifier = Modifier
                .focusRequester(field)
                .then(keyboard.modifier)
                .then(downLeaves)
                .remoteLeavesField(password, keyboard)
                .inViewAboveKeyboard()
                .layoutProbe("backup.password.field"),
            readOnly = keyboard.readOnly,
            error = if (creating) null else error,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (creating) ImeAction.Next else ImeAction.Done),
            onKeyboardAction = { if (creating) focusManager.moveFocus(FocusDirection.Down) else send() },
        )
        if (creating) {
            PasswordField(
                state = repeat,
                label = T.plebzBackup.repeat,
                modifier = Modifier
                    .then(repeatKeyboard.modifier)
                    .then(downLeaves)
                    .remoteLeavesField(repeat, repeatKeyboard)
                    .inViewAboveKeyboard()
                    .layoutProbe("backup.password.repeat"),
                readOnly = repeatKeyboard.readOnly,
                error = error,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                onKeyboardAction = { send() },
            )
        }
        OverlayActions(primary = submit) {
            PlezyButton(T.common.cancel, onCancel, Modifier.layoutProbe("backup.cancel"), style = ButtonStyle.TEXT)
            PlezyButton(
                if (creating) T.plebzBackup.save else T.plebzBackup.restore,
                send,
                Modifier.focusRequester(submit).layoutProbe("backup.submit"),
                style = ButtonStyle.PRIMARY,
            )
        }
    }
}
