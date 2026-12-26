package com.edde746.plezy.ui.settings

import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.app.PlebzFork
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.FormFactor
import com.edde746.plezy.presentation.navigation.NavigationStacks
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.presentation.navigation.TopLevelDestination
import com.edde746.plezy.presentation.settings.PlebzFullBackupStore
import com.edde746.plezy.presentation.settings.LinkTrailing
import com.edde746.plezy.presentation.settings.PlebzTopic
import com.edde746.plezy.presentation.settings.SettingChecklistRow
import com.edde746.plezy.presentation.settings.SettingChoiceRow
import com.edde746.plezy.presentation.settings.SettingColorRow
import com.edde746.plezy.presentation.settings.SettingLinkRow
import com.edde746.plezy.presentation.settings.SettingNumberRow
import com.edde746.plezy.presentation.settings.SettingOptionRow
import com.edde746.plezy.presentation.settings.SettingRow
import com.edde746.plezy.presentation.settings.SettingsGroup
import com.edde746.plezy.presentation.settings.SettingSliderRow
import com.edde746.plezy.presentation.settings.SettingSlot
import com.edde746.plezy.presentation.settings.SettingSlotRow
import com.edde746.plezy.presentation.settings.SettingTextRow
import com.edde746.plezy.presentation.settings.SettingToggleRow
import com.edde746.plezy.presentation.settings.SettingsEmptyState
import com.edde746.plezy.presentation.settings.SettingsEvent
import com.edde746.plezy.presentation.settings.SettingsPageId
import com.edde746.plezy.presentation.settings.SettingsPageStore
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.adaptive.LocalWindowLayout
import com.edde746.plezy.ui.app.LocalPlezyPlatform
import com.edde746.plezy.ui.app.SaveResult
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.Chevron
import com.edde746.plezy.ui.components.ConfirmDialog
import com.edde746.plezy.ui.components.EmptyState
import com.edde746.plezy.ui.components.GroupRow
import com.edde746.plezy.ui.components.IconButtonStyle
import com.edde746.plezy.ui.components.LoadingState
import com.edde746.plezy.ui.components.LocalPaneRoot
import com.edde746.plezy.ui.components.ModalOverlay
import com.edde746.plezy.ui.components.OverlayActions
import com.edde746.plezy.ui.components.PlebzLoader // Plebz: its loader in place of Material's spinners
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.components.PlezyIconButton
import com.edde746.plezy.ui.components.ScreenHeader
import com.edde746.plezy.ui.components.TimedToast
import com.edde746.plezy.ui.downloads.DownloadLocationOverlay
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.navigation.PLEBZ_RAIL_GLYPH
import com.edde746.plezy.ui.navigation.PlebzRailItem
import com.edde746.plezy.ui.navigation.statusBarOverlap
import com.edde746.plezy.ui.onboarding.PlebzMarkImage
import com.edde746.plezy.ui.onboarding.ProfileAvatar
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.theme.PlezyColors
import com.edde746.plezy.ui.updates.PlatformUpdates
import dev.edde746.focus.FocusMemory
import dev.edde746.focus.RestoreFocus
import dev.edde746.focus.rememberFocus
import dev.edde746.focus.rememberFocusMemory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Settings: the hub ([Route.Settings], the tab's root) or a page pushed over it ([Route.SettingsPage]) of [app]. Row
 * pages draw through one renderer ([RowsPage]); Theme, Custom theme, mpv.conf, External player, Keyboard shortcuts,
 * Logs, Manage libraries and Licenses have screens of their own. On wide windows the hub stays beside the page
 * ([SettingsSplit]).
 */
@Composable
fun SettingsScreen(app: AppSession, route: Route, modifier: Modifier = Modifier) {
    val page = when (route) {
        Route.Settings -> SettingsPageId.HUB
        is Route.SettingsPage -> route.page
        else -> return
    }
    val arg = (route as? Route.SettingsPage)?.arg
    Box(modifier.fillMaxSize()) {
        SettingsSplit(app, route) {
            when (page) {
                SettingsPageId.HUB, SettingsPageId.GENERAL, SettingsPageId.APPEARANCE, SettingsPageId.VIDEO_PLAYBACK,
                SettingsPageId.SUBTITLE_STYLING, SettingsPageId.SUBTITLE_FONT, SettingsPageId.ABOUT, SettingsPageId.ACCOUNT_PREFERENCES,
                // Plebz: Plebz 2.x's topic pages.
                SettingsPageId.PLEBZ_HOME_SCREEN, SettingsPageId.PLEBZ_CARDS, SettingsPageId.PLEBZ_SOUND, SettingsPageId.PLEBZ_PLAYER_HANDLING,
                SettingsPageId.PLEBZ_CONTROLS, SettingsPageId.PLEBZ_CONNECTIONS, SettingsPageId.PLEBZ_LIBRARIES, SettingsPageId.PLEBZ_DOWNLOADS,
                SettingsPageId.PLEBZ_BACKUP, SettingsPageId.PLEBZ_ADVANCED, SettingsPageId.PLEBZ_YEAR_FILTER,
                SettingsPageId.PLEBZ_HARDWARE, SettingsPageId.PLEBZ_TMDB, SettingsPageId.PLEBZ_REMOTE_KEYS,
                -> RowsPage(app, route, page, arg)
                SettingsPageId.THEME -> ThemePickerScreen(app, route)
                SettingsPageId.CUSTOM_THEME -> CustomThemeEditorScreen(app, route)
                SettingsPageId.MPV_CONFIG -> MpvConfigScreen(app, route)
                SettingsPageId.EXTERNAL_PLAYER -> ExternalPlayerScreen(app, route)
                SettingsPageId.KEYBOARD_SHORTCUTS -> KeyboardShortcutsScreen(app, route)
                SettingsPageId.LOGS -> LogsScreen(app, route)
                SettingsPageId.MANAGE_LIBRARIES -> ManageLibrariesPage(app)
                SettingsPageId.LICENSES -> LicensesScreen(app, route, arg)
            }
        }
        SupporterSheetHost(app)
    }
}

/**
 * A settings screen of [route] ([content]): alone on phones, medium windows and TV; on windows at least 840 dp wide (a
 * desktop, a tablet in landscape), with the hub's list kept at the start beside it while the Settings stack shows,
 * as a list and its detail, the hub's row of the open section marked. The hub alone shows General beside its list.
 * A row of the list beside a section replaces that section rather than piling up on it, at once ([swapsSettingsPane]),
 * and the section opened from the list has no back button ([LocalPaneRoot]); a page it opens in turn has. A screen
 * leaving (popped, given way to, its destination left) is drawn as it showed until it is gone ([drawnStack]). Wherever
 * the hub's list shows, so does the download location's dialog its row opens, and its outcome. Harness name
 * `settings.pane`.
 */
@Composable
internal fun SettingsSplit(app: AppSession, route: Route, content: @Composable () -> Unit) {
    val tv = LocalWindowLayout.current.formFactor == FormFactor.TV
    val stack = drawnStack(app, route)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Plebz: on a TV too, as Plebz 2.x's topics beside their page.
        val beside = listBeside(maxWidth, tv, PlebzFork.settingsTopics) && stack.firstOrNull() == Route.Settings
        if (beside) {
            // About a third of the width, so a row's subtitle takes two lines at most where there is room.
            // Plebz: 2.x's topic column on a TV, 27 % of the width.
            // Plebz: wide enough for the longest topic's name on one line ("Poster und Detailseiten").
            val listWidth = if (tv) (maxWidth * 0.29f).coerceIn(260.dp, 360.dp) else (maxWidth * 0.32f).coerceIn(340.dp, 400.dp)
            // Plebz: on a TV only a topic's own page is the pane's first: one opened from the first topic's page beside
            // the hub alone (Design) lies at the same place on the stack, and Back closes it.
            val paneRoot = route == Route.Settings || stack.getOrNull(1) == route && (!tv || route.isPlebzTopic())
            if (tv) {
                PlebzTvSplit(app, route, listWidth, paneRoot, content)
            } else {
                Row(Modifier.fillMaxSize()) {
                    // Focus comes to the list on the hub alone, to the section once one is open.
                    Box(Modifier.width(listWidth).fillMaxHeight()) { RowsPage(app, Route.Settings, SettingsPageId.HUB, null, beside = true, restore = route == Route.Settings) }
                    Box(Modifier.weight(1f).fillMaxHeight().layoutProbe("settings.pane", reportsFocus = false)) {
                        CompositionLocalProvider(LocalPaneRoot provides paneRoot) {
                            if (route == Route.Settings) DefaultPane(app) else content()
                        }
                    }
                }
            }
        } else {
            content()
        }
        if (beside || route == Route.Settings) {
            app.downloadLocation?.let { DownloadLocationOverlay(it, Modifier.align(Alignment.BottomCenter).padding(24.dp)) }
        }
    }
}

/** The narrowest window that keeps the hub's list beside a section. */
private val SplitWidth = 840.dp

/**
 * Screens [width] wide keep the hub's list beside the Settings stack's pages ([SettingsSplit]); on TV only with Plebz
 * 2.x's topics ([plebzTopics]), whose column always stands beside its page there.
 */
internal fun listBeside(width: Dp, tv: Boolean, plebzTopics: Boolean = false): Boolean = if (tv) plebzTopics else width >= SplitWidth

/**
 * Beside the hub's list ([listBeside]), the screens [to] take the place of [from] at once, as a list's detail changes
 * with no transition: both are the hub alone or one screen opened from its list (a section, Services, the profiles,
 * a connection), drawn in the pane ([SettingsSplit]). A page pushed over a section, and anything leaving Settings,
 * moves as any screen does.
 */
internal fun swapsSettingsPane(from: List<Route>, to: List<Route>): Boolean = from.paneRoot() && to.paneRoot()

private fun List<Route>.paneRoot(): Boolean =
    size <= 2 && first() == Route.Settings && last().let { TopLevelDestination.owner(it) == TopLevelDestination.SETTINGS || it is Route.ProfilePicker }

/** Plebz: this is the page a topic of the settings' column opens ([PlebzTopic]), not one opened from such a page. */
private fun Route.isPlebzTopic(): Boolean = plebzTopicOf(this) != null

/** Plebz: the topic whose own page [route] is, else null. */
internal fun plebzTopicOf(route: Route): PlebzTopic? = when (route) {
    is Route.SettingsPage -> if (route.arg == null) PlebzTopic.ofPage(route.page) else null
    Route.IptvSources -> PlebzTopic.IPTV
    Route.Services -> PlebzTopic.SERVICES
    else -> null
}

/**
 * Plebz: the settings with a topic's page beside their column on a TV: the destination's main screen to the viewer,
 * though the topic lies on the stack over it. Back goes on to the navigation, as from any main screen.
 */
internal fun List<Route>.showsPlebzTopic(): Boolean =
    PlebzFork.settingsTopics && size == 2 && first() == Route.Settings && last().isPlebzTopic()

/**
 * The stack [route]'s screen is drawn on: the one holding it ([NavigationStacks.stackOf]), shown or not; once it is on
 * none (popped, given way to: it animates out), the last that held it, so the screen leaves as it showed rather than as
 * a page pushed over another.
 */
@Composable
private fun drawnStack(app: AppSession, route: Route): List<Route> {
    val stacks by app.navigator.stacks.collectAsState()
    val held = remember(route) { HeldStack() }
    return (stacks.stackOf(route) ?: held.routes ?: stacks.current).also { held.routes = it }
}

/** The stack a screen was last drawn on ([drawnStack]). */
private class HeldStack {
    var routes: List<Route>? = null
}

/**
 * The hub's row that opened the section beside it ([SettingsSplit]) and where the hub's list there is scrolled, kept
 * with the hub: each screen of the Settings stack draws the list anew.
 */
internal class HubSelection {
    var id by mutableStateOf<String?>(HubGeneral)
    var firstItem = 0
    var firstItemOffset = 0

    // Plebz: the TV's topic column ([PlebzTvSplit]).

    /** The last item whole in view with the list scrolled to [firstItem]. */
    var lastItem = Int.MAX_VALUE

    /** The cursor is in the page beside the column; until then the page takes none. */
    var inPane by mutableStateOf(false)

    /** The user is sending the cursor from the page to the column (Left, Back); else a cursor landing there fell. */
    var leaving = false

    /** The cursor is being put on the topic on show ([focusTopic]): the column's own way in leaves it alone. */
    var sending = false

    /** The topic row the cursor is on in the column. */
    var focusedRow by mutableStateOf<String?>(null)

    /**
     * The drawn column (its focus memory) one of whose topic rows holds the cursor, null when none does. The column
     * drawn anew takes the cursor before the old one hears that it lost it: only the holder itself lets go.
     */
    var heldBy: Any? = null

    /**
     * The page beside the column changes while the cursor rests on [focusedRow]: the column is drawn anew with it, and
     * the new column's row takes the cursor in the frame it comes, drawn with it till then, so no frame shows the
     * column without the cursor (it flickered as the cursor walked the topics).
     */
    var keepCursor = false

    /** The cursor goes into the page beside the column as soon as it can take it ([enter]). */
    var enterPending = false

    /** Asks for the cursor in the page: at once when it shows, else as it comes. */
    var enterRequest by mutableStateOf(0)

    /** How many times the column was drawn anew: each has a focus memory of its own. */
    var columns = 0

    /** The settings shown at their root: the first topic, whose page is the one beside the column there. */
    fun startAnew() {
        if (id == HubGeneral || awaitingPage) return
        id = HubGeneral
        focusedRow = null
        inPane = false
        keepCursor = false
        firstItem = 0
        firstItemOffset = 0
    }

    /** [topic]'s page came without its row: the row is the one on show, and the cursor goes there. */
    fun standOn(topic: PlebzTopic) {
        if (id == topic.rowId) return
        id = topic.rowId
        focusedRow = null
        inPane = false
        awaitingPage = true
    }

    fun enter() {
        keepCursor = false
        enterPending = true
        enterRequest++
    }

    /** Puts the cursor on the topic on show in the column (its rows' focus memory); null while no column shows. */
    var focusTopic: (() -> Unit)? = null

    /** A topic was picked whose page has not come yet. */
    var awaitingPage = false

    /** Shows the page of the topic row given at once, as resting on it would; null while no column shows. */
    var showTopic: ((String) -> Unit)? = null
}

/** The hub's selection, kept with the hub ([HubSelection]). */
@Composable
internal fun hubSelection(app: AppSession): HubSelection? = retainedStore(app, Route.Settings, "settings.selection", ::HubSelection) {}

/**
 * The stores of the row pages ([RowPages]) the hub's list beside them opened, each made and loaded before its page takes
 * the pane ([prepare]), so the page shows its rows from its first frame rather than its loading state; the page takes
 * its store as it shows ([take]). Kept with the hub, which releases those never taken.
 */
private class PreparedPages {
    private val stores = HashMap<Route, SettingsPageStore>()

    /** Makes [route]'s store and waits, at most [PREPARE_MILLIS], until it has loaded; nothing for a page shown already. */
    suspend fun prepare(app: AppSession, route: Route.SettingsPage) {
        if (route.page !in RowPages || route in app.navigator.backStack.value) return
        val store = app.settings.page(route.page, route.arg)
        stores.put(route, store)?.release()
        withTimeoutOrNull(PREPARE_MILLIS) { store.state.first { !it.loading } }
    }

    fun take(route: Route): SettingsPageStore? = stores.remove(route)

    fun release() {
        stores.values.forEach { it.release() }
        stores.clear()
    }
}

@Composable
private fun preparedPages(app: AppSession): PreparedPages =
    checkNotNull(retainedStore(app, Route.Settings, "settings.prepared", ::PreparedPages, PreparedPages::release))

/** The pages drawn from rows, besides the hub ([RowsPage]). */
private val RowPages = setOf(
    SettingsPageId.GENERAL, SettingsPageId.APPEARANCE, SettingsPageId.VIDEO_PLAYBACK, SettingsPageId.SUBTITLE_STYLING,
    SettingsPageId.SUBTITLE_FONT, SettingsPageId.ABOUT, SettingsPageId.ACCOUNT_PREFERENCES,
    // Plebz
    SettingsPageId.PLEBZ_HOME_SCREEN, SettingsPageId.PLEBZ_CARDS, SettingsPageId.PLEBZ_SOUND, SettingsPageId.PLEBZ_PLAYER_HANDLING,
    SettingsPageId.PLEBZ_CONTROLS, SettingsPageId.PLEBZ_CONNECTIONS, SettingsPageId.PLEBZ_LIBRARIES, SettingsPageId.PLEBZ_DOWNLOADS,
    SettingsPageId.PLEBZ_BACKUP, SettingsPageId.PLEBZ_ADVANCED, SettingsPageId.PLEBZ_YEAR_FILTER,
    SettingsPageId.PLEBZ_HARDWARE, SettingsPageId.PLEBZ_TMDB, SettingsPageId.PLEBZ_REMOTE_KEYS,
)

/** The longest a section waits to load before it shows anyway (its loading state: a real wait, an account's preferences). */
private const val PREPARE_MILLIS = 300L

/** The hub's General row: the section shown beside the hub before any is opened. Plebz: 2.x's first topic. */
private val HubGeneral get() = if (PlebzFork.settingsTopics) PlebzTopic.APPEARANCE.rowId else "general"

/** General beside the hub before a section is opened: its own store, released when the pane goes. */
@Composable
internal fun DefaultPane(app: AppSession, restore: Boolean = false) {
    // Plebz: 2.x's first topic.
    val page = if (PlebzFork.settingsTopics) SettingsPageId.APPEARANCE else SettingsPageId.GENERAL
    val store = remember(app) { app.settings.page(page, null) }
    DisposableEffect(store) { onDispose { store.release() } }
    RowsPageContent(app, Route.Settings, page, store, beside = false, restore = restore)
}

/**
 * The running profile at the top of the hub: its avatar and name over Switch Profile, the whole card the button that
 * opens the profile picker through [place] (the hub's Manage profiles row opens it too, to manage them). Nothing before
 * a profile is active. Harness name `settings.profile.switch`.
 */
@Composable
private fun ProfileCard(app: AppSession, place: (show: () -> Unit) -> Unit, modifier: Modifier = Modifier) {
    val active = app.userMenu.state.collectAsState().value.active ?: return
    GroupRow(
        active.name,
        onClick = { place { app.navigator.navigate(Route.ProfilePicker(required = false)) } },
        modifier = modifier.layoutProbe("settings.profile.switch"),
        subtitle = T.screens.switchProfile,
        leading = { ProfileAvatar(active.name, active.avatarUrl, 48.dp, locked = active.locked) },
        trailing = { Chevron() },
    )
}

/**
 * The store [create] makes for [route], kept while the route is on a stack ([com.edde746.plezy.presentation.navigation.PlezyNavigator.retain])
 * and released by [release] once it leaves; null while the route is on none (it animates out).
 */
@Composable
internal fun <S : Any> retainedStore(app: AppSession, route: Route, key: String, create: () -> S, release: (S) -> Unit): S? =
    remember(route) { app.navigator.retain(route, key, create, release) }

/** Calls [onResumed] each time [route] shows again after something covered it: back from a page, the tab shown again. */
@Composable
internal fun ResumeOnReturn(app: AppSession, route: Route, onResumed: () -> Unit) {
    val current by rememberUpdatedState(onResumed)
    LaunchedEffect(route) {
        app.navigator.covered(route).drop(1).filter { !it }.collect { current() }
    }
}

/** The one-off messages a settings page shows at its foot ([SettingsEvent.Message]), one at a time. */
@Stable
internal class SettingsToasts {
    var current by mutableStateOf<SettingsEvent.Message?>(null)

    fun show(message: SettingsEvent.Message) {
        current = message
    }
}

/** A settings page of [app] ([SettingsPageFrame]); Back pops it unless [onBack] says otherwise (null: no back button). */
@Composable
internal fun SettingsPageFrame(
    title: String,
    app: AppSession,
    hub: Boolean,
    toasts: SettingsToasts,
    onBack: (() -> Unit)? = { app.navigator.back() },
    modifier: Modifier = Modifier,
    actions: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null,
    scrolled: () -> Boolean = { false },
    content: @Composable ColumnScope.() -> Unit,
) = SettingsPageFrame(title, hub, toasts, onBack, modifier, actions, scrolled, content)

/**
 * A settings page: a pushed page's pinned title with a back button beside it running [onBack]; the hub, a top-level
 * screen, has no title (the selected navigation item names it), only its [actions] at the end of a row below the status
 * bar. Then [content] and the page's [toasts] at its foot; [modifier] on the whole page. Harness names:
 * `settings.title`, `settings.toast`.
 */
@Composable
internal fun SettingsPageFrame(
    title: String,
    hub: Boolean,
    toasts: SettingsToasts,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null,
    scrolled: () -> Boolean = { false },
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (hub) {
                Row(
                    Modifier.fillMaxWidth().padding(start = LocalPlezyDimens.current.screenPadding, end = LocalPlezyDimens.current.screenPadding, top = statusBarOverlap + 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) { actions?.invoke(this) }
            } else {
                // Plebz: the settings' first page with its title is a top-level screen on a phone, under the status
                // bar: its heading starts below it (0 on a pushed page).
                ScreenHeader(title, Modifier.padding(top = statusBarOverlap).layoutProbe("settings.title", reportsFocus = false), onBack = onBack, actions = actions, scrolled = scrolled)
            }
            content()
        }
        toasts.current?.let { message ->
            TimedToast(
                message.text,
                "settings.toast",
                onShown = { if (toasts.current === message) toasts.current = null },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = LocalPlezyDimens.current.sectionSpacing),
            )
        }
    }
}

/**
 * A page drawn from rows ([SettingsPageId.rows]) of [route], its store kept with the route ([RowsPageContent]), the one
 * made for it ahead if any ([PreparedPages]); [beside]: the hub's list beside a section ([SettingsSplit]).
 */
@Composable
internal fun RowsPage(app: AppSession, route: Route, id: SettingsPageId, arg: String?, beside: Boolean = false, restore: Boolean = true) {
    val prepared = preparedPages(app)
    val store = retainedStore(app, route, "settings.page", { prepared.take(route) ?: app.settings.page(id, arg) }, SettingsPageStore::release) ?: return
    RowsPageContent(app, route, id, store, beside, restore = restore)
}

/**
 * A page drawn from rows of [store]: its groups as grouped lists, each row bound to its store by id; the hub starts
 * with the profile ([ProfileCard]). The store's events act here (pages pushed, questions asked, files saved and opened,
 * messages, links); the hub's list [beside] a section opens a page in that section's place, made ready first
 * ([PreparedPages]), marks the row that opened it (none for the profile's buttons) and stays scrolled where it was
 * through the sections it opens. Focus comes back to the row that had it last when the page shows again (the tab
 * re-entered, back from a page), else to the first row; the title takes none.
 */
@Composable
internal fun RowsPageContent(app: AppSession, route: Route, id: SettingsPageId?, store: SettingsPageStore, beside: Boolean, restore: Boolean) {
    val state by store.state.collectAsState()
    val toasts = remember { SettingsToasts() }
    val dialogs = remember { SettingsDialogs() }
    val selection = if (beside) hubSelection(app) else null
    // Plebz: the TV's topic column beside its page ([PlebzTvSplit]).
    val tvColumn = selection != null && PlebzFork.settingsTopics && LocalWindowLayout.current.formFactor == FormFactor.TV
    // Plebz: the column's cursor comes back to the topic on show, never to the one this screen's column had it on last:
    // each column drawn has a memory of its own, not the one saved with the screen.
    val drawn = if (tvColumn && selection != null) remember { selection.columns++ } else 0
    val memory = key(drawn) { rememberFocusMemory() }
    if (tvColumn && selection != null) {
        PlebzTopicPreview(selection, store)
        DisposableEffect(selection, memory) {
            val focusTopic: () -> Unit = {
                selection.sending = true
                selection.id?.let(memory::focus)
                selection.sending = false
            }
            val showTopic: (String) -> Unit = { row ->
                selection.awaitingPage = true
                selection.id = row
                store.activate(row)
            }
            selection.focusTopic = focusTopic
            selection.showTopic = showTopic
            // Plebz: a topic with a screen of its own draws the column anew while the old one still fades out; the old
            // one leaving last must not take the new one's hooks with it (Left from the page then found no topic and
            // the column's first row took the cursor).
            onDispose {
                if (selection.focusTopic === focusTopic) selection.focusTopic = null
                if (selection.showTopic === showTopic) selection.showTopic = null
            }
        }
    }
    val stack = drawnStack(app, route)
    val place: (show: () -> Unit) -> Unit = if (beside) {
        { show ->
            // The section beside the list gives way to the next one. Plebz: it leaves once the next one is there, and not
            // at all when that is the section on show (OK on its topic): popped and opened again in one go, the screen
            // stayed drawn on a store already released, whose switches did nothing (box, 2026-12-23).
            val before = app.navigator.backStack.value
            show()
            val now = app.navigator.backStack.value
            if (now != before) before.drop(1).filter { it != now.last() }.forEach(app.navigator::remove)
        }
    } else {
        { show -> show() }
    }
    val prepared = preparedPages(app)
    SettingsEvents(app, store.events, toasts, dialogs, store, place, prepare = if (beside) { page -> prepared.prepare(app, page) } else null)
    ResumeOnReturn(app, route, store::resumed)
    val shown = state.groups.map { group -> group to group.rows.filter { it !is SettingSlotRow || slotShown(it.slot, app) } }
    val list = if (selection != null) {
        remember {
            // Plebz: the column drawn anew while the cursor walks down: the row it is on lies in view from the first frame,
            // or no row could take the cursor there (the old column was still scrolling to it).
            val row = if (tvColumn && selection.keepCursor) shown.itemIndexOf(selection.focusedRow) else null
            val short = if (row == null) 0 else row - selection.lastItem
            if (short > 0) LazyListState(selection.firstItem + short) else LazyListState(selection.firstItem, selection.firstItemOffset)
        }
    } else {
        rememberLazyListState()
    }
    if (selection != null) {
        LaunchedEffect(list) {
            snapshotFlow {
                val layout = list.layoutInfo
                val last = layout.visibleItemsInfo.lastOrNull { it.offset + it.size <= layout.viewportEndOffset }?.index
                Triple(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, last)
            }.collect { (item, offset, last) ->
                selection.firstItem = item
                selection.firstItemOffset = offset
                if (last != null) selection.lastItem = last
            }
        }
    }
    // Plebz: the topics' list is titled, as 2.x's column; it has no way back of its own.
    val plebzHub = PlebzFork.settingsTopics && id == SettingsPageId.HUB
    SettingsPageFrame(
        state.title, app, hub = id == SettingsPageId.HUB && !plebzHub, toasts,
        onBack = if (plebzHub) null else { { app.navigator.back() } },
        scrolled = { list.canScrollBackward },
    ) {
        val empty = state.empty
        when {
            state.loading -> LoadingState()
            empty != null -> EmptyState(empty.body ?: "", title = empty.title, icon = empty.icon.vector) {
                empty.retryLabel?.let { PlezyButton(it, { store.activate(SettingsEmptyState.RETRY_ID) }, Modifier.layoutProbe("settings.retry"), style = ButtonStyle.PRIMARY) }
            }
            else -> SettingsList(state = list) {
                if (id == SettingsPageId.HUB && !plebzHub) {
                    item(key = "profile") {
                        val card: (show: () -> Unit) -> Unit = { show ->
                            place {
                                selection?.id = null
                                show()
                            }
                        }
                        ProfileCard(app, card, Modifier.padding(bottom = 4.dp))
                    }
                }
                state.header?.let { header -> item(key = "header") { if (id == SettingsPageId.ABOUT) AboutHeader(header) else SettingsNote(header) } }
                for ((group, rows) in shown) {
                    settingsGroup(
                        group.id,
                        group.header,
                        rows.map { row ->
                            SettingsItem(row.id) { shape ->
                                // Plebz: the TV's topic column is a list as the side navigation's (Plebz 2.x's), not cards.
                                if (tvColumn && row is SettingLinkRow) {
                                    PlebzTopicRow(
                                        row,
                                        // The plate goes with the cursor, not with the page that follows it a moment
                                        // later: else two rows are marked between the two moves, and the column flickers.
                                        selected = row.id == (selection?.focusedRow ?: selection?.id),
                                        selection = selection,
                                        modifier = Modifier
                                            .rememberFocus(memory, row.id)
                                            .onFocusChanged {
                                                if (it.isFocused) {
                                                    selection?.focusedRow = row.id
                                                    selection?.heldBy = memory
                                                } else if (selection?.focusedRow == row.id && selection.heldBy === memory) {
                                                    selection.heldBy = null
                                                }
                                            },
                                    ) {
                                        selection?.id = row.id
                                        selection?.enter()
                                        store.activate(row.id)
                                    }
                                    return@SettingsItem
                                }
                                SettingRowItem(
                                    row, store, shape, memory, onOpen = { dialogs.row = it },
                                    selected = selection != null && row.id == (if (stack.size > 1) selection.id else HubGeneral),
                                    beside = selection != null,
                                    onActivated = {
                                        selection?.id = row.id
                                        // Plebz: OK on a topic goes into its page once it shows.
                                        if (tvColumn) selection?.enter()
                                    },
                                    modifier = if (tvColumn) Modifier.onFocusChanged { if (it.isFocused) selection?.focusedRow = row.id } else Modifier,
                                ) { slot, slotShape, slotModifier -> SettingSlotContent(slot.slot, app, slotShape, toasts, slotModifier) }
                            }
                        },
                        group.footer,
                    )
                }
            }
        }
    }
    // Plebz: the TV's topic column comes back to the topic on show, its memory being the screen's, which each page beside it draws anew.
    if (restore) RestoreFocus(memory, ready = !state.loading, fallback = (if (tvColumn) selection?.id else null) ?: firstFocusRow(shown.map { (_, rows) -> rows }))
    SettingsDialogsContent(dialogs, app, store, toasts)
    // Plebz: the full backup's dialogs, over the page that holds its row (one at a time, beside the hub too).
    if (state.groups.any { group -> group.rows.any { it.id == PlebzFullBackupStore.ROW_ID } }) PlebzFullBackupDialogs(app.plebzBackup, toasts)
}

/** Plebz: where the row [id] stands in the list of these groups ([settingsGroup]: a heading or a gap before each, a note after). */
private fun List<Pair<SettingsGroup, List<SettingRow>>>.itemIndexOf(id: String?): Int? {
    var index = 0
    for ((group, rows) in this) {
        if (rows.isEmpty()) continue
        val at = rows.indexOfFirst { it.id == id }
        if (at >= 0) return index + 1 + at
        index += 1 + rows.size + if (group.footer != null) 1 else 0
    }
    return null
}

/**
 * The row a settings page focuses when no row had focus before: its first, past the Support Plezy offer that heads the
 * hub (a press there opens a purchase or a donation page, not a setting).
 */
internal fun firstFocusRow(groups: List<List<SettingRow>>): String? =
    groups.firstNotNullOfOrNull { rows -> rows.firstOrNull { !(it is SettingSlotRow && it.slot == SettingSlot.SUPPORTER) }?.id }

/**
 * The dialogs a settings page's events open ([SettingsEvents]): a question, a text field, a found update, an uploaded
 * log; and the overlay of the row ([row]: a number, text, checklist or colour row) the user opened. That one is kept
 * with the page, not in the row, so it stays open while its row leaves the list: the keyboard it raises shrinks the
 * window, and a row low on the page scrolls out of the shorter list.
 */
@Stable
internal class SettingsDialogs {
    var confirm by mutableStateOf<SettingsEvent.Confirm?>(null)
    var editText by mutableStateOf<SettingTextRow?>(null)
    var update by mutableStateOf<SettingsEvent.UpdateAvailable?>(null)
    var uploaded by mutableStateOf<String?>(null)
    var row by mutableStateOf<SettingRow?>(null)

    /** Plebz: the TV's own file browser, open to save or open the settings file ([PlebzTvFiles]). */
    var tvFiles by mutableStateOf<TvFileTask?>(null)
}

/**
 * Acts on a settings store's [events]: opens pages and other features' screens, each shown through [place] (beside the
 * hub's list: in the place of the section open there) once [prepare] has made a page ready, opens [dialogs], saves and
 * opens files through the platform's dialogs for [store] (where the platform has none, nothing opens), clears the image
 * caches, shows messages in [toasts] and opens links.
 */
@Composable
internal fun SettingsEvents(
    app: AppSession,
    events: Flow<SettingsEvent>,
    toasts: SettingsToasts,
    dialogs: SettingsDialogs,
    store: SettingsPageStore?,
    place: (show: () -> Unit) -> Unit = { show -> show() },
    prepare: (suspend (Route.SettingsPage) -> Unit)? = null,
) {
    val platform = LocalPlezyPlatform.current
    val images = LocalPlatformContext.current
    val placer by rememberUpdatedState(place)
    val preparer by rememberUpdatedState(prepare)
    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                is SettingsEvent.Open -> {
                    val route = Route.SettingsPage(event.page, event.arg)
                    preparer?.invoke(route)
                    placer { app.navigator.navigate(route) }
                }
                is SettingsEvent.OpenExternal -> openExternal(event.target, app, placer)
                is SettingsEvent.Confirm -> dialogs.confirm = event
                is SettingsEvent.EditText -> dialogs.editText = event.row
                is SettingsEvent.SaveFile -> if (platform.hasFileDialogs) {
                    platform.saveFile(event.fileName, event.bytes.decodeToString()) { result ->
                        store?.exported(result == SaveResult.SAVED, if (result == SaveResult.FAILED) T.settings.saveFailed else null)
                    }
                } else if (platform.tvFiles != null) {
                    // Plebz: a TV saves through its own file browser.
                    dialogs.tvFiles = TvFileTask.Save(event.fileName, event.bytes.decodeToString())
                } else {
                    store?.exported(false)
                }
                SettingsEvent.OpenFile -> if (platform.hasFileDialogs) {
                    platform.openFile(
                        opened = { _, text -> store?.imported(text.encodeToByteArray()) },
                        failed = { toasts.show(SettingsEvent.Message(T.settings.importSettingsInvalidFile, error = true)) },
                    )
                } else if (platform.tvFiles != null) {
                    dialogs.tvFiles = TvFileTask.Open
                } else {
                    store?.imported(null)
                }
                SettingsEvent.OpenFontFile -> if (platform.hasFileDialogs) {
                    platform.openFont(
                        opened = { bytes -> store?.imported(bytes) },
                        failed = { toasts.show(SettingsEvent.Message(T.subtitlingStyling.notAFont, error = true)) },
                    )
                } else {
                    store?.imported(null)
                }
                SettingsEvent.ClearImageCache -> {
                    val loader = SingletonImageLoader.get(images)
                    loader.memoryCache?.clear()
                    withContext(Dispatchers.Default) { loader.diskCache?.clear() }
                }
                is SettingsEvent.Message -> toasts.show(event)
                is SettingsEvent.OpenUrl -> app.openUrl(event.url)
                is SettingsEvent.UpdateAvailable -> dialogs.update = event
                SettingsEvent.NativeUpdateCheck -> platform.updates?.let { updates -> launch { checkInstaller(updates, toasts) } }
                // Plebz
                SettingsEvent.PlebzWhatsNew -> platform.updates?.let { updates ->
                    launch { if (!updates.plebz.showWhatsNew()) toasts.show(SettingsEvent.Message(T.plebzUpdates.whatsNewEmpty)) }
                }
                is SettingsEvent.PlebzUpdateFound -> platform.updates?.plebz?.offer(event.update)
                SettingsEvent.PlebzSetupAgain -> app.plebzSetup.runAgain()
                is SettingsEvent.LogsUploaded -> dialogs.uploaded = event.id
            }
        }
    }
}

/** The installer updater's check the user asked for: its dialog when the feed has an update, else a message. */
private suspend fun checkInstaller(updates: PlatformUpdates, toasts: SettingsToasts) {
    val found = try {
        updates.checkInstallerNow()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("settings", e) { "the installer updater's check failed" }
        toasts.show(SettingsEvent.Message(T.update.checkFailed, error = true))
        return
    }
    if (!found) toasts.show(SettingsEvent.Message(T.update.latestVersion))
}

/** The dialogs [dialogs] has open, acting on [store] (a question confirmed, a text stored, a row's value set). */
@Composable
internal fun SettingsDialogsContent(dialogs: SettingsDialogs, app: AppSession, store: SettingsPageStore?, toasts: SettingsToasts? = null) {
    dialogs.confirm?.let { question ->
        ConfirmDialog(
            question.title,
            question.message,
            question.confirmLabel,
            onConfirm = {
                dialogs.confirm = null
                store?.confirm(question.id)
            },
            onCancel = { dialogs.confirm = null },
            probe = "settings.confirm",
            destructive = question.destructive,
            confirmProbe = "settings.confirm.ok",
        )
    }
    dialogs.editText?.let { row ->
        TextOverlay(row, onSave = { store?.submitText(row.id, it) }, onReset = { store?.resetText(row.id) }, onDismiss = { dialogs.editText = null })
    }
    dialogs.update?.let { found -> UpdateDialog(found, app, onDismiss = { dialogs.update = null }) }
    dialogs.uploaded?.let { id -> UploadedDialog(id, onDismiss = { dialogs.uploaded = null }) }
    val row = dialogs.row
    if (row != null && store != null) RowOverlay(row, store, close = { dialogs.row = null })
    // Plebz: the TV's own file browser for the backup.
    val tvTask = dialogs.tvFiles
    val tvFiles = LocalPlezyPlatform.current.tvFiles
    if (tvTask != null && tvFiles != null) {
        PlebzTvFiles(
            tvTask,
            tvFiles,
            onSaved = { file ->
                dialogs.tvFiles = null
                store?.exported(file != null, if (file == null) T.settings.saveFailed else null)
            },
            onOpened = { text ->
                dialogs.tvFiles = null
                if (text != null) store?.imported(text.encodeToByteArray()) else toasts?.show(SettingsEvent.Message(T.settings.importSettingsInvalidFile, error = true))
            },
            onDismiss = {
                dialogs.tvFiles = null
                if (tvTask is TvFileTask.Save) store?.exported(false)
            },
        )
    }
}

/** The overlay a number, checklist, text or colour row opens, storing through [store]; [close] ends it. */
@Composable
private fun RowOverlay(row: SettingRow, store: SettingsPageStore, close: () -> Unit) {
    when (row) {
        is SettingNumberRow -> NumberOverlay(row, onSave = { store.setNumber(row.id, it) }, validate = { store.checkNumber(row.id, it) }, onDismiss = close)
        is SettingChecklistRow -> ChecklistSheet(row, onSave = { store.setChecked(row.id, it) }, onDismiss = close)
        is SettingTextRow -> TextOverlay(
            row,
            onSave = { store.submitText(row.id, it) },
            onReset = { store.resetText(row.id) },
            onDismiss = close,
            validate = { store.checkText(row.id, it) },
        )
        is SettingColorRow -> ColorSheet(row, onSave = { store.setColor(row.id, it) }, onDismiss = close)
        else -> Unit
    }
}

/** A found update: its version and notes, Close, and View Release (its page) where it has one. */
@Composable
private fun UpdateDialog(found: SettingsEvent.UpdateAvailable, app: AppSession, onDismiss: () -> Unit) {
    ModalOverlay(T.settings.updateAvailable, onDismiss) {
        Text(T.update.versionAvailable(found.version), style = MaterialTheme.typography.bodyLarge)
        found.notes?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = PlezyColors.TextMuted) }
        OverlayActions {
            PlezyButton(T.common.close, onDismiss, style = ButtonStyle.TEXT)
            found.url?.let { url ->
                PlezyButton(
                    T.update.viewRelease,
                    {
                        onDismiss()
                        app.openUrl(url)
                    },
                    style = ButtonStyle.PRIMARY,
                )
            }
        }
    }
}

/** The About page's head: the app's name over the store's [header] (its version, then what it is), centred. */
@Composable
private fun AboutHeader(header: String) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 16.dp).layoutProbe("settings.about.header", reportsFocus = false),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Plebz: its own mark and name in place of Plezy's.
        PlebzMarkImage(80.dp)
        Text(T.app.title, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
        for (line in header.lines()) {
            Text(line, style = MaterialTheme.typography.bodyMedium, color = PlezyColors.TextMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/** The log was uploaded: its id, to quote in a report, with Copy. Harness names: `settings.uploaded.<id|copy>`. */
@Composable
private fun UploadedDialog(id: String, onDismiss: () -> Unit) {
    val platform = LocalPlezyPlatform.current
    ModalOverlay(T.messages.logsUploaded, onDismiss) {
        Text(T.messages.logId, style = MaterialTheme.typography.bodyMedium, color = PlezyColors.TextMuted)
        Text(id, Modifier.layoutProbe("settings.uploaded.id"), style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace))
        OverlayActions {
            PlezyButton(T.common.close, onDismiss, style = ButtonStyle.TEXT)
            PlezyButton(T.deepLinks.copy, { platform.setClipboardText(id) }, Modifier.layoutProbe("settings.uploaded.copy"), style = ButtonStyle.PRIMARY, icon = SettingSymbols.ContentCopy)
        }
    }
}

/**
 * One row of a row page, bound to [store] by its id, in [shape] (its place in its group), its focus kept in [memory]
 * under its id; a slot row is drawn by [slot]. A number, checklist, text or colour row hands itself to [onOpen], which
 * shows its overlay outside the list ([SettingsDialogs.row]). A link row that is [selected] is marked (the hub's row of
 * the section shown beside it) and tells [onActivated] as it acts; [beside] (the hub's list beside a section, a third of
 * the width) gives its subtitle two lines. Harness name: `settings.row.<id>`.
 */
@Composable
internal fun SettingRowItem(
    row: SettingRow,
    store: SettingsPageStore,
    shape: Shape,
    memory: FocusMemory,
    onOpen: (SettingRow) -> Unit,
    selected: Boolean = false,
    beside: Boolean = false,
    onActivated: () -> Unit = {},
    // Plebz: the TV's topic column follows the cursor on its rows.
    modifier: Modifier = Modifier,
    slot: @Composable (SettingSlotRow, Shape, Modifier) -> Unit,
) {
    val probe = "settings.row.${row.id}"
    val focus = modifier.rememberFocus(memory, row.id)
    // Plebz: under Light's dark ground every kind of row a card in the page's dark colours, focused with a light
    // contour rather than the focus fill (the user's call 2026-12-17).
    val island = com.edde746.plezy.ui.theme.LocalPlebzIslandColors.current
    val page = com.edde746.plezy.ui.theme.LocalPlezyColors.current
    val ring = page.text.takeIf { island != null && island !== page }
    androidx.compose.runtime.CompositionLocalProvider(com.edde746.plezy.ui.components.LocalPlebzRingFocus provides ring) { when (row) {
        is SettingToggleRow -> SettingToggleItem(row, { store.toggle(row.id, it) }, shape, focus.layoutProbe(probe))
        is SettingChoiceRow -> SettingChoiceItem(row, { store.choose(row.id, it) }, probe, shape, focus)
        is SettingNumberRow -> OverlayRow(row, shape, focus.layoutProbe(probe), subtitle = row.subtitle, onOpen = onOpen, value = row.trailingValue)
        is SettingSliderRow -> SliderItem(row, { store.setSlider(row.id, it) }, shape, focus, probe)
        is SettingLinkRow -> LinkItem(row, {
            if (row.trailing == LinkTrailing.CHEVRON) onActivated()
            store.activate(row.id)
        }, shape, focus.layoutProbe(probe), selected, beside)
        is SettingChecklistRow -> OverlayRow(row, shape, focus.layoutProbe(probe), subtitle = row.subtitle, onOpen = onOpen, value = row.trailingValue)
        is SettingTextRow -> OverlayRow(row, shape, focus.layoutProbe(probe), subtitle = row.subtitle, onOpen = onOpen, value = row.trailingValue, monospace = row.monospace)
        is SettingColorRow -> OverlayRow(row, shape, focus.layoutProbe(probe), subtitle = row.hex, onOpen = onOpen, trailing = { ColorDot(parseHex(row.hex), 28) })
        is SettingOptionRow -> OptionItem(row, { store.activate(row.id) }, { store.remove(row.id) }, shape, focus.layoutProbe(probe), probe)
        is SettingSlotRow -> slot(row, shape, focus.layoutProbe(probe))
    } }
}

/**
 * A row that opens its overlay ([onOpen]): its title, [subtitle] ([monospace]: a pattern's), [value] and a chevron, or
 * [trailing].
 */
@Composable
private fun OverlayRow(
    row: SettingRow,
    shape: Shape,
    modifier: Modifier,
    subtitle: String?,
    onOpen: (SettingRow) -> Unit,
    value: String? = null,
    monospace: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    GroupRow(
        row.title, onClick = { onOpen(row) }, modifier = modifier, shape = shape, subtitle = subtitle, value = value, icon = row.icon?.vector,
        subtitleMonospace = monospace,
        trailing = { if (trailing != null) trailing() else Chevron() },
    )
}

/**
 * A row that acts when activated: its icon (the warning colour when [SettingLinkRow.accent]), title, the setting's
 * value beside it while short ([SettingLinkRow.trailingValue]), subtitle (at most [SettingLinkRow.subtitleLines] lines)
 * and a chevron, an external-link mark or nothing at its end; while [SettingLinkRow.busy] a spinner there, and a click
 * does nothing.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LinkItem(row: SettingLinkRow, onActivate: () -> Unit, shape: Shape, modifier: Modifier, selected: Boolean, beside: Boolean) {
    val trailing: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = when {
        row.busy -> { { PlebzLoader(Modifier.size(20.dp), color = LocalContentColor.current) } }
        row.trailing == LinkTrailing.CHEVRON -> { { Chevron() } }
        row.trailing == LinkTrailing.EXTERNAL -> { { Icon(PlezyIcons.OpenInNew, contentDescription = null, tint = PlezyColors.MutedContent) } }
        else -> null
    }
    GroupRow(
        row.title,
        onClick = { if (!row.busy) onActivate() },
        modifier = modifier,
        shape = shape,
        subtitle = row.subtitle,
        value = row.trailingValue,
        valueBeside = row.valueBeside,
        icon = row.icon?.vector,
        enabled = row.enabled,
        selected = selected,
        destructive = row.destructive,
        // Plebz: a waiting update's symbol in the signal accent (the text's ink unless "Farbige Symbole"), never amber.
        iconTint = if (row.accent) com.edde746.plezy.ui.theme.LocalPlebzSignalAccent.current else null,
        subtitleLines = if (beside) maxOf(row.subtitleLines, 2) else row.subtitleLines,
        trailing = trailing,
    )
}

/**
 * One value of a list ([SettingOptionRow]): its title and subtitle, a check while it is the chosen one (a click picks
 * it), and with [SettingOptionRow.removeLabel] a Delete button at its end, inside the row ([onRemove]). Harness name of
 * the button: `[probe].remove`.
 */
@Composable
private fun OptionItem(row: SettingOptionRow, onPick: () -> Unit, onRemove: () -> Unit, shape: Shape, modifier: Modifier, probe: String) {
    val remove = row.removeLabel
    GroupRow(
        row.title,
        onClick = onPick,
        modifier = modifier.semantics { selected = row.selected },
        shape = shape,
        subtitle = row.subtitle,
        icon = row.icon?.vector,
        trailing = if (row.selected || remove != null) {
            {
                if (row.selected) Icon(PlezyIcons.Check, contentDescription = null, Modifier.size(22.dp))
                if (remove != null) PlezyIconButton(SettingSymbols.Delete, remove, onRemove, Modifier.layoutProbe("$probe.remove"), style = IconButtonStyle.PLAIN)
            }
        } else {
            null
        },
    )
}

/** The warning colour: an update waiting. */

/**
 * A continuous setting: the row's title and value over a slider (the D-pad's left and right move it), its end labels
 * under it. Every move writes. Harness name: `[probe]` on the slider.
 */
@Composable
private fun SliderItem(row: SettingSliderRow, onChange: (Double) -> Unit, shape: Shape, focus: Modifier, probe: String) {
    // The slider follows the finger at once; the store's value, once written, replaces it.
    var value by remember(row.value) { mutableFloatStateOf(row.value.toFloat()) }
    // Plebz: on a TV the row takes the focus fill like every other row; the slider's own cue could hardly be seen.
    var focused by remember { mutableStateOf(false) }
    val colors = com.edde746.plezy.ui.theme.LocalPlezyColors.current
    val lit = focused && LocalPlezyDimens.current.focusGrows
    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides if (lit) colors.onFocusFill(true) else androidx.compose.material3.LocalContentColor.current) {
        RowSurface(shape, fill = if (lit) colors.focusFill(true) else PlezyColors.SurfaceHigh) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RowHeading(row.title, null, row.icon?.vector, Modifier.weight(1f))
                row.valueLabel?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = PlezyColors.MutedContent) }
            }
            PlezySlider(
                value,
                {
                    value = it
                    onChange(it.toDouble())
                },
                row.min.toFloat()..row.max.toFloat(),
                steps = (row.steps - 1).coerceAtLeast(0),
                label = row.title,
                modifier = focus.layoutProbe(probe).onFocusChanged { focused = it.isFocused },
                onFill = lit,
            )
            if (row.startLabel != null || row.endLabel != null) {
                Row {
                    Text(row.startLabel.orEmpty(), style = MaterialTheme.typography.bodySmall, color = PlezyColors.MutedContent, modifier = Modifier.weight(1f))
                    Text(row.endLabel.orEmpty(), style = MaterialTheme.typography.bodySmall, color = PlezyColors.MutedContent)
                }
            }
        }
    }

}

/** A row that isn't one control: the grouped row's fill in [shape], [content] inside its padding. */
@Composable
private fun RowSurface(shape: Shape, modifier: Modifier = Modifier, fill: androidx.compose.ui.graphics.Color = PlezyColors.SurfaceHigh, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().background(fill, shape).padding(horizontal = 16.dp, vertical = 12.dp), content = content)
}

/** A row's icon, title and subtitle, as [GroupRow] lays them out. */
@Composable
private fun RowHeading(title: String, subtitle: String?, icon: androidx.compose.ui.graphics.vector.ImageVector?, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        icon?.let { Icon(it, contentDescription = null, Modifier.size(22.dp), tint = PlezyColors.MutedContent) }
        RowText(title, subtitle)
    }
}

/**
 * Plebz: a topic of the TV's settings column, drawn as the side navigation's rows (Plebz 2.x's column): its glyph and
 * name on one line, the topic on show on a plate and bold, focus the white capsule. Harness name: `settings.row.<id>`.
 */
@Composable
private fun PlebzTopicRow(row: SettingLinkRow, selected: Boolean, selection: HubSelection?, modifier: Modifier, onClick: () -> Unit) {
    // The column drawn anew beside a new page: the row the cursor rested on takes it in the frame it comes
    // ([HubSelection.keepCursor]), drawn with it until then.
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val keep = selection != null && selection.keepCursor && row.id == selection.focusedRow && !focused &&
        !selection.inPane && !selection.enterPending
    if (keep) {
        SideEffect {
            if (!selection.keepCursor || selection.inPane || selection.enterPending) return@SideEffect
            if (runCatching { requester.requestFocus() }.getOrDefault(false)) selection.keepCursor = false
        }
    }
    PlebzRailItem(
        row.title,
        "settings.row.${row.id}",
        icon = { tint -> row.icon?.vector?.let { Icon(it, contentDescription = null, Modifier.size(PLEBZ_RAIL_GLYPH), tint = tint) } },
        selected = selected,
        named = true,
        modifier = modifier.focusRequester(requester).onFocusChanged { focused = it.isFocused },
        cursor = keep,
        onClick = onClick,
    )
}
