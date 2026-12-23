package com.edde746.plezy.presentation.iptv

import com.edde746.plezy.iptv.IptvLocalFiles
import com.edde746.plezy.iptv.IptvCatchupMode
import com.edde746.plezy.iptv.IptvCatalog
import com.edde746.plezy.iptv.IptvGroupOption
import com.edde746.plezy.iptv.IptvSource
import com.edde746.plezy.iptv.IptvSourceKind
import com.edde746.plezy.iptv.IptvSources
import com.edde746.plezy.iptv.IptvStreamFormat
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

// Plebz: Settings > IPTV, the sources' list and the form that adds or edits one.

/** One source in the list: its name and what it is (`M3U · host`). */
data class IptvSourceRow(val id: String, val name: String, val detail: String)

/** The IPTV page's sources, in order; empty shows the note. */
class IptvSourcesStore(sources: IptvSources, scope: CoroutineScope) {
    val rows: StateFlow<List<IptvSourceRow>> =
        sources.sources.map { list -> list.map { IptvSourceRow(it.id, it.name, describe(it)) } }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    init {
        scope.launch { sources.load() }
    }

    companion object {
        fun describe(source: IptvSource): String {
            // Plebz: a playlist copied in from a file is named by the file.
            val host = hostOf(if (source.kind == IptvSourceKind.M3U) source.playlistUrl else source.baseUrl)
                ?: IptvLocalFiles.originalName(source.playlistUrl).orEmpty()
            return if (source.kind == IptvSourceKind.M3U) T.iptv.sourceM3u(host = host) else T.iptv.sourceXtream(host = host)
        }

        /** The host of an `http(s)://host[:port]/…` address; null when it has none. */
        fun hostOf(url: String?): String? =
            url?.trim()?.substringAfter("://", "")?.substringBefore('/')?.substringBefore('?')?.substringAfterLast('@')?.takeIf { it.isNotEmpty() }
    }
}

/** Plebz: one guide's address as typed; [id] tells the form's fields apart while others come and go. */
data class IptvGuideField(val id: Int, val url: String = "")

/** The form's fields as typed. [guides]: Plebz has a field per guide (Plezy one, its addresses separated by spaces). */
data class IptvSourceForm(
    val kind: IptvSourceKind = IptvSourceKind.M3U,
    val name: String = "",
    val playlistUrl: String = "",
    val baseUrl: String = "",
    val username: String = "",
    val password: String = "",
    val guides: List<IptvGuideField> = listOf(IptvGuideField(0)),
    val streamFormat: IptvStreamFormat = IptvStreamFormat.MPEG_TS,
    // Plebz: selected playlist/panel groups to load (null = all groups).
    val groups: List<String>? = null,
    // Plebz: how the provider's archive is addressed, and its depth where the provider states none (digits as typed).
    val catchupMode: IptvCatchupMode = IptvCatchupMode.AUTOMATIC,
    val catchupDays: String = "",
)

/** Plebz: interactive group picker sheet state while editing an IPTV source. */
data class IptvGroupPickerUiState(
    val options: List<IptvGroupOption>,
    val selected: Set<String>,
)

/**
 * The add/edit form. [busy] while the source is being checked; [error] what stopped the save; [done] once saved or
 * deleted (the screen closes). [confirmDelete] while the delete question shows.
 */
data class IptvSourceEditUiState(
    val title: String,
    val form: IptvSourceForm,
    val isNew: Boolean,
    /** Whether the form holds the stored source's values (always, for a new one): the fields start from them then. */
    val loaded: Boolean = isNew,
    val busy: Boolean = false,
    val loadingGroups: Boolean = false,
    val groupPicker: IptvGroupPickerUiState? = null,
    val error: String? = null,
    val done: Boolean = false,
    val confirmDelete: Boolean = false,
)

/**
 * Adds a source ([sourceId] null) or edits the stored one. Saving checks the form, then loads the source's channels
 * ([catalog], at most [checkTimeout]): a source that fails to load or lists no channels is not saved, so a typo shows
 * here and not as an empty Live TV. A changed source drops what Live TV held of it ([onSaved]).
 */
class IptvSourceEditStore(
    private val sources: IptvSources,
    private val catalog: IptvCatalog,
    private val sourceId: String?,
    private val scope: CoroutineScope,
    private val onSaved: suspend (IptvSource) -> Unit = {},
    private val newId: () -> String = { IptvSources.newId() },
    private val checkTimeout: Duration = 90.seconds,
    private val loadGroupOptions: (suspend (IptvSource) -> List<IptvGroupOption>)? = null,
    // Plebz: a playlist from a file on the device or a USB stick, copied in (Plebz 2.x).
    private val localFiles: IptvLocalFiles? = null,
) {
    private val mutableState = MutableStateFlow(
        IptvSourceEditUiState(if (sourceId == null) T.iptv.addSource else T.iptv.editSource, IptvSourceForm(), isNew = sourceId == null),
    )
    val state: StateFlow<IptvSourceEditUiState> = mutableState.asStateFlow()

    /** The stored source being edited, as loaded; null for a new one. */
    private var stored: IptvSource? = null

    /** A new source's id, made once: a playlist file copied in before saving is named by it. */
    private val newSourceId: String by lazy(newId)
    private var saving: Job? = null

    init {
        if (sourceId != null) {
            scope.launch {
                sources.load()
                val source = sources.sources.value.firstOrNull { it.id == sourceId } ?: return@launch mutableState.update { it.copy(done = true) }
                stored = source
                mutableState.update { it.copy(form = source.toForm(), loaded = true) }
            }
        }
    }

    fun edit(change: (IptvSourceForm) -> IptvSourceForm) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(form = change(it.form), error = null) }
    }

    fun editGuide(id: Int, url: String) = edit { form ->
        form.copy(guides = form.guides.map { if (it.id == id) it.copy(url = url) else it })
    }

    /** Plebz: one more, empty guide field at the end. */
    fun addGuide() = edit { form -> form.copy(guides = form.guides + IptvGuideField(form.guides.maxOf { it.id } + 1)) }

    /** Plebz: takes a guide's field out; the last one stays. */
    fun removeGuide(id: Int) = edit { form ->
        if (form.guides.size == 1) form else form.copy(guides = form.guides.filter { it.id != id })
    }

    /** Plebz: Fetches the provider's available groups/categories and opens the group picker sheet. */
    fun openGroupPicker() {
        val loader = loadGroupOptions ?: return
        val current = mutableState.value
        if (current.busy || current.loadingGroups) return
        val form = current.form
        val problem = check(form)
        if (problem != null) {
            mutableState.update { it.copy(error = problem) }
            return
        }
        val draft = form.toSource(stored?.id ?: newId(), stored).copy(groups = null)
        mutableState.update { it.copy(loadingGroups = true, error = null) }
        scope.launch {
            val options = try {
                withTimeout(checkTimeout) { loader(draft) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (options.isEmpty()) {
                mutableState.update { it.copy(loadingGroups = false, error = T.iptv.groupsLoadFailed) }
                return@launch
            }
            val allKeys = options.mapTo(LinkedHashSet()) { it.key }
            val chosen = form.groups?.filterTo(LinkedHashSet()) { it in allKeys } ?: allKeys
            mutableState.update {
                it.copy(
                    loadingGroups = false,
                    groupPicker = IptvGroupPickerUiState(options = options, selected = chosen),
                )
            }
        }
    }

    fun toggleGroupInPicker(key: String) {
        mutableState.update { state ->
            val picker = state.groupPicker ?: return@update state
            val next = if (key in picker.selected) picker.selected - key else picker.selected + key
            state.copy(groupPicker = picker.copy(selected = next))
        }
    }

    fun selectAllGroupsInPicker() {
        mutableState.update { state ->
            val picker = state.groupPicker ?: return@update state
            state.copy(groupPicker = picker.copy(selected = picker.options.mapTo(LinkedHashSet()) { it.key }))
        }
    }

    fun clearAllGroupsInPicker() {
        mutableState.update { state ->
            val picker = state.groupPicker ?: return@update state
            state.copy(groupPicker = picker.copy(selected = emptySet()))
        }
    }

    fun applyGroupPicker() {
        mutableState.update { state ->
            val picker = state.groupPicker ?: return@update state
            val allSelected = picker.selected.size >= picker.options.size
            val nextGroups = if (allSelected || picker.selected.isEmpty()) {
                null
            } else {
                picker.options.map { it.key }.filter { it in picker.selected }
            }
            state.copy(
                form = state.form.copy(groups = nextGroups),
                groupPicker = null,
            )
        }
    }

    fun dismissGroupPicker() = mutableState.update { it.copy(groupPicker = null) }

    fun save() {
        if (mutableState.value.busy) return
        val form = mutableState.value.form
        val problem = check(form)
        if (problem != null) {
            mutableState.update { it.copy(error = problem) }
            return
        }
        val source = form.toSource(stored?.id ?: newSourceId, stored)
        mutableState.update { it.copy(busy = true, error = null) }
        saving = scope.launch {
            val error = try {
                val channels = withTimeout(checkTimeout) { catalog.channels(source) }
                if (channels.isEmpty()) T.iptv.errorEmpty else null
            } catch (e: CancellationException) {
                if (e is kotlinx.coroutines.TimeoutCancellationException) T.iptv.errorLoad(message = e.message.orEmpty()) else throw e
            } catch (e: Exception) {
                T.iptv.errorLoad(message = e.message ?: e::class.simpleName.orEmpty())
            }
            if (error != null) {
                mutableState.update { it.copy(busy = false, error = error) }
                return@launch
            }
            sources.save(source)
            onSaved(source)
            mutableState.update { it.copy(busy = false, done = true) }
        }
    }

    fun requestDelete() {
        if (stored != null && !mutableState.value.busy) mutableState.update { it.copy(confirmDelete = true) }
    }

    fun cancelDelete() = mutableState.update { it.copy(confirmDelete = false) }

    fun confirmDelete() {
        val id = stored?.id ?: return
        mutableState.update { it.copy(confirmDelete = false, busy = true) }
        scope.launch {
            sources.remove(id)
            localFiles?.deleteFor(id)
            mutableState.update { it.copy(busy = false, done = true) }
        }
    }

    /** Plebz: whether a playlist can be taken from a file here. */
    val canPickFile: Boolean get() = localFiles != null

    /**
     * Plebz: the file the user chose ([name], its [text]; null text: it could not be read): copied into the app, the
     * playlist field takes the copy's address. A source without a name yet takes the file's.
     */
    fun pickedFile(name: String?, text: String?) {
        val files = localFiles ?: return
        if (text == null || text.isBlank()) return mutableState.update { it.copy(error = T.plebzIptv.playlistFileFailed) }
        mutableState.update { it.copy(busy = true, error = null) }
        scope.launch {
            val url = try {
                files.importPlaylist(stored?.id ?: newSourceId, name ?: "playlist.m3u", text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            mutableState.update { state ->
                if (url == null) {
                    state.copy(busy = false, error = T.plebzIptv.playlistFileFailed)
                } else {
                    val title = name?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
                    state.copy(busy = false, form = state.form.copy(playlistUrl = url, name = state.form.name.ifBlank { title.orEmpty() }))
                }
            }
        }
    }

    /** The source's name for the delete question. */
    val deleteName: String get() = stored?.name.orEmpty()

    private fun check(form: IptvSourceForm): String? = when (form.kind) {
        IptvSourceKind.M3U -> if (!isHttp(form.playlistUrl) && !IptvLocalFiles.isLocal(form.playlistUrl)) T.iptv.errorUrl else null
        IptvSourceKind.XTREAM -> when {
            !isHttp(form.baseUrl) -> T.iptv.errorUrl
            form.username.isBlank() || form.password.isEmpty() -> T.iptv.errorCredentials
            else -> null
        }
    } ?: form.epgUrls().firstOrNull { !isHttp(it) }?.let { T.iptv.errorUrl }

    companion object {
        private fun isHttp(url: String): Boolean {
            val u = url.trim()
            return (u.startsWith("http://", ignoreCase = true) || u.startsWith("https://", ignoreCase = true)) && IptvSourcesStore.hostOf(u) != null
        }

        /** Every address in the guide fields, in order; several pasted into one count each. */
        private fun IptvSourceForm.epgUrls(): List<String> =
            guides.flatMap { it.url.split(Regex("\\s+")) }.filter { it.isNotEmpty() }.distinct()

        internal fun IptvSource.toForm() = IptvSourceForm(
            kind = kind,
            name = name,
            playlistUrl = playlistUrl.orEmpty(),
            baseUrl = baseUrl.orEmpty(),
            username = username.orEmpty(),
            password = password.orEmpty(),
            guides = epgUrls.ifEmpty { listOf("") }.mapIndexed(::IptvGuideField),
            streamFormat = streamFormat,
            groups = groups,
            catchupMode = catchupMode,
            catchupDays = catchupDays?.toString().orEmpty(),
        )

        /** The source the form describes; a blank name becomes the address's host. */
        internal fun IptvSourceForm.toSource(id: String, previous: IptvSource?): IptvSource {
            val m3u = kind == IptvSourceKind.M3U
            val address = if (m3u) playlistUrl.trim() else baseUrl.trim().trimEnd('/')
            return IptvSource(
                id = id,
                name = name.trim().ifEmpty { IptvSourcesStore.hostOf(address) ?: address },
                kind = kind,
                playlistUrl = address.takeIf { m3u },
                baseUrl = address.takeUnless { m3u },
                username = username.trim().takeUnless { m3u },
                password = password.takeUnless { m3u },
                epgUrls = epgUrls(),
                streamFormat = streamFormat,
                groups = groups,
                catchupMode = catchupMode,
                catchupDays = catchupDays.trim().toIntOrNull()?.takeIf { it > 0 },
            )
        }
    }
}
