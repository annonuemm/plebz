package com.edde746.plezy.ui.updates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.AppGraph
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.log.Log
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.ModalOverlay
import com.edde746.plezy.ui.components.OverlayActions
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.PlezyColors
import com.edde746.plezy.updates.PlebzNoteLine
import com.edde746.plezy.updates.PlebzSelfUpdate
import com.edde746.plezy.updates.PlebzUpdateDevice
import com.edde746.plezy.updates.PlebzUpdateFound
import com.edde746.plezy.updates.PlebzWhatsNewEntry
import com.edde746.plezy.updates.parsePlebzWhatsNew
import com.edde746.plezy.updates.plebzNoteLines
import com.edde746.plezy.updates.plebzSelfUpdate
import dev.edde746.focus.isFocusVisible
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.max

/** Plebz: the window Plebz's own updates show, if any. */
internal sealed interface PlebzDialog {
    /** "Update verfügbar": what the release is, how big, over mobile data; Später or Aktualisieren. */
    data class Offer(val update: PlebzUpdateFound) : PlebzDialog

    /** Android wants Plebz allowed to install apps first. */
    data object Permission : PlebzDialog

    /** The download, [share] of it done (null before the size is known); Abbrechen stops it. */
    data class Downloading(val share: Float?) : PlebzDialog

    /** Android installs it, which closes Plebz: said beforehand, as nothing opens it again. */
    data object Installing : PlebzDialog

    data object Failed : PlebzDialog

    /** The profile's Simkl connection waits for a new sign-in: Später or Jetzt verbinden, either said by [answer]. */
    data class SimklReconnect(val answer: (connect: Boolean, pointer: Boolean) -> Unit) : PlebzDialog

    /** Notes: "Plebz wurde aktualisiert" with [lead], or Settings' "Was ist neu". */
    data class Notes(val title: String, val lead: String?, val entries: List<PlebzWhatsNewEntry>) : PlebzDialog
}

/**
 * Plebz: Plebz's own updates on screen (Plebz 2.x's `plebz_updates.dart`): at start "Plebz wurde aktualisiert" once after
 * an update, then the start-up check's offer; from Settings the check by hand's offer ([offer]) and "Was ist neu"
 * ([showWhatsNew]). Accepting checks Android's permission to install, downloads with a bar Abbrechen stops, and hands the
 * file to Android's installer, which asks once more and restarts the app into the new build. One per process, held by
 * [PlatformUpdates]; [device] null where the build has no Plebz updates (tests).
 */
class PlebzUpdatePrompt(private val device: PlebzUpdateDevice?, private val whatsNewText: suspend () -> String?) {
    internal var dialog: PlebzDialog? by mutableStateOf(null)
        private set

    private var updates: PlebzSelfUpdate? = null
    private var scope: CoroutineScope? = null
    private var downloading: Job? = null

    internal fun attach(graph: AppGraph) {
        scope = graph.scope
        updates = device?.let { plebzSelfUpdate(graph, it) }
    }

    /**
     * At start, once the app shows: the notes after an update (waiting until they are closed), then the check beside
     * the hint to connect Simkl again ([simklReconnects]), one window after the other.
     */
    internal suspend fun atLaunch(app: AppSession) = coroutineScope {
        updateNotes()
        launch {
            simklReconnects(app.plebzSimklReconnectDue, app::plebzSimklReconnectAnswered)
        }
        updates?.atLaunch()?.let { found ->
            snapshotFlow { dialog }.first { it == null }
            offer(found)
        }
    }

    /**
     * Shows the hint while [due] names a profile that has to be told, once no other window is up; it goes with the
     * profile. [answered] takes the profile, whether to connect now, and whether by touch or pointer.
     */
    internal suspend fun simklReconnects(due: Flow<String?>, answered: (String, Boolean, Boolean) -> Unit) {
        due.collectLatest { profileId ->
            if (dialog is PlebzDialog.SimklReconnect) dialog = null
            if (profileId == null) return@collectLatest
            snapshotFlow { dialog }.first { it == null }
            dialog = PlebzDialog.SimklReconnect { connect, pointer ->
                dialog = null
                answered(profileId, connect, pointer)
            }
        }
    }

    private suspend fun updateNotes() {
        val updates = updates ?: return
        val notes = try {
            updates.updatedNotes(::entries)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, e) { "the notes after the update could not be read" }
            null
        }
        if (notes != null) {
            dialog = PlebzDialog.Notes(T.plebzUpdates.updatedTitle, T.plebzUpdates.updatedBody(version = updates.device.installedVersion), notes)
            snapshotFlow { dialog }.first { it == null }
        }
    }

    /** Settings' "Was ist neu": every version's notes, newest first; false when there are none to show. */
    suspend fun showWhatsNew(): Boolean {
        val entries = entries()
        if (entries.isEmpty()) return false
        dialog = PlebzDialog.Notes(T.plebzUpdates.whatsNew, null, entries)
        return true
    }

    /** Offers [update] (the check by hand's find, or the start-up check's). */
    fun offer(update: PlebzUpdateFound) {
        dialog = PlebzDialog.Offer(update)
    }

    /** The notes that ship with this build; none when the file is missing or unreadable (an extra, never an error). */
    private suspend fun entries(): List<PlebzWhatsNewEntry> = try {
        whatsNewText()?.let(::parsePlebzWhatsNew).orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.d(TAG) { "no notes to show: ${e.message}" }
        emptyList()
    }

    /** Aktualisieren: the permission first, then the download, then Android's installer. */
    internal fun accept(update: PlebzUpdateFound) {
        val device = device ?: return
        val updates = updates ?: return
        val scope = scope ?: return
        if (!device.canInstall()) {
            dialog = PlebzDialog.Permission
            return
        }
        dialog = PlebzDialog.Downloading(null)
        downloading = scope.launch {
            val job = this
            var shown = -1
            val files = try {
                updates.download(update) { share ->
                    val percent = (share * 100).toInt()
                    // Posted to the main thread as a child of the download: once Abbrechen stops it, a late report is dropped.
                    if (percent != shown) {
                        shown = percent
                        job.launch { dialog = PlebzDialog.Downloading(share) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, e) { "the update download failed" }
                dialog = PlebzDialog.Failed
                return@launch
            }
            dialog = if (files.profile != null) PlebzDialog.Installing else null
            dialog = if (device.install(files)) null else PlebzDialog.Failed
        }
    }

    internal fun openPermission() {
        dialog = null
        device?.openInstallPermission()
    }

    /** Closes the window, stopping a download under way. */
    internal fun dismiss() {
        downloading?.cancel()
        downloading = null
        dialog = null
    }

    private companion object {
        const val TAG = "plebz-updates"
    }
}

/**
 * Plebz: the window of [prompt], if any, in the app's one panel form (the island of [ModalOverlay]). Harness names:
 * `plebzUpdate.<later|install|settings|cancel|close>`, `plebzSimkl.<later|connect>`.
 */
@Composable
internal fun PlebzUpdateDialog(prompt: PlebzUpdatePrompt) {
    val primary = remember { FocusRequester() }
    when (val shown = prompt.dialog) {
        null -> Unit
        is PlebzDialog.Offer -> ModalOverlay(title = T.plebzUpdates.updateAvailableTitle, onDismiss = prompt::dismiss, initialFocus = primary) {
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text(offerLead(shown.update), style = MaterialTheme.typography.bodyMedium)
                val notes = plebzNoteLines(shown.update.release.notes)
                if (notes.isNotEmpty()) Text(notesText(notes), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = PlezyColors.TextMuted)
            }
            OverlayActions(primary = primary) {
                PlezyButton(T.common.later, prompt::dismiss, Modifier.layoutProbe("plebzUpdate.later"), style = ButtonStyle.TEXT)
                PlezyButton(
                    T.plebzUpdates.updateNow, { prompt.accept(shown.update) },
                    Modifier.focusRequester(primary).layoutProbe("plebzUpdate.install"), style = ButtonStyle.PRIMARY,
                )
            }
        }
        PlebzDialog.Permission -> ModalOverlay(title = T.plebzUpdates.installPermissionTitle, onDismiss = prompt::dismiss, initialFocus = primary) {
            Text(T.plebzUpdates.installPermissionBody, style = MaterialTheme.typography.bodyMedium)
            OverlayActions(primary = primary) {
                PlezyButton(T.common.later, prompt::dismiss, Modifier.layoutProbe("plebzUpdate.later"), style = ButtonStyle.TEXT)
                PlezyButton(
                    T.plebzUpdates.openSettings, prompt::openPermission,
                    Modifier.focusRequester(primary).layoutProbe("plebzUpdate.settings"), style = ButtonStyle.PRIMARY,
                )
            }
        }
        // A tap beside it does not stop the download; Abbrechen and Back do.
        is PlebzDialog.Downloading -> ModalOverlay(title = T.plebzUpdates.downloading, onDismiss = prompt::dismiss, initialFocus = primary, dismissOnScrim = false) {
            val share = shown.share
            if (share == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(progress = { share }, modifier = Modifier.fillMaxWidth())
            }
            OverlayActions(primary = primary) {
                PlezyButton(T.common.cancel, prompt::dismiss, Modifier.focusRequester(primary).layoutProbe("plebzUpdate.cancel"), style = ButtonStyle.TEXT)
            }
        }
        PlebzDialog.Installing -> ModalOverlay(title = T.plebzUpdates.installing, onDismiss = prompt::dismiss, initialFocus = primary, dismissOnScrim = false) {
            Text(T.plebzUpdates.installingBody, style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(Modifier.padding(top = 16.dp).fillMaxWidth())
            OverlayActions(primary = primary) {
                PlezyButton(T.common.close, prompt::dismiss, Modifier.focusRequester(primary).layoutProbe("plebzUpdate.close"), style = ButtonStyle.TEXT)
            }
        }
        PlebzDialog.Failed -> ModalOverlay(title = T.plebzUpdates.updateAvailableTitle, onDismiss = prompt::dismiss, initialFocus = primary) {
            Text(T.plebzUpdates.updateFailed, style = MaterialTheme.typography.bodyMedium)
            OverlayActions(primary = primary) {
                PlezyButton(T.common.close, prompt::dismiss, Modifier.focusRequester(primary).layoutProbe("plebzUpdate.close"), style = ButtonStyle.TEXT)
            }
        }
        is PlebzDialog.SimklReconnect -> {
            val pointer = !isFocusVisible()
            // Without [pointer]: a tap beside the window changes it, and a changed onDismiss would drop that tap.
            val later = remember(shown) { { shown.answer(false, false) } }
            ModalOverlay(title = T.services.simklReconnect.title, onDismiss = later, initialFocus = primary) {
                Text(T.plebzSimkl.reconnectHint, style = MaterialTheme.typography.bodyMedium)
                OverlayActions(primary = primary) {
                    PlezyButton(T.common.later, later, Modifier.layoutProbe("plebzSimkl.later"), style = ButtonStyle.TEXT)
                    PlezyButton(
                        T.plebzSimkl.reconnectNow, { shown.answer(true, pointer) },
                        Modifier.focusRequester(primary).layoutProbe("plebzSimkl.connect"), style = ButtonStyle.PRIMARY,
                    )
                }
            }
        }
        is PlebzDialog.Notes -> NotesDialog(shown, prompt, primary)
    }
}

/**
 * The notes, one block per version under its bold "Plebz <version>" (the build orders them and is not for the reader).
 * Schließen keeps the focus, so OK always closes; Up and Down move the text, which can be far longer than the window.
 */
@Composable
private fun NotesDialog(notes: PlebzDialog.Notes, prompt: PlebzUpdatePrompt, close: FocusRequester) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { NOTES_STEP.toPx() }
    // Where the presses so far lead: a press during the glide adds to it instead of starting from half way.
    var target by remember { mutableFloatStateOf(0f) }
    ModalOverlay(title = notes.title, onDismiss = prompt::dismiss, initialFocus = close) {
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(scroll).layoutProbe("plebzUpdate.notes"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            notes.lead?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            for (entry in notes.entries) NotesBlock(entry)
        }
        OverlayActions(
            Modifier.onPreviewKeyEvent { event ->
                val direction = when (event.key) {
                    Key.DirectionDown -> 1
                    Key.DirectionUp -> -1
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) {
                    val from = if (scroll.isScrollInProgress) target else scroll.value.toFloat()
                    target = (from + direction * step).coerceIn(0f, scroll.maxValue.toFloat())
                    scope.launch { scroll.animateScrollTo(target.toInt()) }
                }
                true
            },
            primary = close,
        ) {
            PlezyButton(T.common.close, prompt::dismiss, Modifier.focusRequester(close).layoutProbe("plebzUpdate.close"), style = ButtonStyle.TEXT)
        }
    }
}

/** How far one press moves the notes: some six lines, so the eye keeps its place. */
private val NOTES_STEP = 120.dp

@Composable
private fun NotesBlock(entry: PlebzWhatsNewEntry) {
    val text = remember(entry) {
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(T.plebzUpdates.versionHeading(version = entry.version)) }
            val lines = plebzNoteLines(entry.lines.joinToString("\n"))
            if (lines.isNotEmpty()) {
                append('\n')
                append(notesText(lines))
            }
        }
    }
    Text(text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium)
}

/** [lines] as text: bullets as "•", sub-headings and **words** bold, a gap as an empty line. */
internal fun notesText(lines: List<PlebzNoteLine>): AnnotatedString = buildAnnotatedString {
    lines.forEachIndexed { index, line ->
        if (index > 0) append(if (line.gapBefore) "\n\n" else "\n")
        if (line.kind == PlebzNoteLine.Kind.BULLET) append(if (line.indented) "      •  " else "•  ")
        for (part in line.parts) {
            if (part.bold) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part.text) } else append(part.text)
        }
    }
}

/** The offer's lead (2.x's): important first, what is ready, how big, and whether it would come over mobile data. */
internal fun offerLead(update: PlebzUpdateFound): String = listOfNotNull(
    T.plebzUpdates.updateImportant.takeIf { update.important },
    T.plebzUpdates.updateAvailableBody(release = update.release.title),
    update.asset.size.takeIf { it > 0 }?.let { T.plebzUpdates.updateSize(size = "${max(1L, (it + MEGABYTE / 2) / MEGABYTE)} MB") },
    T.plebzUpdates.updateOnMobileData.takeIf { update.onMobileData },
).joinToString(" ")

private const val MEGABYTE = 1024L * 1024L
