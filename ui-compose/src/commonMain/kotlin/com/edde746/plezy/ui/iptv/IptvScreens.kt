package com.edde746.plezy.ui.iptv

import com.edde746.plezy.ui.app.LocalPlezyPlatform
import com.edde746.plezy.ui.settings.TvFileTask
import com.edde746.plezy.ui.settings.PlebzTvFiles
import com.edde746.plezy.iptv.IptvLocalFiles
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.iptv.DEFAULT_IPTV_CATCHUP_DAYS
import com.edde746.plezy.iptv.IptvCatchupMode
import com.edde746.plezy.iptv.IptvSourceKind
import com.edde746.plezy.iptv.IptvStreamFormat
import com.edde746.plezy.livetv.playback.LiveBufferSize
import com.edde746.plezy.presentation.iptv.IptvGroupPickerUiState
import com.edde746.plezy.presentation.iptv.IptvGuideField
import com.edde746.plezy.presentation.iptv.IptvSourceEditStore
import com.edde746.plezy.presentation.iptv.IptvSourcesStore
import com.edde746.plezy.presentation.iptv.Plebz2IptvImportStore
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.presentation.settings.SettingChoiceOption
import com.edde746.plezy.presentation.settings.SettingChoiceRow
import com.edde746.plezy.presentation.settings.SettingIcon
import com.edde746.plezy.presentation.settings.SettingToggleRow
import com.edde746.plezy.presentation.settings.SettingsEvent
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.ChoiceMenu
import com.edde746.plezy.ui.components.ConfirmDialog
import com.edde746.plezy.ui.components.GroupRow
import com.edde746.plezy.ui.components.InlineError
import com.edde746.plezy.ui.components.MenuChoice
import com.edde746.plezy.ui.components.PasswordField
import com.edde746.plezy.ui.components.PlebzLoader // Plebz: its loader in place of Material's spinners
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.components.PlezyIconButton
import com.edde746.plezy.ui.components.PlezySheet
import com.edde746.plezy.ui.components.ScreenHeader
import com.edde746.plezy.ui.focus.rememberKeyboardOnSelect
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.settings.SettingChoiceItem
import com.edde746.plezy.ui.settings.SettingToggleItem
import com.edde746.plezy.ui.settings.SettingsItem
import com.edde746.plezy.ui.settings.SettingsList
import com.edde746.plezy.ui.settings.SettingsNote
import com.edde746.plezy.ui.settings.SettingsPageFrame
import com.edde746.plezy.ui.settings.SettingsSplit
import com.edde746.plezy.ui.settings.SettingsToasts
import com.edde746.plezy.ui.settings.settingsGroup
import com.edde746.plezy.ui.theme.LocalAppearance
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.theme.PlezyColors
import dev.edde746.focus.FocusInto
import dev.edde746.focus.OnTextChange
import dev.edde746.focus.inViewAboveKeyboard
import dev.edde746.focus.remoteLeavesField
import kotlinx.coroutines.launch

// Plebz: Settings > IPTV.

/**
 * The device's IPTV sources, each opening its form, and Add source; a note while there are none. Harness names:
 * `iptv.sources.*`.
 */
@Composable
fun IptvSourcesScreen(app: AppSession, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val store = remember(app) { IptvSourcesStore(app.servers.iptvSources, scope) }
    val rows by store.rows.collectAsState()
    val deviceSettings = app.graph.data.deviceSettings
    val mergeDuplicates by remember(deviceSettings) { deviceSettings.observe(AppSettings.iptvMergeDuplicateChannels) }
        .collectAsState(AppSettings.iptvMergeDuplicateChannels.default)
    val hideCountryPrefix by remember(deviceSettings) { deviceSettings.observe(AppSettings.iptvHideGroupCountryPrefix) }
        .collectAsState(AppSettings.iptvHideGroupCountryPrefix.default)
    val publicLogoFallback by remember(deviceSettings) { deviceSettings.observe(AppSettings.iptvPublicLogoFallback) }
        .collectAsState(AppSettings.iptvPublicLogoFallback.default)
    val brightenDarkLogos by remember(deviceSettings) { deviceSettings.observe(AppSettings.iptvBrightenDarkLogos) }
        .collectAsState(AppSettings.iptvBrightenDarkLogos.default)
    val refreshIntervalDays by remember(deviceSettings) { deviceSettings.observe(AppSettings.iptvRefreshIntervalDays) }
        .collectAsState(AppSettings.iptvRefreshIntervalDays.default)
    val defaultFavorites by remember(deviceSettings) { deviceSettings.observe(AppSettings.liveTvDefaultFavorites) }
        .collectAsState(AppSettings.liveTvDefaultFavorites.default)
    val guideChannelNames by remember(deviceSettings) { deviceSettings.observe(AppSettings.liveTvGuideChannelNames) }
        .collectAsState(AppSettings.liveTvGuideChannelNames.default)
    val liveTvBuffer by remember(deviceSettings) { deviceSettings.observe(AppSettings.liveTvBuffer) }
        .collectAsState(AppSettings.liveTvBuffer.default)
    val matchFrameRate by remember(deviceSettings) { deviceSettings.observe(AppSettings.matchContentFrameRate) }
        .collectAsState(AppSettings.matchContentFrameRate.default)
    val matchFrameRateLiveTv by remember(deviceSettings) { deviceSettings.observe(AppSettings.matchContentFrameRateLiveTv) }
        .collectAsState(AppSettings.matchContentFrameRateLiveTv.default)
    val tv = LocalAppearance.current.tv
    val toasts = remember { SettingsToasts() }
    val first = remember { FocusRequester() }
    val list = rememberLazyListState()
    // Plebz: the sources of a Plebz 2.x backup, taken over.
    val importStore = remember(app) { Plebz2IptvImportStore(app.servers.iptvSources, scope) }
    val (importUi, pickBackup) = rememberPlebzIptvImport(importStore, toasts)
    SettingsSplit(app, Route.IptvSources) {
        SettingsPageFrame(
            T.iptv.liveTvTitle,
            app,
            hub = false,
            toasts = toasts,
            modifier = modifier.layoutProbe("iptv.sources", reportsFocus = false),
            scrolled = { list.canScrollBackward },
        ) {
            SettingsList(state = list) {
                item(key = "description") { SettingsNote(T.iptv.description) }
                if (rows.isEmpty()) {
                    item(key = "empty") { SettingsNote(T.iptv.empty) }
                } else {
                    settingsGroup(
                        "sources",
                        null,
                        rows.mapIndexed { index, row ->
                            SettingsItem(row.id) { shape ->
                                GroupRow(
                                    row.name,
                                    onClick = { app.navigator.navigate(Route.IptvSourceEdit(row.id)) },
                                    modifier = Modifier
                                        .then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                                        .layoutProbe("iptv.sources.${row.id}"),
                                    shape = shape,
                                    subtitle = row.detail,
                                    icon = PlezyIcons.LiveTv,
                                )
                            }
                        },
                    )
                    val intervalOptions = listOf(1, 2, 3, 7).map { days ->
                        SettingChoiceOption(
                            id = days.toString(),
                            label = if (days <= 1) T.iptv.refreshIntervalDaily else T.iptv.refreshIntervalDays(days.toString()),
                            selected = refreshIntervalDays == days,
                        )
                    }
                    settingsGroup(
                        "iptvOptions",
                        null,
                        listOf(
                            SettingsItem("mergeDuplicates") { shape ->
                                SettingToggleItem(
                                    SettingToggleRow(
                                        id = "iptv.mergeDuplicates",
                                        title = T.iptv.mergeDuplicates,
                                        subtitle = T.iptv.mergeDuplicatesDescription,
                                        checked = mergeDuplicates,
                                        icon = SettingIcon.LAYERS,
                                    ),
                                    onChange = { checked ->
                                        scope.launch { deviceSettings.set(AppSettings.iptvMergeDuplicateChannels, checked) }
                                    },
                                    shape = shape,
                                    modifier = Modifier.layoutProbe("iptv.settings.mergeDuplicates"),
                                )
                            },
                            SettingsItem("hideCountryPrefix") { shape ->
                                SettingToggleItem(
                                    SettingToggleRow(
                                        id = "iptv.hideCountryPrefix",
                                        title = T.iptv.hideCountryPrefix,
                                        subtitle = T.iptv.hideCountryPrefixDescription,
                                        checked = hideCountryPrefix,
                                        icon = SettingIcon.LABEL,
                                    ),
                                    onChange = { checked ->
                                        scope.launch { deviceSettings.set(AppSettings.iptvHideGroupCountryPrefix, checked) }
                                    },
                                    shape = shape,
                                    modifier = Modifier.layoutProbe("iptv.settings.hideCountryPrefix"),
                                )
                            },
                            SettingsItem("publicLogoFallback") { shape ->
                                SettingToggleItem(
                                    SettingToggleRow(
                                        id = "iptv.publicLogoFallback",
                                        title = T.iptv.publicLogoFallback,
                                        subtitle = T.iptv.publicLogoFallbackDescription,
                                        checked = publicLogoFallback,
                                        icon = SettingIcon.IMAGE,
                                    ),
                                    onChange = { checked ->
                                        scope.launch {
                                            deviceSettings.set(AppSettings.iptvPublicLogoFallback, checked)
                                            if (checked) app.servers.refreshIptvNow()
                                        }
                                    },
                                    shape = shape,
                                    modifier = Modifier.layoutProbe("iptv.settings.publicLogoFallback"),
                                )
                            },
                            SettingsItem("brightenDarkLogos") { shape ->
                                SettingToggleItem(
                                    SettingToggleRow(
                                        id = "iptv.brightenDarkLogos",
                                        title = T.iptv.brightenDarkLogos,
                                        subtitle = null,
                                        checked = brightenDarkLogos,
                                        icon = SettingIcon.BRIGHTNESS,
                                    ),
                                    onChange = { checked ->
                                        scope.launch { deviceSettings.set(AppSettings.iptvBrightenDarkLogos, checked) }
                                    },
                                    shape = shape,
                                    modifier = Modifier.layoutProbe("iptv.settings.brightenDarkLogos"),
                                )
                            },
                            SettingsItem("refreshInterval") { shape ->
                                SettingChoiceItem(
                                    SettingChoiceRow(
                                        id = "iptv.refreshInterval",
                                        title = T.iptv.refreshInterval,
                                        caption = null,
                                        options = intervalOptions,
                                        icon = SettingIcon.SCHEDULE,
                                    ),
                                    onSelect = { id ->
                                        id.toIntOrNull()?.let { days ->
                                            scope.launch { deviceSettings.set(AppSettings.iptvRefreshIntervalDays, days) }
                                        }
                                    },
                                    probe = "iptv.settings.refreshInterval",
                                    shape = shape,
                                )
                            },
                            SettingsItem("refreshNow") { shape ->
                                GroupRow(
                                    T.iptv.refreshNow,
                                    onClick = {
                                        scope.launch {
                                            app.servers.refreshIptvNow()
                                            toasts.show(SettingsEvent.Message(T.iptv.refreshNowDone))
                                        }
                                    },
                                    modifier = Modifier.layoutProbe("iptv.settings.refreshNow"),
                                    shape = shape,
                                    icon = PlezyIcons.Refresh,
                                )
                            },
                        ),
                    )
                }
                settingsGroup(
                    "liveTvOptions",
                    T.liveTv.title,
                    listOf(
                        SettingsItem("defaultFavorites") { shape ->
                            SettingToggleItem(
                                SettingToggleRow(
                                    id = "liveTv.defaultFavorites",
                                    title = T.settings.liveTvDefaultFavorites,
                                    subtitle = T.settings.liveTvDefaultFavoritesDescription,
                                    checked = defaultFavorites,
                                    icon = SettingIcon.BOOKMARK,
                                ),
                                onChange = { checked ->
                                    scope.launch { deviceSettings.set(AppSettings.liveTvDefaultFavorites, checked) }
                                },
                                shape = shape,
                                modifier = Modifier.layoutProbe("iptv.settings.defaultFavorites"),
                            )
                        },
                        SettingsItem("guideChannelNames") { shape ->
                            SettingToggleItem(
                                SettingToggleRow(
                                    id = "liveTv.guideChannelNames",
                                    title = T.iptv.liveTvChannelNames,
                                    subtitle = null,
                                    checked = guideChannelNames,
                                    icon = SettingIcon.SUBTITLES,
                                ),
                                onChange = { checked ->
                                    scope.launch { deviceSettings.set(AppSettings.liveTvGuideChannelNames, checked) }
                                },
                                shape = shape,
                                modifier = Modifier.layoutProbe("iptv.settings.guideChannelNames"),
                            )
                        },
                    ),
                )
                val bufferOptions = LiveBufferSize.entries.map { size ->
                    SettingChoiceOption(
                        id = size.id,
                        label = if (size == LiveBufferSize.OFF) {
                            T.iptv.liveTvBufferOff
                        } else {
                            T.iptv.liveTvBufferSeconds(size.lead.inWholeSeconds.toString())
                        },
                        selected = liveTvBuffer == size,
                    )
                }
                settingsGroup(
                    "liveTvPlayer",
                    T.settings.player,
                    buildList {
                        add(
                            SettingsItem("liveTvBuffer") { shape ->
                                SettingChoiceItem(
                                    SettingChoiceRow(
                                        id = "liveTv.buffer",
                                        title = T.iptv.liveTvBuffer,
                                        caption = T.iptv.liveTvBufferDescription,
                                        options = bufferOptions,
                                        icon = SettingIcon.SCHEDULE,
                                    ),
                                    onSelect = { id ->
                                        scope.launch { deviceSettings.set(AppSettings.liveTvBuffer, LiveBufferSize.fromId(id)) }
                                    },
                                    probe = "iptv.settings.liveTvBuffer",
                                    shape = shape,
                                )
                            },
                        )
                        if (tv && matchFrameRate) {
                            add(
                                SettingsItem("matchFrameRateLiveTv") { shape ->
                                    SettingToggleItem(
                                        SettingToggleRow(
                                            id = "liveTv.matchFrameRate",
                                            title = T.iptv.matchFrameRateLiveTv,
                                            subtitle = T.iptv.matchFrameRateLiveTvDescription,
                                            checked = matchFrameRateLiveTv,
                                            icon = SettingIcon.DISPLAY,
                                        ),
                                        onChange = { checked ->
                                            scope.launch { deviceSettings.set(AppSettings.matchContentFrameRateLiveTv, checked) }
                                        },
                                        shape = shape,
                                        modifier = Modifier.layoutProbe("iptv.settings.matchFrameRateLiveTv"),
                                    )
                                },
                            )
                        }
                    },
                )
                settingsGroup(
                    "add",
                    null,
                    listOf(
                        SettingsItem("add") { shape ->
                            GroupRow(
                                T.iptv.addSource,
                                onClick = { app.navigator.navigate(Route.IptvSourceEdit(null)) },
                                modifier = Modifier
                                    .then(if (rows.isEmpty()) Modifier.focusRequester(first) else Modifier)
                                    .layoutProbe("iptv.sources.add"),
                                shape = shape,
                                icon = PlezyIcons.Add,
                            )
                        },
                        // Plebz: Plebz 2.x's sources from its backup file.
                        SettingsItem("import2") { shape ->
                            GroupRow(
                                T.plebzIptv.importFrom2,
                                onClick = pickBackup,
                                modifier = Modifier.layoutProbe("iptv.sources.import2"),
                                shape = shape,
                                subtitle = T.plebzIptv.importFrom2Description,
                                icon = PlezyIcons.Download,
                            )
                        },
                    ),
                )
            }
        }
    }
    PlebzIptvImportDialogs(importUi)
    FocusInto(first, Unit)
}

/**
 * The form adding or editing a source: its type (M3U playlist or Xtream account), name, address and, for Xtream, the
 * account and the stream format; the guides' addresses; Check and save, which loads the source before storing it; and
 * Delete for a stored one (asked first). One centred column (400 dp, 600 on TV), as the app's sign-in. The screen closes
 * once saved or deleted. Harness names: `iptv.edit.*`.
 */
@Composable
fun IptvSourceEditScreen(app: AppSession, route: Route.IptvSourceEdit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    // Plebz: the app's loader, which also reads playlists copied in from a file.
    val loader = remember(app) { app.servers.iptvLoader() }
    val store = remember(app, route) {
        IptvSourceEditStore(
            sources = app.servers.iptvSources,
            catalog = loader,
            sourceId = route.sourceId,
            scope = scope,
            onSaved = { app.servers.refreshIptvNow() },
            loadGroupOptions = loader::groupOptions,
            localFiles = app.servers.iptvLocalFiles,
        )
    }
    val state by store.state.collectAsState()
    LaunchedEffect(state.done) { if (state.done) app.navigator.back() }
    val tv = LocalAppearance.current.tv
    val first = remember { FocusRequester() }
    val form = state.form
    val busy = state.busy
    SettingsSplit(app, route) {
        Column(modifier.fillMaxSize().layoutProbe("iptv.edit", reportsFocus = false)) {
            val scroll = rememberScrollState()
            ScreenHeader(state.title, onBack = if (tv) null else ({ app.navigator.back() }), scrolled = { scroll.canScrollBackward })
            Column(
                Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = LocalPlezyDimens.current.screenPadding, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = if (tv) 600.dp else 400.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(T.iptv.kind, style = MaterialTheme.typography.labelLarge, color = PlezyColors.TextMuted)
                    Choice(
                        listOf(IptvSourceKind.M3U to T.iptv.kindM3u, IptvSourceKind.XTREAM to T.iptv.kindXtream),
                        form.kind,
                        { kind -> store.edit { it.copy(kind = kind) } },
                        busy,
                        "iptv.edit.kind",
                        Modifier.focusRequester(first),
                    )
                    // Keyed by the stored source: its values arrive after the first frame, and each field keeps its own text.
                    key(form.kind, state.loaded) {
                        Field(form.name, T.iptv.name, T.iptv.namePlaceholder, { v -> store.edit { it.copy(name = v) } }, KeyboardType.Text, "iptv.edit.name", busy)
                        if (form.kind == IptvSourceKind.M3U) {
                            Field(form.playlistUrl, T.iptv.playlistUrl, "http://", { v -> store.edit { it.copy(playlistUrl = v) } }, KeyboardType.Uri, "iptv.edit.playlist", busy)
                            // Plebz: a playlist from a file on the device or a USB stick (Plebz 2.x).
                            PlebzPlaylistFileRow(store, form.playlistUrl, busy)
                        } else {
                            Field(form.baseUrl, T.iptv.serverUrl, "http://", { v -> store.edit { it.copy(baseUrl = v) } }, KeyboardType.Uri, "iptv.edit.server", busy)
                            Field(form.username, T.iptv.username, null, { v -> store.edit { it.copy(username = v) } }, KeyboardType.Text, "iptv.edit.username", busy)
                            Field(form.password, T.iptv.password, null, { v -> store.edit { it.copy(password = v) } }, KeyboardType.Password, "iptv.edit.password", busy, secure = true)
                        }
                        PlebzGuideFields(store, form.guides, busy)
                    }
                    Text(
                        if (form.kind == IptvSourceKind.M3U) T.plebzIptv.guideHintPlaylist else T.plebzIptv.guideHintXtream,
                        style = MaterialTheme.typography.bodySmall,
                        color = PlezyColors.TextMuted,
                    )
                    if (form.kind == IptvSourceKind.XTREAM) {
                        Text(T.iptv.streamFormat, style = MaterialTheme.typography.labelLarge, color = PlezyColors.TextMuted)
                        Choice(
                            listOf(IptvStreamFormat.MPEG_TS to T.iptv.formatTs, IptvStreamFormat.HLS to T.iptv.formatHls),
                            form.streamFormat,
                            { format -> store.edit { it.copy(streamFormat = format) } },
                            busy,
                            "iptv.edit.format",
                        )
                    }
                    // Plebz: choose which provider groups/categories to load from this source.
                    val chosenGroups = form.groups
                    val groupsSubtitle = when {
                        state.loadingGroups -> T.iptv.groupsLoading
                        chosenGroups == null -> T.iptv.groupsAllLoaded
                        else -> T.iptv.groupsSelectedSimple(selected = chosenGroups.size.toString())
                    }
                    GroupRow(
                        T.iptv.groupsLabel,
                        onClick = store::openGroupPicker,
                        modifier = Modifier.layoutProbe("iptv.edit.groups"),
                        shape = RoundedCornerShape(16.dp),
                        subtitle = groupsSubtitle,
                        icon = PlezyIcons.Layers,
                        enabled = !busy && !state.loadingGroups,
                        trailing = if (state.loadingGroups) {
                            { PlebzLoader(Modifier.size(20.dp)) }
                        } else {
                            null
                        },
                    )
                    // Plebz: the provider's archive (catch-up), as Plebz 2.x sets it per source.
                    var catchupMenu by remember { mutableStateOf(false) }
                    val catchupModes = listOf(
                        IptvCatchupMode.AUTOMATIC to T.plebzIptv.catchupAutomatic,
                        IptvCatchupMode.OFF to T.plebzIptv.catchupOff,
                        IptvCatchupMode.XTREAM to T.plebzIptv.catchupXtream,
                        IptvCatchupMode.QUERY to T.plebzIptv.catchupQuery,
                        IptvCatchupMode.APPEND to T.plebzIptv.catchupAppend,
                        IptvCatchupMode.FLUSSONIC to T.plebzIptv.catchupFlussonic,
                    )
                    GroupRow(
                        T.plebzIptv.catchupLabel,
                        onClick = { catchupMenu = true },
                        modifier = Modifier.layoutProbe("iptv.edit.catchup"),
                        shape = RoundedCornerShape(16.dp),
                        subtitle = T.plebzIptv.catchupDescription,
                        value = catchupModes.first { it.first == form.catchupMode }.second,
                        icon = PlezyIcons.History,
                        enabled = !busy,
                    )
                    ChoiceMenu(
                        expanded = catchupMenu,
                        onDismiss = { catchupMenu = false },
                        title = T.plebzIptv.catchupLabel,
                        choices = catchupModes.map { (mode, label) -> MenuChoice(label, selected = mode == form.catchupMode) },
                        onPick = { index -> store.edit { it.copy(catchupMode = catchupModes[index].first) } },
                        probe = "iptv.edit.catchupMenu",
                    )
                    if (form.catchupMode != IptvCatchupMode.OFF) {
                        key(state.loaded) {
                            Field(form.catchupDays, T.plebzIptv.catchupDaysLabel, "$DEFAULT_IPTV_CATCHUP_DAYS", { v -> store.edit { it.copy(catchupDays = v.filter(Char::isDigit)) } }, KeyboardType.Number, "iptv.edit.catchupDays", busy)
                        }
                        Text(T.plebzIptv.catchupDaysDescription, style = MaterialTheme.typography.bodySmall, color = PlezyColors.TextMuted)
                    }
                    state.error?.let { InlineError(it, Modifier.layoutProbe("iptv.edit.error")) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PlezyButton(
                            if (busy) T.iptv.checking else T.iptv.save,
                            store::save,
                            Modifier.weight(1f).layoutProbe("iptv.edit.save"),
                            style = ButtonStyle.PRIMARY,
                            enabled = !busy,
                        )
                        if (busy) PlebzLoader(Modifier.size(24.dp))
                    }
                    if (!state.isNew) {
                        PlezyButton(T.iptv.delete, store::requestDelete, Modifier.fillMaxWidth().layoutProbe("iptv.edit.delete"), icon = PlezyIcons.Delete, enabled = !busy)
                    }
                }
            }
        }
    }
    state.groupPicker?.let { picker ->
        IptvGroupPickerSheet(
            picker = picker,
            onToggle = store::toggleGroupInPicker,
            onSelectAll = store::selectAllGroupsInPicker,
            onClearAll = store::clearAllGroupsInPicker,
            onApply = store::applyGroupPicker,
            onDismiss = store::dismissGroupPicker,
        )
    }
    if (state.confirmDelete) {
        ConfirmDialog(
            T.iptv.deleteTitle(name = store.deleteName),
            T.iptv.deleteMessage,
            T.iptv.delete,
            onConfirm = store::confirmDelete,
            onCancel = store::cancelDelete,
            probe = "iptv.edit",
            cancelLabel = T.iptv.cancel,
        )
    }
    FocusInto(first, state.isNew)
}

/** Plebz: Clean Material 3 Expressive sheet for choosing which provider groups an IPTV source loads. */
@Composable
private fun IptvGroupPickerSheet(
    picker: IptvGroupPickerUiState,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearAll: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPlezyColors.current
    val total = picker.options.size
    val chosen = picker.selected.size
    PlezySheet(
        onDismiss = onDismiss,
        label = T.iptv.groupsLabel,
        probe = "iptv.edit.groupPicker",
        header = {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        T.iptv.groupsLabel,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        T.iptv.groupsSelectedCount(selected = chosen.toString(), total = total.toString()),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                }
                PlezyButton(T.iptv.groupsSelectAll, onSelectAll, style = ButtonStyle.TEXT)
                PlezyButton(T.iptv.groupsSelectNone, onClearAll, style = ButtonStyle.TEXT)
            }
        },
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(picker.options, key = { it.key }) { option ->
                val checked = option.key in picker.selected
                val subtitle = option.channelCount?.let { "$it" }
                GroupRow(
                    title = option.label.ifBlank { T.liveTv.ungrouped },
                    onClick = { onToggle(option.key) },
                    modifier = Modifier.layoutProbe("iptv.edit.groupPicker.item"),
                    shape = RoundedCornerShape(14.dp),
                    subtitle = subtitle,
                    trailing = {
                        Checkbox(checked = checked, onCheckedChange = null)
                    },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlezyButton(T.iptv.cancel, onDismiss, style = ButtonStyle.SECONDARY)
            PlezyButton(T.common.save, onApply, style = ButtonStyle.PRIMARY)
        }
    }
}

/** A choice of [options] as a row of buttons, the chosen one filled. */
@Composable
private fun <T> Choice(options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit, busy: Boolean, probe: String, modifier: Modifier = Modifier) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        options.forEachIndexed { index, (value, label) ->
            PlezyButton(
                label,
                { onChoose(value) },
                (if (index == 0) modifier else Modifier).weight(1f).layoutProbe("$probe.$index"),
                style = if (value == chosen) ButtonStyle.PRIMARY else ButtonStyle.SECONDARY,
                enabled = !busy,
            )
        }
    }
}

/**
 * A single-line field keeping its own text from [text] and telling [onText] each change; Enter and Down move focus down.
 * The device's keyboard opens on select, as in the app's other forms. Not editable while [busy].
 */
@Composable
private fun Field(
    text: String,
    label: String,
    hint: String?,
    onText: (String) -> Unit,
    type: KeyboardType,
    probe: String,
    busy: Boolean,
    secure: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val state = remember { TextFieldState(text) }
    val keyboard = rememberKeyboardOnSelect()
    val focusManager = LocalFocusManager.current
    val fieldModifier = modifier
        .fillMaxWidth()
        .then(keyboard.modifier)
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.Enter, Key.NumPadEnter, Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
                else -> false
            }
        }
        .remoteLeavesField(state, keyboard)
        .inViewAboveKeyboard()
        .layoutProbe(probe)
    val options = KeyboardOptions(
        capitalization = KeyboardCapitalization.None,
        autoCorrectEnabled = false,
        keyboardType = type,
        imeAction = ImeAction.Next,
    )
    if (secure) {
        PasswordField(
            state = state,
            label = label,
            modifier = fieldModifier,
            enabled = !busy,
            readOnly = keyboard.readOnly,
            keyboardOptions = options,
            onKeyboardAction = { focusManager.moveFocus(FocusDirection.Down) },
        )
    } else {
        OutlinedTextField(
            state = state,
            modifier = fieldModifier,
            enabled = !busy,
            readOnly = keyboard.readOnly,
            lineLimits = TextFieldLineLimits.SingleLine,
            label = { Text(label) },
            placeholder = hint?.let { { Text(it) } },
            keyboardOptions = options,
            onKeyboardAction = { focusManager.moveFocus(FocusDirection.Down) },
        )
    }
    OnTextChange(state) { onText(it) }
}

/**
 * Plebz: a field for each guide's address, each with a button that takes it out once there are several, and a row that
 * adds another (Plebz 1.x). A new field takes the focus; on a TV the focus moves to a neighbour before a field goes.
 */
@Composable
private fun PlebzGuideFields(store: IptvSourceEditStore, guides: List<IptvGuideField>, busy: Boolean) {
    val tv = LocalAppearance.current.tv
    val requesters = remember { HashMap<Int, FocusRequester>() }
    var added by remember { mutableStateOf(false) }
    guides.forEachIndexed { index, guide ->
        key(guide.id) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(
                    guide.url,
                    if (guides.size == 1) T.iptv.epgUrls else T.plebzIptv.guideNumbered(number = "${index + 1}"),
                    "http://",
                    { store.editGuide(guide.id, it) },
                    KeyboardType.Uri,
                    if (index == 0) "iptv.edit.epg" else "iptv.edit.epg.${index + 1}",
                    busy,
                    modifier = Modifier.weight(1f).focusRequester(requesters.getOrPut(guide.id) { FocusRequester() }),
                )
                if (guides.size > 1) {
                    PlezyIconButton(
                        PlezyIcons.Close,
                        T.plebzIptv.removeGuide,
                        {
                            if (tv) requesters[guides[if (index > 0) index - 1 else 1].id]?.requestFocus()
                            store.removeGuide(guide.id)
                        },
                        // The field's outline starts under the room for its label.
                        Modifier.padding(top = 8.dp).layoutProbe("iptv.edit.epgRemove.${index + 1}"),
                        enabled = !busy,
                    )
                }
            }
        }
    }
    LaunchedEffect(guides.size) {
        if (added) requesters[guides.last().id]?.requestFocus()
        added = false
    }
    GroupRow(
        T.plebzIptv.addGuide,
        onClick = {
            added = true
            store.addGuide()
        },
        modifier = Modifier.layoutProbe("iptv.edit.epgAdd"),
        shape = RoundedCornerShape(16.dp),
        icon = PlezyIcons.Add,
        enabled = !busy,
    )
}

/**
 * Plebz: "Datei vom Gerät oder USB-Stick …" under an M3U source's address: the system's open dialog, or the TV's own
 * file browser where a remote can't work that, for an .m3u or .m3u8 file; the chosen file's name under it once taken.
 */
@Composable
private fun PlebzPlaylistFileRow(store: IptvSourceEditStore, playlistUrl: String, busy: Boolean) {
    if (!store.canPickFile) return
    val platform = LocalPlezyPlatform.current
    val tvFiles = platform.tvFiles
    if (!platform.hasFileDialogs && tvFiles == null) return
    var browsing by remember { mutableStateOf(false) }
    GroupRow(
        T.plebzIptv.pickPlaylistFile,
        onClick = {
            if (platform.hasFileDialogs) {
                platform.openFile(opened = { name, text -> store.pickedFile(name, text) }, failed = { store.pickedFile(null, null) })
            } else {
                browsing = true
            }
        },
        modifier = Modifier.layoutProbe("iptv.edit.playlistFile"),
        shape = RoundedCornerShape(16.dp),
        subtitle = IptvLocalFiles.originalName(playlistUrl)?.let { T.plebzIptv.localPlaylist(name = it) },
        icon = PlezyIcons.Folder,
        enabled = !busy,
    )
    if (browsing && tvFiles != null) {
        PlebzTvFiles(
            TvFileTask.OpenOf(setOf("m3u", "m3u8")),
            tvFiles,
            onSaved = {},
            onOpened = { text ->
                browsing = false
                store.pickedFile("playlist.m3u", text)
            },
            onDismiss = { browsing = false },
        )
    }
}
