package com.edde746.plezy.presentation.settings

import com.edde746.plezy.app.AppGraph
import com.edde746.plezy.servers.childScope
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * Plebz: the settings as Plebz 2.x orders them — topics in three groups (look and playback, content, the app), each a
 * page of its own. The hub lists the topics ([PlebzSettingsHub]); a topic's page takes its rows from Plezy's pages by
 * row id ([PlebzTopicPage]), so every row keeps Plezy's own logic, gates and texts and only the order is 2.x's.
 * Rows 2.x leaves out (Watch Together, sign-out, the app icon, settings 2.x pins to their defaults) are not picked.
 */
enum class PlebzTopic(
    val id: String,
    val group: PlebzTopicGroup,
    val icon: SettingIcon,
    /** The settings page it opens; null for [external]. */
    val page: SettingsPageId?,
    /** Another screen of the app it opens (IPTV, Services). */
    val external: ExternalTarget? = null,
) {
    APPEARANCE("appearance", PlebzTopicGroup.LOOK, SettingIcon.PALETTE, SettingsPageId.APPEARANCE),
    HOME_SCREEN("home", PlebzTopicGroup.LOOK, SettingIcon.HOME, SettingsPageId.PLEBZ_HOME_SCREEN),
    CARDS("cards", PlebzTopicGroup.LOOK, SettingIcon.GRID, SettingsPageId.PLEBZ_CARDS),
    PLAYBACK("playback", PlebzTopicGroup.LOOK, SettingIcon.PLAY_CIRCLE, SettingsPageId.VIDEO_PLAYBACK),
    SOUND("sound", PlebzTopicGroup.LOOK, SettingIcon.AUDIO, SettingsPageId.PLEBZ_SOUND),
    PLAYER_HANDLING("player_handling", PlebzTopicGroup.LOOK, SettingIcon.SKIP_NEXT, SettingsPageId.PLEBZ_PLAYER_HANDLING),
    CONTROLS("controls", PlebzTopicGroup.LOOK, SettingIcon.GAMEPAD, SettingsPageId.PLEBZ_CONTROLS),
    CONNECTIONS("connections", PlebzTopicGroup.CONTENT, SettingIcon.DNS, SettingsPageId.PLEBZ_CONNECTIONS),
    IPTV("iptv", PlebzTopicGroup.CONTENT, SettingIcon.LIVE_TV, null, ExternalTarget.IPTV),
    SERVICES("services", PlebzTopicGroup.CONTENT, SettingIcon.SYNC, null, ExternalTarget.SERVICES),
    LIBRARIES("libraries", PlebzTopicGroup.CONTENT, SettingIcon.VIDEO_LIBRARY, SettingsPageId.PLEBZ_LIBRARIES),
    DOWNLOADS("downloads", PlebzTopicGroup.CONTENT, SettingIcon.DOWNLOAD, SettingsPageId.PLEBZ_DOWNLOADS),
    GENERAL("general", PlebzTopicGroup.APP, SettingIcon.TUNE, SettingsPageId.GENERAL),
    BACKUP("backup", PlebzTopicGroup.APP, SettingIcon.SAVE, SettingsPageId.PLEBZ_BACKUP),
    ADVANCED("advanced", PlebzTopicGroup.APP, SettingIcon.MEMORY, SettingsPageId.PLEBZ_ADVANCED),
    ABOUT("about", PlebzTopicGroup.APP, SettingIcon.INFO, SettingsPageId.ABOUT),
    ;

    /** The row id of the topic on the hub. */
    val rowId: String get() = "topic.$id"

    val title: String
        get() = when (this) {
            APPEARANCE -> T.settings.appearance
            HOME_SCREEN -> T.settings.homeScreen
            CARDS -> T.plebzSettings.cards
            PLAYBACK -> T.settings.player
            SOUND -> T.plebzSettings.sound
            PLAYER_HANDLING -> T.plebzSettings.playerHandling
            CONTROLS -> T.settings.controls
            CONNECTIONS -> T.plebzSettings.serversAndProfiles
            IPTV -> T.iptv.liveTvTitle
            SERVICES -> T.settings.services
            LIBRARIES -> T.plebzSettings.libraries
            DOWNLOADS -> T.settings.downloads
            GENERAL -> T.settings.general
            BACKUP -> T.settings.backup
            ADVANCED -> T.settings.advanced
            ABOUT -> T.settings.about
        }

    companion object {
        fun ofPage(page: SettingsPageId): PlebzTopic? = entries.firstOrNull { it.page == page }
    }
}

enum class PlebzTopicGroup {
    LOOK,
    CONTENT,
    APP,
    ;

    val title: String
        get() = when (this) {
            LOOK -> T.plebzSettings.groupLook
            CONTENT -> T.plebzSettings.groupContent
            APP -> T.plebzSettings.groupApp
        }
}

/**
 * Plebz: the hub as a list of the topics ([PlebzTopic]) in their groups, each row opening its page; a topic that would
 * show no rows here is left out (Backup without the system's file dialogs, Libraries before any library, Downloads on
 * an Apple TV). The UIs show it as the column beside the topic on show
 * ([com.edde746.plezy.presentation.navigation.Route.Settings]), or as a list of its own on a phone.
 */
internal class PlebzSettingsHub(
    graph: AppGraph,
    private val session: SettingsSession,
    private val facts: StateFlow<SettingsFacts>,
    parentScope: CoroutineScope,
) : RowPageStore(graph.data.deviceSettings, parentScope, { T.settings.title }) {
    private var hasLibraries = session.hasLibraries.value

    init {
        follow(facts) {}
        follow(session.hasLibraries) { hasLibraries = it }
        start(emptyList())
    }

    override fun build(rows: Rows): List<SettingsGroup> = PlebzTopicGroup.entries.map { group ->
        SettingsGroup(
            "plebz_${group.name.lowercase()}",
            group.title,
            PlebzTopic.entries.filter { it.group == group && shown(it) }.map { topic ->
                rows.link(topic.rowId, topic.title, null, topic.icon) {
                    val page = topic.page
                    emit(if (page != null) SettingsEvent.Open(page) else SettingsEvent.OpenExternal(checkNotNull(topic.external)))
                }
            },
        )
    }

    private fun shown(topic: PlebzTopic): Boolean {
        val facts = facts.value
        return when (topic) {
            PlebzTopic.LIBRARIES -> hasLibraries
            PlebzTopic.DOWNLOADS -> !facts.appleTv
            PlebzTopic.BACKUP -> facts.hasFileDialogs
            else -> true
        }
    }
}

/**
 * Where a [PlebzTopicPage] takes a row from: the row [id] of one of its sources, shown only where [shown] says so
 * (2.x leaves some rows out on a TV); with [prefix], every row whose id starts with it (one row per remembered sender).
 */
internal data class TopicPick(val id: String, val prefix: Boolean = false, val shown: (SettingsFacts) -> Boolean = { true })

/** One group of a [PlebzTopicPage]: its [header] (null: none), the [picks] in order, and a [footer]. */
internal data class TopicGroup(val id: String, val header: String?, val picks: List<TopicPick>, val footer: String? = null)

/**
 * Plebz: a topic's page made of other pages' rows: the [sources] (Plezy's own stores) run as they always do, and this
 * page shows the rows its [layout] picks from them, in its order and groups. Every intent goes to the source that
 * shows the row; their events come through as theirs (a confirmation, a text dialog and a file go back to the source
 * that asked). A group none of whose rows show is left out.
 */
internal class PlebzTopicPage(
    private val title: () -> String,
    private val sources: List<SettingsPageStore>,
    private val facts: StateFlow<SettingsFacts>,
    private val layout: () -> List<TopicGroup>,
    parentScope: CoroutineScope,
) : SettingsPageStore {
    private val scope = parentScope.childScope()
    private val mutableState = MutableStateFlow(SettingsPageUiState(title(), emptyList(), loading = true))
    override val state: StateFlow<SettingsPageUiState> = mutableState.asStateFlow()

    private val mutableEvents = Channel<SettingsEvent>(Channel.BUFFERED)
    override val events: Flow<SettingsEvent> = mutableEvents.receiveAsFlow()

    /** The source of each row on show, by row id. */
    private var owners: Map<String, SettingsPageStore> = emptyMap()

    /** The source that asked a question, a text or a file, by the question's id or the row's ("file" for a file). */
    private val askers = HashMap<String, SettingsPageStore>()

    init {
        scope.launch {
            combine(sources.map { it.state }) { it.toList() }.collect { states -> compose(states) }
        }
        for (source in sources) {
            scope.launch {
                source.events.collect { event ->
                    when (event) {
                        is SettingsEvent.Confirm -> askers[event.id] = source
                        is SettingsEvent.EditText -> askers[event.row.id] = source
                        is SettingsEvent.SaveFile, SettingsEvent.OpenFile, SettingsEvent.OpenFontFile -> askers[FILE] = source
                        else -> Unit
                    }
                    mutableEvents.send(event)
                }
            }
        }
        // The layout reads the facts (rows 2.x leaves out on a TV): follow them as the sources do.
        scope.launch { facts.collect { compose(sources.map { it.state.value }) } }
    }

    private fun compose(states: List<SettingsPageUiState>) {
        val rows = LinkedHashMap<String, Pair<SettingRow, SettingsPageStore>>()
        states.forEachIndexed { index, state ->
            for (group in state.groups) for (row in group.rows) rows.putIfAbsent(row.id, row to sources[index])
        }
        val facts = facts.value
        val owners = HashMap<String, SettingsPageStore>()
        val groups = layout().mapNotNull { group ->
            val picked = group.picks.filter { it.shown(facts) }.flatMap { pick ->
                if (pick.prefix) rows.filterKeys { it.startsWith(pick.id) }.values.toList() else listOfNotNull(rows[pick.id])
            }
            picked.forEach { (row, source) -> owners[row.id] = source }
            if (picked.isEmpty()) null else SettingsGroup(group.id, group.header, picked.map { it.first }, group.footer)
        }
        this.owners = owners
        mutableState.value = SettingsPageUiState(title(), groups, loading = states.any { it.loading })
    }

    private fun owner(id: String): SettingsPageStore? = owners[id]

    override fun toggle(id: String, checked: Boolean) {
        owner(id)?.toggle(id, checked)
    }

    override fun choose(id: String, optionId: String) {
        owner(id)?.choose(id, optionId)
    }

    override fun setNumber(id: String, text: String): String? = owner(id)?.setNumber(id, text)

    override fun checkNumber(id: String, text: String): String? = owner(id)?.checkNumber(id, text)

    override fun setSlider(id: String, value: Double) {
        owner(id)?.setSlider(id, value)
    }

    override fun setChecked(id: String, checkedIds: List<String>) {
        owner(id)?.setChecked(id, checkedIds)
    }

    override fun submitText(id: String, text: String): String? = (askers[id] ?: owner(id))?.submitText(id, text)

    override fun checkText(id: String, text: String): String? = (askers[id] ?: owner(id))?.checkText(id, text)

    override fun resetText(id: String): String? = (askers[id] ?: owner(id))?.resetText(id)

    override fun setColor(id: String, hex: String) {
        owner(id)?.setColor(id, hex)
    }

    override fun activate(id: String) {
        owner(id)?.activate(id)
    }

    override fun remove(id: String) {
        owner(id)?.remove(id)
    }

    override fun confirm(id: String) {
        askers.remove(id)?.confirm(id)
    }

    override fun exported(saved: Boolean, error: String?) {
        askers.remove(FILE)?.exported(saved, error)
    }

    override fun imported(bytes: ByteArray?) {
        askers.remove(FILE)?.imported(bytes)
    }

    override fun resumed() = sources.forEach { it.resumed() }

    override fun release() {
        scope.cancel()
        mutableEvents.close()
        sources.forEach { it.release() }
    }

    private companion object {
        const val FILE = "file"
    }
}

/**
 * The rows of each Plebz topic page, in 2.x's order, by the ids Plezy's pages give them ([HubPage], [AppearancePage],
 * [VideoPlaybackPage]).
 */
internal object PlebzTopicLayouts {
    private fun pick(vararg ids: String) = ids.map { TopicPick(it) }

    /** A row 2.x shows only outside the TV layout. */
    private fun notOnTv(id: String) = TopicPick(id) { !it.tv }

    fun appearance(): List<TopicGroup> = listOf(
        // Plebz: Monochrom's coloured symbols and their colour belong to the theme.
        TopicGroup(
            "display",
            T.settings.display,
            pick(AppearancePage.THEME, AppearancePage.DARK_GROUND, AppearancePage.LIGHT_DETAIL_PAGES, AppearancePage.GREY_ARTWORK, AppearancePage.START_INTRO, AppearancePage.COLOURED_SYMBOLS, AppearancePage.SYMBOL_ACCENT, PlebzRowsPage.ULTRA_BLUR, AppearancePage.VISUAL_EFFECTS),
        ),
        TopicGroup(
            "saver",
            T.plebzSaver.title,
            pick(AppearancePage.SAVER, AppearancePage.SAVER_MINUTES, AppearancePage.SAVER_SHOWS, AppearancePage.SAVER_NIGHT, AppearancePage.SAVER_NOW, AppearancePage.SAVER_DEVICE),
        ),
        TopicGroup(
            "navigation",
            T.settings.navigation,
            pick(AppearancePage.SHOW_EXPLORE_TAB, AppearancePage.LAYOUT_MODE, AppearancePage.ALWAYS_KEEP_SIDEBAR_OPEN) +
                notOnTv(AppearancePage.GROUP_LIBRARIES_BY_SERVER) +
                pick(AppearancePage.SHOW_NAV_BAR_LABELS, AppearancePage.SHOW_UNWATCHED_COUNT),
        ),
    )

    fun homeScreen(): List<TopicGroup> = listOf(
        TopicGroup(
            "home",
            null,
            pick(
                AppearancePage.CONTINUE_WATCHING_ACTION, PlebzRowsPage.CONTINUE_WATCHING_POSTER_MODE, AppearancePage.EPISODE_ACTION,
                PlebzRowsPage.LIVE_NOW_ROW, PlebzRowsPage.RECOMMENDATIONS_ROW, PlebzRowsPage.RECOMMENDATIONS_SOURCE, PlebzRowsPage.RESET_RECOMMENDATIONS, PlebzRowsPage.FRIENDS_ROW,
                PlebzRowsPage.FRIENDS_PAGE, PlebzRowsPage.SEASON_ROW, PlebzRowsPage.PLEX_CURATED, PlebzRowsPage.BRAND_ROWS, PlebzRowsPage.BRAND_ROWS_PICK, PlebzRowsPage.BRAND_ROWS_POSITION,
            ),
        ),
    )

    fun general(): List<TopicGroup> = listOf(
        TopicGroup("language", T.settings.languageAndRegion, pick(GeneralPage.LANGUAGE)),
        TopicGroup(
            "startup",
            T.settings.startup,
            pick(GeneralPage.STARTUP_SECTION, GeneralPage.REQUIRE_PROFILE_SELECTION, GeneralPage.FORCE_TV_MODE),
        ),
        TopicGroup("window", T.settings.window, pick(GeneralPage.START_IN_FULLSCREEN)),
        TopicGroup("input", T.plebzSettings.input, pick(PlebzRowsPage.BACK_TO_ROW_START)),
    )

    fun cards(): List<TopicGroup> = listOf(
        TopicGroup(
            "library",
            T.settings.libraryAndCards,
            listOf(
                // The switch first: Left on a slider moves it instead of going back to the topics.
                TopicPick(AppearancePage.COVER_TITLES), TopicPick(AppearancePage.COVER_SIZE),
                notOnTv(AppearancePage.VIEW_MODE), notOnTv(AppearancePage.LIBRARY_DENSITY), notOnTv(AppearancePage.GRID_SPACING),
                TopicPick(AppearancePage.EPISODE_POSTER_MODE), notOnTv(AppearancePage.SHOW_EPISODE_NUMBER),
            ) + pick(
                AppearancePage.SHOW_SEASON_POSTERS, AppearancePage.HIDE_SPOILERS, AppearancePage.SHOW_WATCHED_INDICATORS,
                PlebzRowsPage.SEERR_EPISODE_FACTS, AppearancePage.SHOW_PLAYLISTS_TAB, AppearancePage.SHOW_GROUPING_BUTTON,
            ),
        ),
    )

    fun playback(): List<TopicGroup> = listOf(
        TopicGroup("player", null, pick(VideoPlaybackPage.EXTERNAL_PLAYER, VideoPlaybackPage.DEFAULT_SHADER, VideoPlaybackPage.AUTO_PIP)),
        TopicGroup(
            "video",
            T.settings.videoAndDisplay,
            pick(
                VideoPlaybackPage.MATCH_FRAME_RATE, VideoPlaybackPage.MATCH_RESOLUTION, VideoPlaybackPage.MATCH_REFRESH_RATE,
                VideoPlaybackPage.MATCH_DYNAMIC_RANGE, VideoPlaybackPage.HDR, VideoPlaybackPage.HDR_TONE_MAPPING,
                VideoPlaybackPage.DISABLE_DOLBY_VISION, VideoPlaybackPage.DV_CONVERSION, VideoPlaybackPage.DEINTERLACE,
            ),
        ),
        TopicGroup(
            "quality",
            T.settings.quality,
            pick(VideoPlaybackPage.DEFAULT_QUALITY, VideoPlaybackPage.CELLULAR_QUALITY, VideoPlaybackPage.VIDEO_CODECS, VideoPlaybackPage.MUSIC_QUALITY, PlebzRowsPage.BEST_COPY),
        ),
        TopicGroup(
            "advanced",
            T.settings.advanced,
            pick(VideoPlaybackPage.MPV_CONFIG, VideoPlaybackPage.HARDWARE_DECODING, VideoPlaybackPage.BUFFER_SIZE, VideoPlaybackPage.DISPLAY_SWITCH_DELAY, VideoPlaybackPage.HDR_SDR_CONVERSION),
        ),
    )

    fun sound(): List<TopicGroup> = listOf(
        TopicGroup(
            "audio",
            T.settings.audio,
            pick(VideoPlaybackPage.AUDIO_PASSTHROUGH, VideoPlaybackPage.AUDIO_CHANNELS, VideoPlaybackPage.CENTER_BOOST, VideoPlaybackPage.MAX_VOLUME),
        ),
        TopicGroup("subtitles", T.settings.subtitles, pick(VideoPlaybackPage.SUBTITLE_STYLING, VideoPlaybackPage.REPLAY_CAPTIONS)),
    )

    fun playerHandling(): List<TopicGroup> = listOf(
        TopicGroup(
            "seek",
            T.settings.seekAndTiming,
            pick(VideoPlaybackPage.SEEK_SMALL, VideoPlaybackPage.SEEK_LARGE, VideoPlaybackPage.REWIND_ON_RESUME, VideoPlaybackPage.SLEEP_TIMER),
        ),
        TopicGroup(
            "auto_play",
            T.settings.autoPlayAndSkip,
            pick(
                VideoPlaybackPage.AUTO_PLAY_NEXT, VideoPlaybackPage.SHUFFLE_FROM_BEGINNING, VideoPlaybackPage.PLAY_NEXT_COUNTDOWN,
                VideoPlaybackPage.END_OF_EPISODE, VideoPlaybackPage.END_CARD_BACK_FROM, VideoPlaybackPage.SKIP_INTRO, VideoPlaybackPage.SKIP_CREDITS,
                VideoPlaybackPage.WEB_SKIP_MARKERS, VideoPlaybackPage.FORCE_MARKER_FALLBACK,
                VideoPlaybackPage.AUTO_SKIP_DELAY,
            ) + notOnTv(VideoPlaybackPage.INTRO_PATTERN) + notOnTv(VideoPlaybackPage.CREDITS_PATTERN),
        ),
        TopicGroup(
            "behavior",
            T.settings.behavior,
            pick(
                VideoPlaybackPage.FOLLOW_SERVER_TRACKS, VideoPlaybackPage.SPECIALS_ORDERING, VideoPlaybackPage.CLICK_TOGGLES_PLAYBACK,
                VideoPlaybackPage.EXIT_FULLSCREEN_ON_CLOSE,
            ),
        ),
        // Plebz: the remote's colour keys (TV only; Plebz 2.x's remote keys page).
        TopicGroup(
            "remote",
            T.plebzSettings.remoteKeys,
            pick(
                VideoPlaybackPage.REMOTE_KEYS_OVERVIEW,
                *com.edde746.plezy.input.RemoteColourKey.entries.map(VideoPlaybackPage::remoteKeyRow).toTypedArray(),
            ),
            footer = T.plebzSettings.remoteKeysFooter,
        ),
        TopicGroup(
            "gestures",
            T.settings.gestures,
            pick(VideoPlaybackPage.BRIGHTNESS_SWIPE, VideoPlaybackPage.REMEMBER_BRIGHTNESS, VideoPlaybackPage.VOLUME_SWIPE, VideoPlaybackPage.PINCH_TO_ZOOM),
        ),
        TopicGroup(
            "remember",
            T.settings.rememberPlayerChanges,
            pick(
                VideoPlaybackPage.PLAYBACK_SPEED_SCOPE, VideoPlaybackPage.SHADER_SCOPE, VideoPlaybackPage.BOX_FIT_SCOPE,
                VideoPlaybackPage.ZOOM_SCOPE, VideoPlaybackPage.SYNC_SCOPE,
            ),
            footer = T.settings.rememberPlayerChangesDescription,
        ),
    )

    /** The keyboard's shortcuts where there is one, and casting to this device (2.x: the phone as a remote). */
    fun controls(): List<TopicGroup> = listOf(
        TopicGroup("controls", null, pick(HubPage.VIDEO_PLAYER_CONTROLS, HubPage.VIDEO_PLAYER_NAVIGATION)),
        TopicGroup("casting", T.cast.settings.group, pick(HubPage.CAST_ALLOW) + TopicPick(HubPage.CAST_SENDER, prefix = true)),
    )

    fun connections(): List<TopicGroup> = listOf(
        TopicGroup("connections", null, pick(HubPage.ADD_CONNECTION, HubPage.PROFILES, HubPage.ACCOUNT_PREFERENCES, PlebzRowsPage.MIRROR_WATCHED)),
    )

    fun libraries(): List<TopicGroup> = listOf(TopicGroup("libraries", null, pick(HubPage.MANAGE_LIBRARIES, HubPage.YEAR_FILTER)))

    fun downloads(): List<TopicGroup> = listOf(
        TopicGroup(
            "downloads",
            null,
            listOf(TopicPick(HubPage.SHOW_DOWNLOADS), TopicPick(HubPage.DOWNLOAD_LOCATION), notOnTv(HubPage.DOWNLOAD_ON_WIFI_ONLY)) +
                pick(HubPage.AUTO_REMOVE_WATCHED, HubPage.BACKGROUND_DOWNLOADS),
        ),
    )

    fun backup(): List<TopicGroup> = listOf(TopicGroup("backup", null, pick(HubPage.FULL_BACKUP, HubPage.EXPORT_SETTINGS, HubPage.IMPORT_SETTINGS)))

    fun advanced(): List<TopicGroup> = listOf(
        TopicGroup(
            "advanced",
            null,
            pick(
                HubPage.DEBUG_LOGGING, HubPage.SHOW_PLAYBACK_INFO, HubPage.AUTO_HIDE_PLAYBACK_INFO, HubPage.HARDWARE_TEST, HubPage.VIEW_LOGS,
                HubPage.CLEAR_IMAGE_CACHE, HubPage.RESET_SETTINGS,
            ),
        ),
    )
}
