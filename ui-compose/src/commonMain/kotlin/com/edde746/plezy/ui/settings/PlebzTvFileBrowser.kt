package com.edde746.plezy.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.TvFile
import com.edde746.plezy.app.TvFileAccess
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ConfirmDialog
import com.edde746.plezy.ui.components.PlezySheet
import com.edde746.plezy.ui.components.SheetOption
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.PlezyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Plebz: what the TV's file browser is open for: saving the settings file, or opening one. */
internal sealed interface TvFileTask {
    class Save(val fileName: String, val text: String) : TvFileTask

    data object Open : TvFileTask

    /** Plebz: opens a file ending in one of [extensions] (an IPTV playlist: m3u, m3u8). */
    class OpenOf(val extensions: Set<String>) : TvFileTask
}

/**
 * Plebz: Plebz 2.x's own file browser for the settings backup on a TV whose system picker a remote can't work
 * ([TvFileAccess]): a sheet of the storage's volumes, then a folder's folders (and, to open, its `.json` files), the
 * folder's path above them. OK goes into a folder; Back climbs to the folder above, from a volume back to the volumes,
 * from there it closes. Saving, "Save here" heads each folder and writes [TvFileTask.Save.text] there ([onSaved]: the
 * file, or null when it couldn't be written); opening, a file's text goes to [onOpened] (null when it can't be read).
 * A save starts in [TvFileAccess.startFolder] (a stick's Download folder first). Harness names `settings.tvFiles.sheet`,
 * `settings.tvFiles.here`, `settings.tvFiles.entry.<name>`.
 */
@Composable
internal fun PlebzTvFileBrowser(
    task: TvFileTask,
    files: TvFileAccess,
    onSaved: (TvFile?) -> Unit,
    onOpened: (String?) -> Unit,
    onDismiss: () -> Unit,
    // Without access to all files: only the folders the app may use anyway ([TvFileAccess.openRoots]).
    ownFolders: Boolean = false,
) {
    val roots = remember(files, ownFolders) { if (ownFolders) files.openRoots() else files.roots() }
    var folder by remember { mutableStateOf(if (ownFolders) roots.singleOrNull() else files.startFolder()) }
    var entries by remember { mutableStateOf<List<TvFile>?>(null) }
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    val saving = task is TvFileTask.Save
    LaunchedEffect(folder) {
        entries = null
        val shown = folder?.let { files.list(it) } ?: roots
        // Plebz: a playlist's own endings where the task names them.
        val endings = (task as? TvFileTask.OpenOf)?.extensions?.map { ".$it" } ?: listOf(".json")
        entries = shown.filter { it.folder || (!saving && endings.any { ending -> it.name.endsWith(ending, ignoreCase = true) }) }
    }
    LaunchedEffect(entries) {
        if (entries != null) runCatching { first.requestFocus() }
    }
    // Back: to the folder above, from a volume's top to the volumes, from there out.
    val climb = {
        val at = folder
        if (at == null) onDismiss() else folder = parentOf(at, roots)
    }
    PlezySheet(
        onDismiss = onDismiss,
        title = if (saving) T.plebzBackup.chooseFolder else T.plebzBackup.chooseFile,
        probe = "settings.tvFiles.sheet",
        onBack = climb,
    ) {
        Text(
            folder?.path ?: T.plebzBackup.storage,
            Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            color = PlezyColors.TextMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val shown = entries
        LazyColumn(
            Modifier.weight(1f, fill = false),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val here = folder
            if (saving && here != null) {
                item(key = "here") {
                    SheetOption(
                        T.plebzBackup.saveHere,
                        onClick = {
                            val save = task as TvFileTask.Save
                            scope.launch { onSaved(files.write(here, save.fileName, save.text)) }
                        },
                        icon = PlezyIcons.Check,
                        choice = false,
                        modifier = Modifier.focusRequester(first).layoutProbe("settings.tvFiles.here"),
                    )
                }
            }
            if (shown != null) {
                if (shown.isEmpty() && !saving) {
                    item(key = "empty") { Text(T.plebzBackup.noBackups, Modifier.padding(8.dp), color = PlezyColors.TextMuted) }
                }
                items(shown, key = { it.path }) { entry ->
                    val isFirst = !(saving && here != null) && entry == shown.first()
                    SheetOption(
                        entry.name,
                        onClick = {
                            if (entry.folder) {
                                folder = entry
                            } else {
                                scope.launch { onOpened(files.read(entry)) }
                            }
                        },
                        icon = if (entry.folder) PlezyIcons.Folder else PlezyIcons.Description,
                        choice = false,
                        modifier = Modifier
                            .then(if (isFirst) Modifier.focusRequester(first) else Modifier)
                            .layoutProbe("settings.tvFiles.entry.${entry.name}"),
                    )
                }
            }
        }
    }
}

/** The folder above [folder], within its volume; null at a volume's top (the volumes are above it). */
internal fun parentOf(folder: TvFile, roots: List<TvFile>): TvFile? {
    if (roots.any { it.path == folder.path }) return null
    val parent = folder.parentPath() ?: return null
    if (roots.none { parent == it.path || parent.startsWith(it.path.trimEnd('/') + "/") }) return null
    return TvFile(parent, parent.substringAfterLast('/'), folder = true)
}

/**
 * Plebz: the TV backup's way to [PlebzTvFileBrowser]: with access to the storage straight there; without, a question
 * that opens the system's page granting it once, and the browser as soon as it is granted (checked while the question
 * waits). Back without the access, or on a box without that page (it names the command that grants it from a computer),
 * the question offers to go on without: the browser then shows only the folders the app may use anyway
 * ([TvFileAccess.openRoots]), so a backup is possible on every box.
 */
@Composable
internal fun PlebzTvFiles(
    task: TvFileTask,
    files: TvFileAccess,
    onSaved: (TvFile?) -> Unit,
    onOpened: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var granted by remember(files) { mutableStateOf(files.hasAccess()) }
    var asked by remember { mutableStateOf(false) }
    var noPage by remember { mutableStateOf(false) }
    var without by remember { mutableStateOf(false) }
    if (granted || without) {
        PlebzTvFileBrowser(task, files, onSaved, onOpened, onDismiss, ownFolders = !granted)
        return
    }
    val hasOwn = remember(files) { files.openRoots().isNotEmpty() }
    LaunchedEffect(files) {
        while (!files.hasAccess()) delay(ACCESS_POLL_MS)
        granted = true
    }
    ConfirmDialog(
        T.plebzBackup.accessTitle,
        listOfNotNull(
            when {
                noPage -> "${T.plebzBackup.accessNoPage}\n${files.accessCommand}"
                asked -> null
                else -> T.plebzBackup.accessMessage
            },
            T.plebzBackup.accessWithoutMessage.takeIf { asked && hasOwn },
        ).ifEmpty { listOf(T.plebzBackup.accessMessage) }.joinToString("\n\n"),
        when {
            asked && hasOwn -> T.plebzBackup.accessWithout
            noPage -> T.common.ok
            else -> T.plebzBackup.accessAllow
        },
        onConfirm = {
            when {
                asked && hasOwn -> without = true
                noPage -> onDismiss()
                else -> {
                    noPage = !files.requestAccess()
                    asked = true
                }
            }
        },
        onCancel = onDismiss,
        probe = "settings.tvFiles.access",
        destructive = false,
    )
}

private const val ACCESS_POLL_MS = 500L
