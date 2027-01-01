package com.edde746.plezy.ui.livetv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.image.Artwork
import com.edde746.plezy.image.ImageKind
import com.edde746.plezy.livetv.LiveTvChannel
import com.edde746.plezy.livetv.liveTvGroupLabel
import com.edde746.plezy.livetv.liveTvLayoutChannelKey
import com.edde746.plezy.model.ServerId
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.strings.T
import com.edde746.plezy.presentation.livetv.LiveTvAction
import com.edde746.plezy.presentation.livetv.LiveTvActionUi
import com.edde746.plezy.presentation.livetv.LiveTvBody
import com.edde746.plezy.presentation.livetv.LiveTvFocusTarget
import com.edde746.plezy.presentation.livetv.LiveTvMessage
import com.edde746.plezy.presentation.livetv.LiveTvScreenFocus
import com.edde746.plezy.presentation.livetv.LiveTvStore
import com.edde746.plezy.presentation.livetv.LiveTvTab
import com.edde746.plezy.presentation.livetv.LiveTvUiState
import com.edde746.plezy.presentation.livetv.guide.GuideTimeNavItem
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.ui.adaptive.plebzTvArrangement
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.EmptyState
import com.edde746.plezy.ui.components.ErrorState
import com.edde746.plezy.ui.components.FILTER_GAP
import com.edde746.plezy.ui.components.FilterChip
import com.edde746.plezy.ui.components.FittingRow
import com.edde746.plezy.ui.components.HeaderAction
import com.edde746.plezy.ui.components.HeaderScaffold
import com.edde746.plezy.ui.components.compactFilterRow
import com.edde746.plezy.ui.components.LoadingState
import com.edde746.plezy.ui.components.MenuChip
import com.edde746.plezy.ui.components.MenuChoice
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.components.PlezyChip
import com.edde746.plezy.ui.components.TabNavigationEffect
import com.edde746.plezy.ui.components.TimedToast
import com.edde746.plezy.ui.components.use24HourClock
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.navigation.LocalPlebzPlaces
import com.edde746.plezy.ui.navigation.LocalSideNavigation
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalAppearance
import com.edde746.plezy.ui.theme.LocalPlezyDimens

/**
 * Live TV: its header row ([HeaderScaffold]): the tab chips (Guide, What's On, Scheduled), or where they don't fit
 * (phones) one dropdown chip of them, beside them the Guide's time choices (◀, the day, ▶) while the Guide shows, and the
 * selected tab's actions (search, the favourites filter, reorder favourites, re-evaluate rules, refresh) at its end;
 * under it the selected tab. On a phone's narrow window, where the row has no room for the time choices, the Guide
 * shows them on a line of their own above the channels, so the row stays as it is whichever tab shows. A spinner while
 * the channels load, the error with Retry, "No channels" without channels or recordings, and in the Guide the
 * favourites' empty state. Over it the guide search, reorder favourites, a program's details and the snackbar. Focus
 * goes where the store says (the chips, the actions, the tab's content, the side navigation); with the time choices in
 * the row, Right from the last chip and Left from the first action reach them; without a side navigation, focus coming
 * in from outside (a phone's first key after a touch) goes into the tab. Harness names
 * `liveTv.tab.<guide|whatsOn|recordings>`, `liveTv.view`, `liveTv.action.<search|favorites|reorder|rules|refresh>`,
 * `liveTv.showAll`, `liveTv.message`.
 */
@Composable
fun LiveTvScreen(app: AppSession, modifier: Modifier = Modifier) {
    val clock24 = use24HourClock()
    val stores = remember(app) { app.liveTv(Route.LiveTv, clock24) } ?: return
    LaunchedEffect(clock24) { stores.setUse24HourClock(clock24) }
    DisposableEffect(stores) {
        stores.screen.setShown(true)
        onDispose { stores.screen.setShown(false) }
    }
    val store = stores.screen
    val ui by store.state.collectAsState()
    val details by stores.details.collectAsState()
    val whatsOn by stores.whatsOn.state.collectAsState()
    val recordings by stores.recordings.state.collectAsState()
    val artwork = remember(app) { { serverId: String?, path: String?, kind: ImageKind -> app.liveTvArtwork(serverId, path, kind) } }

    // Plebz: observe IPTV settings and manual-refresh counter so Live TV reflects changes immediately.
    val deviceSettings = app.graph.data.deviceSettings
    // Plebz: null until the stored value is read, so a screen built anew (back from the player) doesn't take the
    // default it shows first for a change and load every channel again, which ended the guide's preview.
    val mergeDuplicates by remember(deviceSettings) { deviceSettings.observe(AppSettings.iptvMergeDuplicateChannels) }
        .collectAsState(null as Boolean?)
    val hideCountryPrefix by remember(deviceSettings) { deviceSettings.observe(AppSettings.iptvHideGroupCountryPrefix) }
        .collectAsState(AppSettings.iptvHideGroupCountryPrefix.default)
    val brightenDarkLogos by remember(deviceSettings) { deviceSettings.observe(AppSettings.iptvBrightenDarkLogos) }
        .collectAsState(AppSettings.iptvBrightenDarkLogos.default)
    val guideChannelNames by remember(deviceSettings) { deviceSettings.observe(AppSettings.liveTvGuideChannelNames) }
        .collectAsState(AppSettings.liveTvGuideChannelNames.default)
    val iptvReloadGeneration by app.servers.iptvReloadGeneration.collectAsState()
    // Kept with the screen's saved state, so a screen built anew compares with what its store loaded.
    var lastIptvReloadKey by androidx.compose.runtime.saveable.rememberSaveable(stores) { mutableStateOf<String?>(null) }
    LaunchedEffect(mergeDuplicates, iptvReloadGeneration) {
        val merge = mergeDuplicates ?: return@LaunchedEffect
        val currentKey = "$merge/$iptvReloadGeneration"
        val last = lastIptvReloadKey
        lastIptvReloadKey = currentKey
        if (last != null && last != currentKey) store.retry()
    }
    var groupsOpen by remember { mutableStateOf(false) }
    var renameGroupRequest by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }
    var renameChannelRequest by remember { mutableStateOf<LiveTvChannel?>(null) }
    LaunchedEffect(ui.hasGroups, ui.selectedTab) {
        if (!ui.hasGroups || ui.selectedTab != LiveTvTab.GUIDE) groupsOpen = false
    }

    val tabFocus = remember { FocusRequester() }
    val actionsFocus = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }
    val guideFocus = remember { FocusRequester() }
    // Plebz: back from the full-screen player into the guide's preview, the page takes the cursor again: on the slow
    // box the cleared cursor went nowhere while the page wasn't ready for it (2026-12-18). It asks on each frame until
    // the page holds it, a second and a half at most, and never once the page has it.
    val previewing by app.previewing.collectAsState()
    var screenHasFocus by remember { mutableStateOf(false) }
    val leftPreview = remember { BooleanArray(1) }
    LaunchedEffect(previewing) {
        if (!previewing) {
            leftPreview[0] = true
            return@LaunchedEffect
        }
        // Back from full screen the guide takes the cursor, wherever the player's leaving put it: with the guide kept
        // under the player, Back during the picture's glide left it on "Jetzt" (2026-12-18).
        if (leftPreview[0]) {
            leftPreview[0] = false
            androidx.compose.runtime.withFrameNanos { }
            runCatching { guideFocus.requestFocus() }
        }
        repeat(PREVIEW_FOCUS_FRAMES) {
            if (screenHasFocus) return@LaunchedEffect
            androidx.compose.runtime.withFrameNanos { }
            if (!screenHasFocus) runCatching { guideFocus.requestFocus() }
        }
    }
    val showAllFocus = remember { FocusRequester() }
    val searchResult = remember { FocusRequester() }
    // L1 and R1: the previous or next tab, focus on its chip.
    TabNavigationEffect(ui.tabs.map { it.tab }, ui.selectedTab, enabled = ui.body == LiveTvBody.Tabs) { tab ->
        store.selectTab(tab)
        store.focusTabBar()
    }

    // Focus coming into the screen without a side navigation to come from (a phone's first key after a touch, Up from
    // its bottom bar) goes into the shown tab, as the store's Down from the header row does.
    val side = LocalSideNavigation.current != null
    val enterTab = Modifier.focusProperties {
        onEnter = {
            if (!side && ui.body == LiveTvBody.Tabs) {
                when {
                    ui.selectedTab != LiveTvTab.GUIDE -> contentFocus.requestFocus()
                    ui.guideEmpty != null -> Unit
                    ui.favoritesEmpty != null -> showAllFocus.requestFocus()
                    else -> guideFocus.requestFocus()
                }
            }
        }
    }.focusGroup()
    Box(modifier.fillMaxSize().then(enterTab).onFocusChanged { screenHasFocus = it.hasFocus }) {
        // While the channels load the row already has its loaded form (the Guide's chip, the others joining it): the tab
        // chips (or, where they don't fit, the tab's dropdown chip) and the tab's actions at the row's end; the title in
        // the chips' place when there are no tabs to show (a failure, no channels).
        val tabs = ui.body == LiveTvBody.Tabs || ui.body == LiveTvBody.Loading
        val timeInRow = !compactFilterRow()
        val guideShown = ui.body == LiveTvBody.Tabs && ui.selectedTab == LiveTvTab.GUIDE && ui.guideEmpty == null && ui.favoritesEmpty == null
        val timeBeside = timeInRow && guideShown
        val guide = stores.guide
        // Plebz: TV arrangement uses the place capsule, single-line bare header with clock, and rail sub-rows.
        val plebzTv = LocalAppearance.current.tv && plebzTvArrangement
        // Plebz: a phone's or a tablet's preview band over the guide (Plebz 2.x).
        val showsBand = !plebzTv && plebzGuideShowsBand(app)
        // Plebz: with the band, the group chip stands at the end of the time choices' row, in reach of the thumb (the
        // user's call 2026-12-20).
        val groupByTime = showsBand && !timeInRow && ui.hasGroups && ui.selectedTab == LiveTvTab.GUIDE
        if (!plebzTv) PlebzPreviewFollowsTurn(app, showsBand)
        val bodyContent: @Composable () -> Unit = {
            when (val body = ui.body) {
                LiveTvBody.Loading -> LoadingState()
                is LiveTvBody.Failed -> ErrorState(body.message, onRetry = store::retry, retryLabel = body.retryLabel)
                is LiveTvBody.Empty -> EmptyState(body.message, icon = PlezyIcons.LiveTv)
                LiveTvBody.Tabs -> when (ui.selectedTab) {
                    LiveTvTab.GUIDE -> {
                        val noChannels = ui.guideEmpty
                        val empty = ui.favoritesEmpty
                        if (noChannels != null) {
                            EmptyState(noChannels, icon = PlezyIcons.LiveTv)
                        } else if (empty != null) {
                            var focused by remember { mutableStateOf(false) }
                            EmptyState(empty.hint, title = empty.title, icon = PlezyIcons.StarBorder) {
                                PlezyButton(
                                    empty.actionLabel,
                                    { store.showAllChannels(focused) },
                                    Modifier.focusRequester(showAllFocus).onFocusChanged { focused = it.isFocused }.layoutProbe("liveTv.showAll"),
                                    style = ButtonStyle.PRIMARY,
                                    icon = PlezyIcons.ListAll,
                                )
                            }
                        } else {
                            GuideTab(
                                guide,
                                logo = { artwork(it.serverId, it.thumb, ImageKind.THUMB) },
                                thumb = { artwork(it.serverId, it.thumb, ImageKind.THUMB) },
                                focusRequester = guideFocus,
                                timeChoicesBeside = if (!plebzTv && timeInRow) {
                                    { left ->
                                        if (left) store.focusTabBar() else store.focusActions()
                                    }
                                } else {
                                    null
                                },
                                plebzTv = plebzTv,
                                brightenDarkLogos = brightenDarkLogos,
                                showChannelNames = guideChannelNames,
                                use24HourClock = clock24,
                                isChannelRenamed = { channel ->
                                    liveTvLayoutChannelKey(channel) in ui.channelLayout.channelNames
                                },
                                onRenameChannel = { channel -> renameChannelRequest = channel },
                                onRestoreChannelName = { channel ->
                                    store.setChannelName(liveTvLayoutChannelKey(channel), null)
                                },
                                onHideChannel = { channel ->
                                    store.setChannelHidden(liveTvLayoutChannelKey(channel), hidden = true, notifyName = channel.displayName)
                                },
                                movesAcrossGroups = ui.favoritesShown,
                                band = if (showsBand) ({ airing -> PlebzGuidePreviewBand(app, airing, clock24) }) else null,
                                timeTrailing = if (groupByTime) ({ GroupMenuChip(ui, hideCountryPrefix, store::selectGroup) }) else null,
                            )
                        }
                    }
                    LiveTvTab.WHATS_ON -> WhatsOnTab(stores.whatsOn, artwork, contentFocus)
                    LiveTvTab.RECORDINGS -> RecordingsTab(stores.recordings, contentFocus)
                }
            }
        }
        val places = LocalPlebzPlaces.current
        if (plebzTv) {
            PlebzLiveTvScaffold(
                ui = ui,
                groupsOpen = groupsOpen,
                hideCountryPrefix = hideCountryPrefix,
                onSelectTab = store::selectTab,
                onAction = store::perform,
                onSelectGroup = store::selectGroup,
                onCloseGroups = {
                    groupsOpen = false
                    guideFocus.requestFocus()
                },
                onLeaveGroupsToNav = {
                    groupsOpen = false
                    places?.openNavigation?.invoke()
                },
                onRenameGroup = { key, label, isRenamed ->
                    renameGroupRequest = Triple(key, label, isRenamed)
                },
                onRestoreGroupName = { key ->
                    store.setGroupName(key, null)
                },
                onHideGroup = { key ->
                    store.setGroupHidden(key, hidden = true, notify = true)
                },
                onManageChannels = {
                    groupsOpen = false
                    store.openChannelManagement()
                },
                // Plebz: Up from the guide's top reaches the page's glyphs at the top right; Down comes back.
                actionsFocus = actionsFocus,
                onActionsDown = { guideFocus.requestFocus() },
                content = bodyContent,
            )
        } else {
            HeaderScaffold(
                filters = { padding, measuring ->
                    if (tabs) {
                        Row(Modifier.padding(padding), horizontalArrangement = Arrangement.spacedBy(FILTER_GAP), verticalAlignment = Alignment.CenterVertically) {
                            // Plebz: a lone tab (IPTV alone: the guide) is no choice, so no chip; the group chip takes its
                            // place as the row's first stop.
                            if (ui.tabs.size > 1) {
                                TabChips(ui, store, tabFocus, Modifier, measuring, toTime = if (timeBeside) ({ guide.focusTimeNav(GuideTimeNavItem.EARLIER) }) else null)
                            }
                            if (ui.hasGroups && ui.selectedTab == LiveTvTab.GUIDE && !groupByTime) {
                                GroupMenuChip(ui, hideCountryPrefix, store::selectGroup, if (ui.tabs.size > 1 || measuring) Modifier else Modifier.focusRequester(tabFocus))
                            }
                            // Measured whatever the tab, so the chips and the dropdown don't trade places as the tab changes.
                            if (timeBeside || (measuring && timeInRow)) GuideTimeChoices(guide)
                        }
                    } else {
                        Text(ui.title, Modifier.padding(padding), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                fitted = if (tabs) ({ padding ->
                    TabMenu(
                        ui,
                        store,
                        tabFocus,
                        Modifier.padding(padding),
                        group = if (ui.hasGroups && ui.selectedTab == LiveTvTab.GUIDE && !groupByTime) ({ chip -> GroupMenuChip(ui, hideCountryPrefix, store::selectGroup, chip) }) else null,
                        time = if (timeBeside) ({ GuideTimeChoices(guide) }) else null,
                    )
                }) else null,
                actions = { Actions(ui.actions, store, actionsFocus, fromTime = if (timeBeside) ({ guide.focusTimeNav(GuideTimeNavItem.LATER) }) else null) },
            ) {
                bodyContent()
            }
        }
        Messages(
            listOf(
                ui.message to store::messageShown,
                whatsOn.message to stores.whatsOn::messageShown,
                recordings.message to stores.recordings::messageShown,
            ),
            Modifier.align(Alignment.BottomCenter),
        )
    }

    ui.search?.let { GuideSearchSheet(it, store, searchResult) { serverId, thumb -> artwork(serverId, thumb, ImageKind.THUMB) } }
    ui.reorder?.let { ReorderFavoritesSheet(it, store) { serverId, thumb -> artwork(serverId, thumb, ImageKind.THUMB) } }
    details?.let { ProgramDetailsSheet(it, stores::closeDetails) }
    if (ui.managingChannels) {
        PlebzChannelManagementSheet(
            rawChannels = ui.rawChannels,
            layout = ui.channelLayout,
            hideCountryPrefix = hideCountryPrefix,
            onToggleGroupHidden = { key, hidden -> store.setGroupHidden(key, hidden) },
            onToggleChannelHidden = { key, hidden -> store.setChannelHidden(key, hidden) },
            onRenameGroup = store::setGroupName,
            onRenameChannel = store::setChannelName,
            onReorderGroups = store::setGroupOrder,
            onReorderChannels = store::setChannelOrder,
            onResetAll = store::resetChannelLayout,
            onDismiss = store::closeChannelManagement,
        )
    }
    renameGroupRequest?.let { (groupKey, currentLabel, isRenamed) ->
        PlebzRenameDialog(
            title = T.liveTv.renameGroup,
            label = T.liveTv.groupNameLabel,
            initialValue = currentLabel,
            canRestore = isRenamed,
            probe = "liveTv.renameGroup",
            onSave = { store.setGroupName(groupKey, it) },
            onRestore = { store.setGroupName(groupKey, null) },
            onDismiss = { renameGroupRequest = null },
        )
    }
    renameChannelRequest?.let { channel ->
        val channelKey = liveTvLayoutChannelKey(channel)
        PlebzRenameDialog(
            title = T.liveTv.renameChannel,
            label = T.liveTv.channelNameLabel,
            initialValue = channel.displayName,
            canRestore = channelKey in ui.channelLayout.channelNames,
            probe = "liveTv.renameChannel",
            onSave = { store.setChannelName(channelKey, it) },
            onRestore = { store.setChannelName(channelKey, null) },
            onDismiss = { renameChannelRequest = null },
        )
    }

    val plebzTv = LocalAppearance.current.tv && plebzTvArrangement
    val places = LocalPlebzPlaces.current

    // Focus the store moves: into the tab (down from the chips or the actions), the chips (up from the content), the
    // actions (right from the last chip), the search's first result.
    LaunchedEffect(ui.focus) {
        val target = ui.focus ?: return@LaunchedEffect
        // A tab just selected composes its content first.
        withFrameNanos { }
        val current = store.state.value
        when (target) {
            LiveTvFocusTarget.CONTENT -> when {
                current.selectedTab != LiveTvTab.GUIDE -> contentFocus.requestFocus()
                current.favoritesEmpty != null -> showAllFocus.requestFocus()
                else -> stores.guide.focusContent()
            }
            LiveTvFocusTarget.TAB_BAR -> {
                // Plebz: the TV arrangement's views are in the navigation's card, its commands at the page's top right:
                // Up from the guide goes to those glyphs (the user's call 2026-12-18), the navigation only without any.
                if (plebzTv) {
                    plebzGuideUp(actionsFocus, places)
                } else {
                    // Plebz: without a tab chip or a group chip the row starts with its actions.
                    if (!runCatching { tabFocus.requestFocus() }.getOrDefault(false)) runCatching { actionsFocus.requestFocus() }
                }
            }
            LiveTvFocusTarget.ACTIONS -> if (plebzTv) {
                plebzGuideUp(actionsFocus, places)
            } else {
                actionsFocus.requestFocus()
            }
            LiveTvFocusTarget.SEARCH_RESULT -> searchResult.requestFocus()
        }
        store.focusHandled()
    }
    // Left or Back out of the guide: on Plebz TV with channel groups, open the frosted group column first;
    // otherwise open the side navigation directly.
    val screenFocus by stores.focus.collectAsState()
    val focusManager = LocalFocusManager.current
    val hasRail = LocalSideNavigation.current != null
    LaunchedEffect(screenFocus) {
        if (screenFocus != LiveTvScreenFocus.SIDEBAR) return@LaunchedEffect
        val current = store.state.value
        if (plebzTv && current.hasGroups && current.selectedTab == LiveTvTab.GUIDE && !groupsOpen) {
            groupsOpen = true
        } else {
            val openNav = if (plebzTv) places?.openNavigation else null
            if (openNav != null) {
                openNav()
            } else if (!hasRail || !focusManager.moveFocus(FocusDirection.Left)) {
                focusManager.clearFocus()
            }
        }
        stores.focusHandled()
    }
}

/**
 * Plebz: Up out of the guide's top in the TV arrangement: the page's glyphs at the top right (the user's call
 * 2026-12-18), the navigation only without any. Shared by the page and its focus walk test.
 */
internal fun plebzGuideUp(actionsFocus: FocusRequester, places: com.edde746.plezy.ui.navigation.PlebzPlaces?) {
    if (!runCatching { actionsFocus.requestFocus() }.getOrDefault(false)) places?.openNavigation?.invoke()
}

/** A server's image [path] drawn as [kind]; falls back to a fixed URL for IPTV logos/icons. */
internal fun AppSession.liveTvArtwork(serverId: String?, path: String?, kind: ImageKind): Artwork? {
    if (path.isNullOrBlank()) return null
    // Plebz: IPTV channel logos and XMLTV icons are already absolute URLs and don't need a server client.
    if (path.startsWith("http://") || path.startsWith("https://")) return Artwork.fixed(path)
    return Artwork.of(ServerId.tryParse(serverId)?.let(servers.store::client), path, kind)
}

/**
 * The tab chips, the selected one filled. With a remote or the keyboard Left and Right select the chip they move to (as
 * the tabs' strip does on TV; focus arriving any other way selects nothing), Down goes into the tab, Up (from any chip)
 * to the actions, Right from the last chip to the time choices beside them ([toTime]), else to the actions. [measuring]:
 * composed to be measured only ([HeaderScaffold]).
 */
@Composable
private fun TabChips(ui: LiveTvUiState, store: LiveTvStore, selectedFocus: FocusRequester, modifier: Modifier, measuring: Boolean, toTime: (() -> Unit)?) {
    Row(
        if (measuring) modifier else modifier.onKeyEvent { event -> tabBarKey(event, store) },
        horizontalArrangement = Arrangement.spacedBy(FILTER_GAP),
    ) {
        ui.tabs.forEachIndexed { index, tab ->
            val selected = tab.tab == ui.selectedTab
            val last = index == ui.tabs.lastIndex
            PlezyChip(
                tab.label,
                selected,
                { store.selectTab(tab.tab) },
                if (measuring) {
                    Modifier
                } else {
                    Modifier
                        .then(if (selected) Modifier.focusRequester(selectedFocus) else Modifier)
                        .onKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                            if (event.key == Key.DirectionRight && last) {
                                if (toTime != null) toTime() else store.focusActions()
                                return@onKeyEvent true
                            }
                            if (event.key == Key.DirectionRight) store.selectTab(ui.tabs[index + 1].tab)
                            if (event.key == Key.DirectionLeft && index > 0) store.selectTab(ui.tabs[index - 1].tab)
                            // Focus moves on to that chip as the key's default does.
                            false
                        }
                        .layoutProbe("liveTv.tab.${tab.tab.probe}")
                },
                tab = true,
            )
        }
    }
}

/**
 * The tabs as one dropdown chip naming the selected one, where the chips don't fit (phones), and the Guide's [time]
 * choices beside it where the row holds them; Down goes into the tab, Up to the actions. Harness name `liveTv.view`.
 */
@Composable
private fun TabMenu(
    ui: LiveTvUiState,
    store: LiveTvStore,
    selectedFocus: FocusRequester,
    modifier: Modifier,
    group: (@Composable (Modifier) -> Unit)? = null,
    time: (@Composable () -> Unit)?,
) {
    val selected = ui.tabs.firstOrNull { it.tab == ui.selectedTab } ?: return
    // Plebz: a lone tab (IPTV alone: the guide) is no choice, so no chip; the group chip takes its focus.
    val choice = ui.tabs.size > 1
    FittingRow(modifier.onKeyEvent { event -> tabBarKey(event, store) }) {
        if (choice) {
            MenuChip(
                FilterChip(ui.title, selected.label),
                choices = ui.tabs.map { MenuChoice(it.label, it.tab == ui.selectedTab) },
                onPick = { store.selectTab(ui.tabs[it].tab) },
                probe = "liveTv.view",
                modifier = Modifier.focusRequester(selectedFocus),
            )
        }
        group?.invoke(if (choice) Modifier else Modifier.focusRequester(selectedFocus))
        time?.invoke()
    }
}

/** Plebz: channel group dropdown chip for touch/desktop layouts when IPTV groups are present. */
@Composable
private fun GroupMenuChip(
    ui: LiveTvUiState,
    hideCountryPrefix: Boolean,
    onSelectGroup: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedOption = ui.groups.firstOrNull { it.key == ui.selectedGroup } ?: ui.groups.firstOrNull() ?: return
    val selectedLabel = selectedOption.key?.let { liveTvGroupLabel(it, hideCountryPrefix) } ?: selectedOption.label
    MenuChip(
        FilterChip(T.liveTv.channelGroups, selectedLabel),
        choices = ui.groups.map { option ->
            val label = option.key?.let { liveTvGroupLabel(it, hideCountryPrefix) } ?: option.label
            MenuChoice("$label (${option.count})", option.key == ui.selectedGroup)
        },
        onPick = { index -> ui.groups.getOrNull(index)?.let { onSelectGroup(it.key) } },
        probe = "liveTv.groupMenu",
        modifier = modifier,
    )
}

/** Down from the tab bar into the tab, Up to the actions. */
private fun tabBarKey(event: KeyEvent, store: LiveTvStore): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    when (event.key) {
        Key.DirectionDown -> store.focusContent()
        Key.DirectionUp -> store.focusActions()
        else -> return false
    }
    return true
}

private val LiveTvTab.probe: String
    get() = when (this) {
        LiveTvTab.GUIDE -> "guide"
        LiveTvTab.WHATS_ON -> "whatsOn"
        LiveTvTab.RECORDINGS -> "recordings"
    }

/**
 * The selected tab's actions, at the header row's end; Down from them goes into the tab, Left from the first to the
 * time choices beside the tab chips ([fromTime]) where the row holds them.
 */
@Composable
private fun Actions(actions: List<LiveTvActionUi>, store: LiveTvStore, firstFocus: FocusRequester, fromTime: (() -> Unit)?) {
    Row(
        Modifier.onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown || event.key != Key.DirectionDown || store.state.value.body != LiveTvBody.Tabs) return@onKeyEvent false
            store.focusContent()
            true
        },
        horizontalArrangement = Arrangement.spacedBy(FILTER_GAP),
    ) {
        actions.forEachIndexed { index, action ->
            val (icon, probe) = when (action.action) {
                LiveTvAction.SEARCH -> PlezyIcons.Search to "search"
                LiveTvAction.MANAGE_CHANNELS -> PlezyIcons.Tune to "manage"
                LiveTvAction.FAVORITES_FILTER -> (if (action.active) PlezyIcons.Star else PlezyIcons.StarBorder) to "favorites"
                LiveTvAction.REORDER_FAVORITES -> PlezyIcons.SwapVert to "reorder"
                LiveTvAction.PROCESS_RULES -> PlezyIcons.FlashOn to "rules"
                LiveTvAction.REFRESH -> PlezyIcons.Refresh to "refresh"
            }
            HeaderAction(
                icon,
                action.label,
                { store.perform(action.action) },
                "liveTv.action.$probe",
                if (index == 0) {
                    Modifier.focusRequester(firstFocus).onKeyEvent { event ->
                        if (fromTime == null || event.type != KeyEventType.KeyDown || event.key != Key.DirectionLeft) return@onKeyEvent false
                        fromTime()
                        true
                    }
                } else {
                    Modifier
                },
                selected = if (action.action == LiveTvAction.FAVORITES_FILTER) action.active else null,
                busy = action.busy,
            )
        }
    }
}

/** The stores' snackbars, the first pending one at a time. */
@Composable
private fun Messages(messages: List<Pair<LiveTvMessage?, () -> Unit>>, modifier: Modifier) {
    val (message, shown) = messages.firstOrNull { it.first != null } ?: return
    TimedToast(message!!.text, "liveTv.message", shown, modifier.padding(bottom = LocalPlezyDimens.current.sectionSpacing), isError = message.isError)
}

/** Plebz: the frames the guide asks for the cursor back after the full-screen player ([LiveTvScreen]). */
private const val PREVIEW_FOCUS_FRAMES = 90
