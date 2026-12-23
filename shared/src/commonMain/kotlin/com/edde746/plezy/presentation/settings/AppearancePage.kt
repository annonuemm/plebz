package com.edde746.plezy.presentation.settings

import com.edde746.plezy.settings.ThemeMode
import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.launcher.saver.PlebzSaver
import com.edde746.plezy.model.EpisodePosterMode
import com.edde746.plezy.presentation.theme.AppTheme
import com.edde746.plezy.presentation.theme.Palette
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.settings.PlebzAccent
import com.edde746.plezy.settings.ContinueWatchingAction
import com.edde746.plezy.settings.EpisodeAction
import com.edde746.plezy.settings.GridSpacing
import com.edde746.plezy.settings.LayoutMode
import com.edde746.plezy.settings.ViewMode
import com.edde746.plezy.settings.VisualEffects
import com.edde746.plezy.settings.SaverShows
import com.edde746.plezy.settings.StartIntroStyle
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow

/**
 * Settings → Appearance: Display (Theme, the App icon slot, Visual Effects on Android), Library &
 * Cards, Home Screen, Navigation and Live TV, each row shown where it applies.
 */
internal class AppearancePage(
    settings: DeviceSettingsRepository,
    private val session: SettingsSession,
    private val facts: StateFlow<SettingsFacts>,
    parentScope: CoroutineScope,
    // Plebz: the Layout row (PlebzFork.layoutChoice).
    private val layoutChoice: Boolean = false,
    // Plebz: the platform's screensaver; its rows show where there is one.
    private val saver: PlebzSaver? = null,
) : RowPageStore(settings, parentScope, { T.settings.appearance }) {
    private var unlocked = false
    private var hasCatalog = false

    // Plebz: the favourite club's choice, loaded once the page shows with the Sport tab on.
    private val sportClubs = kotlinx.coroutines.flow.MutableStateFlow<List<Pair<com.edde746.plezy.sport.SportLeague, List<com.edde746.plezy.sport.SportTeam>>>?>(null)
    private var sportClubsAsked = false

    init {
        follow(facts) {}
        follow(session.perks) { unlocked = it.unlocked }
        follow(session.hasCatalog) { hasCatalog = it }
        follow(sportClubs) {}
        start(
            listOf(
                AppSettings.themeMode, AppSettings.customThemePalette, AppSettings.visualEffects, AppSettings.viewMode,
                AppSettings.libraryDensity, AppSettings.gridSpacing, AppSettings.episodePosterMode, AppSettings.showEpisodeNumberOnCards,
                AppSettings.showSeasonPostersOnTabs, AppSettings.hideSpoilers, AppSettings.showWatchedIndicators,
                AppSettings.focusGlow, AppSettings.continueWatchingAction,
                AppSettings.episodeAction, AppSettings.useGlobalHubs, AppSettings.showServerNameOnHubs, AppSettings.showExploreTab,
                AppSettings.alwaysKeepSidebarOpen, AppSettings.groupLibrariesByServer, AppSettings.showNavBarLabels,
                AppSettings.showUnwatchedCount, AppSettings.liveTvDefaultFavorites,
                // Plebz
                AppSettings.layoutMode, AppSettings.showSportTab, AppSettings.sportFavouriteClub, AppSettings.sportFavouriteClubName,
                AppSettings.colouredSymbols, AppSettings.symbolAccent, AppSettings.showPlaylistsTab, AppSettings.darkGround, AppSettings.showGroupingButton,
                AppSettings.lightDetailPages, AppSettings.greyArtwork, AppSettings.startIntro, AppSettings.coverSize, AppSettings.coverTitles,
                AppSettings.saver, AppSettings.saverMinutes, AppSettings.saverShows, AppSettings.saverNight,
            ),
        )
    }

    override fun build(rows: Rows): List<SettingsGroup> {
        val facts = facts.value
        val tv = facts.tv
        // Android, Windows and Linux draw poster cards, which space grids by their width and focus with a ring: no
        // glow, and grid spacing only for the TV rails. The stored values stay.
        val posterCards = facts.android || facts.windows || facts.linux
        val custom = value(AppSettings.customThemePalette)?.let(Palette::of)
        val theme = AppTheme.resolve(value(AppSettings.themeMode), custom, unlocked, tv).mode
        val display = listOfNotNull(
            rows.page(THEME, T.settings.theme, null, SettingIcon.PALETTE, SettingsPageId.THEME, valueLabel = themeLabel(theme)),
            // Plebz: Light's dark ground, where Light can show.
            if (layoutChoice && (theme == ThemeMode.MONO_LIGHT || theme == ThemeMode.MONO_AUTO)) {
                rows.toggle(DARK_GROUND, AppSettings.darkGround, T.plebzTheme.darkGround, T.plebzTheme.darkGroundDescription, SettingIcon.BEDTIME)
            } else {
                null
            },
            // Plebz: the detail pages light, a test switch where Light can show.
            if (layoutChoice && tv && (theme == ThemeMode.MONO_LIGHT || theme == ThemeMode.MONO_AUTO)) {
                rows.toggle(LIGHT_DETAIL_PAGES, AppSettings.lightDetailPages, T.plebzTheme.lightDetailPages, T.plebzTheme.lightDetailPagesDescription, SettingIcon.BRIGHTNESS)
            } else {
                null
            },
            // Plebz: the artwork in greys, for a calmer picture.
            if (layoutChoice) {
                rows.toggle(GREY_ARTWORK, AppSettings.greyArtwork, T.plebzTheme.greyArtwork, T.plebzTheme.greyArtworkDescription, SettingIcon.TONALITY)
            } else {
                null
            },
            // Plebz: the start intro.
            if (layoutChoice) {
                rows.choice(START_INTRO, AppSettings.startIntro, T.plebzTheme.startIntro, choices(StartIntroStyle.entries, ::startIntroLabel, ::startIntroDescription), SettingIcon.MOVIE)
            } else {
                null
            },
            // Plebz: Monochrom's coloured symbols, and their colour while they are on.
            if (layoutChoice) {
                rows.toggle(COLOURED_SYMBOLS, AppSettings.colouredSymbols, T.plebzTheme.colouredSymbols, T.plebzTheme.colouredSymbolsDescription, SettingIcon.COLOR)
            } else {
                null
            },
            if (layoutChoice && value(AppSettings.colouredSymbols)) {
                rows.choice(SYMBOL_ACCENT, AppSettings.symbolAccent, T.plebzTheme.symbolAccent, choices(PlebzAccent.entries, ::accentLabel), SettingIcon.TONALITY)
            } else {
                null
            },
            // Plebz: the layout the app takes (Plebz 2.x's Layout), where the device has a choice.
            if (layoutChoice && (facts.android || facts.desktopOs)) {
                rows.choice(LAYOUT_MODE, AppSettings.layoutMode, T.plebzLayout.title, choices(LayoutMode.entries, ::layoutModeLabel, ::layoutModeDescription), SettingIcon.TV)
            } else {
                null
            },
            // Plebz: no icon choice (PlebzFork.appIconChoice).
            if (facts.appIconsSupported && com.edde746.plezy.app.PlebzFork.appIconChoice) rows.slot(APP_ICON, SettingSlot.APP_ICON) else null,
            if (facts.android) {
                rows.choice(
                    VISUAL_EFFECTS,
                    AppSettings.visualEffects,
                    T.settings.visualEffects,
                    choices(VisualEffects.entries, ::visualEffectsLabel) {
                        when (it) {
                            VisualEffects.AUTO -> T.settings.visualEffectsAutoDescription
                            VisualEffects.FULL -> null
                            VisualEffects.REDUCED -> T.settings.visualEffectsReducedDescription
                        }
                    },
                    SettingIcon.BLUR,
                )
            } else {
                null
            },
        )
        val density = value(AppSettings.libraryDensity)
        val library = listOfNotNull(
            rows.choice(
                VIEW_MODE, AppSettings.viewMode, T.settings.viewMode,
                choices(ViewMode.entries, { if (it == ViewMode.GRID) T.settings.gridView else T.settings.listView }),
                SettingIcon.GRID,
            ),
            // Plebz: a TV's covers have a size of their own, and title and year under them.
            if (tv) {
                val size = AppSettings.coverSize(value(AppSettings.coverSize), density)
                rows.slider(
                    COVER_SIZE, T.plebzSettings.coverSize, size.toDouble(),
                    AppSettings.LIBRARY_DENSITY_RANGE.first.toDouble(), AppSettings.LIBRARY_DENSITY_RANGE.last.toDouble(),
                    steps = 4, valueLabel = size.toString(), startLabel = T.plebzSettings.coverSizeSmall, endLabel = T.plebzSettings.coverSizeLarge,
                    icon = SettingIcon.VIEW_LIST,
                ) { write(AppSettings.coverSize, kotlin.math.round(it).toInt()) }
            } else {
                rows.slider(
                    LIBRARY_DENSITY, T.settings.libraryDensity, density.toDouble(),
                    AppSettings.LIBRARY_DENSITY_RANGE.first.toDouble(), AppSettings.LIBRARY_DENSITY_RANGE.last.toDouble(),
                    steps = 4, valueLabel = density.toString(), startLabel = T.settings.compact, endLabel = T.settings.comfortable,
                    icon = SettingIcon.VIEW_LIST,
                ) { write(AppSettings.libraryDensity, kotlin.math.round(it).toInt()) }
            },
            if (tv) rows.toggle(COVER_TITLES, AppSettings.coverTitles, T.plebzSettings.coverTitles, T.plebzSettings.coverTitlesDescription, SettingIcon.LABEL) else null,
            if (posterCards && !tv) {
                null
            } else {
                rows.choice(
                    GRID_SPACING, T.settings.gridSpacing,
                    choices(GridSpacing.entries, ::gridSpacingLabel),
                    value(AppSettings.gridSpacing) ?: AppSettings.defaultGridSpacing(tv), SettingIcon.SPACING,
                ) { write(AppSettings.gridSpacing, it) }
            },
            rows.choice(
                EPISODE_POSTER_MODE, AppSettings.episodePosterMode, T.settings.episodePosterMode,
                choices(EpisodePosterMode.entries, ::episodePosterLabel), SettingIcon.IMAGE_ASPECT,
            ),
            rows.toggle(SHOW_EPISODE_NUMBER, AppSettings.showEpisodeNumberOnCards, T.settings.showEpisodeNumberOnCards, T.settings.showEpisodeNumberOnCardsDescription, SettingIcon.NUMBERS),
            if (tv) null else rows.toggle(SHOW_SEASON_POSTERS, AppSettings.showSeasonPostersOnTabs, T.settings.showSeasonPostersOnTabs, T.settings.showSeasonPostersOnTabsDescription, SettingIcon.IMAGE),
            rows.toggle(HIDE_SPOILERS, AppSettings.hideSpoilers, T.settings.hideSpoilers, T.settings.hideSpoilersDescription, SettingIcon.VISIBILITY_OFF),
            rows.toggle(SHOW_WATCHED_INDICATORS, AppSettings.showWatchedIndicators, T.settings.showWatchedIndicators, T.settings.showWatchedIndicatorsDescription, SettingIcon.CHECK),
            // Plebz: no row for Plezy's full TV cards: nothing in the app reads that setting; [COVER_TITLES] does its part.
        )
        val home = listOfNotNull(
            rows.choice(
                CONTINUE_WATCHING_ACTION, AppSettings.continueWatchingAction, T.settings.continueWatchingAction,
                choices(ContinueWatchingAction.entries, { if (it == ContinueWatchingAction.PLAY) T.settings.continueWatchingPlay else T.settings.continueWatchingDetails }),
                SettingIcon.PLAY_ARROW,
            ),
            rows.choice(
                EPISODE_ACTION, AppSettings.episodeAction, T.settings.episodeAction,
                choices(EpisodeAction.entries, { if (it == EpisodeAction.PLAY) T.settings.episodePlay else T.settings.episodeDetails }),
                SettingIcon.PLAY_ARROW,
            ),
            rows.toggle(USE_GLOBAL_HUBS, AppSettings.useGlobalHubs, T.settings.useGlobalHubs, T.settings.useGlobalHubsDescription, SettingIcon.HOME),
            rows.toggle(SHOW_SERVER_NAME, AppSettings.showServerNameOnHubs, T.settings.showServerNameOnHubs, T.settings.showServerNameOnHubsDescription, SettingIcon.DNS),
            // Plebz: the libraries' Playlists tab, off by default.
            rows.toggle(SHOW_PLAYLISTS_TAB, AppSettings.showPlaylistsTab, T.plebzSettings.showPlaylistsTab, T.plebzSettings.showPlaylistsTabDescription, SettingIcon.PLAYLIST_PLAY),
            // Plebz: the libraries' grouping button (TV's band), off by default.
            if (tv) {
                rows.toggle(SHOW_GROUPING_BUTTON, AppSettings.showGroupingButton, T.plebzSettings.showGroupingButton, T.plebzSettings.showGroupingButtonDescription, SettingIcon.LAYERS)
            } else {
                null
            },
        )
        val sideNavigation = !facts.handheld
        val navigation = listOfNotNull(
            if (hasCatalog) rows.toggle(SHOW_EXPLORE_TAB, AppSettings.showExploreTab, T.settings.showExploreTab, T.settings.showExploreTabDescription, SettingIcon.EXPLORE) else null,
            if (facts.keepSidebarOpenSupported) rows.toggle(ALWAYS_KEEP_SIDEBAR_OPEN, AppSettings.alwaysKeepSidebarOpen, T.settings.alwaysKeepSidebarOpen, T.settings.alwaysKeepSidebarOpenDescription, SettingIcon.NAVIGATION) else null,
            if (sideNavigation) rows.toggle(GROUP_LIBRARIES_BY_SERVER, AppSettings.groupLibrariesByServer, T.settings.groupLibrariesByServer, T.settings.groupLibrariesByServerDescription, SettingIcon.LAYERS) else null,
            if (facts.navBarLabelsSupported) rows.toggle(SHOW_NAV_BAR_LABELS, AppSettings.showNavBarLabels, T.settings.showNavBarLabels, T.settings.showNavBarLabelsDescription, SettingIcon.LABEL) else null,
            rows.toggle(SHOW_UNWATCHED_COUNT, AppSettings.showUnwatchedCount, T.settings.showUnwatchedCount, T.settings.showUnwatchedCountDescription, SettingIcon.NUMBERS),
        ) + sportRows(rows)
        val liveTv = listOf(
            rows.toggle(LIVE_TV_DEFAULT_FAVORITES, AppSettings.liveTvDefaultFavorites, T.settings.liveTvDefaultFavorites, T.settings.liveTvDefaultFavoritesDescription, SettingIcon.LIVE_TV),
        )
        return listOfNotNull(
            SettingsGroup("display", T.settings.display, display),
            saver?.let { SettingsGroup("saver", T.plebzSaver.title, saverRows(rows, it)) },
            SettingsGroup("library", T.settings.libraryAndCards, library),
            SettingsGroup("home", T.settings.homeScreen, home),
            SettingsGroup("navigation", T.settings.navigation, navigation),
            SettingsGroup("live_tv", T.settings.liveTv, liveTv),
        )
    }

    /** Plebz: the screensaver; what it does shows while it is on, the device's own choice always. */
    private fun saverRows(rows: Rows, saver: PlebzSaver): List<SettingRow> = buildList {
        add(rows.toggle(SAVER, AppSettings.saver, T.plebzSaver.title, T.plebzSaver.description, SettingIcon.TV))
        val shows = value(AppSettings.saverShows)
        if (value(AppSettings.saver)) {
            val minutes = value(AppSettings.saverMinutes)
            add(
                rows.choice(
                    SAVER_MINUTES, AppSettings.saverMinutes, T.plebzSaver.after,
                    (AppSettings.SAVER_MINUTES + minutes).distinct().sorted().map { Choice(it, it.toString(), if (it == 1) T.plebzSaver.minute else T.plebzSaver.minutes(n = it.toString())) },
                    SettingIcon.TIMER, caption = T.plebzSaver.afterDescription,
                ),
            )
            add(
                rows.choice(
                    SAVER_SHOWS, AppSettings.saverShows, T.plebzSaver.content,
                    choices(SaverShows.entries, ::saverShowsLabel, ::saverShowsDescription), SettingIcon.IMAGE,
                ),
            )
            if (shows != SaverShows.CLOCK) add(rows.toggle(SAVER_NIGHT, AppSettings.saverNight, T.plebzSaver.night, T.plebzSaver.nightDescription, SettingIcon.BEDTIME))
            add(rows.link(SAVER_NOW, T.plebzSaver.now, T.plebzSaver.nowDescription, SettingIcon.PLAY_ARROW, trailing = LinkTrailing.NONE) { saver.showNow() })
        }
        saver.openDeviceSettings?.let { open ->
            add(rows.link(SAVER_DEVICE, T.plebzSaver.device, T.plebzSaver.deviceDescription, SettingIcon.DISPLAY, LinkTrailing.EXTERNAL) { open() })
        }
    }

    /**
     * Plebz: the Sport tab (Plebz 2.x's, after Explore) and, while it is on, the favourite club: chosen from the German
     * leagues' clubs this season, or none.
     */
    private fun sportRows(rows: Rows): List<SettingRow> {
        val on = value(AppSettings.showSportTab)
        val toggle = rows.toggle(SHOW_SPORT_TAB, AppSettings.showSportTab, T.plebzSport.showSportTab, T.plebzSport.showSportTabDescription, SettingIcon.SPORT)
        if (!on) return listOf(toggle)
        if (!sportClubsAsked) {
            sportClubsAsked = true
            scope.launch { sportClubs.value = runCatching { session.sportClubs() }.getOrElse { emptyList() } }
        }
        val current = value(AppSettings.sportFavouriteClub)
        val name = value(AppSettings.sportFavouriteClubName)
        val options = buildList<Choice<Pair<Int, String>>> {
            add(Choice(0 to "", "0", T.plebzSport.sportFavouriteClubNone))
            for ((league, teams) in sportClubs.value.orEmpty()) {
                for (team in teams) add(Choice(team.id to team.name, team.id.toString(), team.name, com.edde746.plezy.sport.sportLeagueName(league)))
            }
            // The stored club while the list loads (or fails), so the row names it.
            if (current != 0 && none { it.value.first == current }) add(Choice(current to name, current.toString(), name))
        }
        val club = rows.choice(
            SPORT_FAVOURITE_CLUB,
            T.plebzSport.sportFavouriteClub,
            options,
            options.firstOrNull { it.value.first == current }?.value ?: (0 to ""),
            SettingIcon.FAVORITE,
            caption = T.plebzSport.sportFavouriteClubDescription,
        ) { (id, clubName) ->
            scope.launch { settings.set(AppSettings.sportFavouriteClub, id, AppSettings.sportFavouriteClubName, clubName) }
        }
        return listOf(toggle, club)
    }

    companion object {
        const val SHOW_SPORT_TAB = "show_sport_tab"
        const val SPORT_FAVOURITE_CLUB = "sport_favourite_club"
        const val THEME = "theme"
        const val COLOURED_SYMBOLS = "plebz_coloured_symbols"
        const val DARK_GROUND = "plebz_dark_ground"
        const val LIGHT_DETAIL_PAGES = "plebz_light_detail_pages"
        const val GREY_ARTWORK = "plebz_grey_artwork"
        const val COVER_SIZE = "plebz_cover_size"
        const val COVER_TITLES = "plebz_cover_titles"
        const val START_INTRO = "plebz_start_intro"
        const val SAVER = "plebz_saver"
        const val SAVER_MINUTES = "plebz_saver_minutes"
        const val SAVER_SHOWS = "plebz_saver_shows"
        const val SAVER_NIGHT = "plebz_saver_night"
        const val SAVER_NOW = "plebz_saver_now"
        const val SAVER_DEVICE = "plebz_saver_device"
        const val SHOW_PLAYLISTS_TAB = "plebz_show_playlists_tab"
        const val SHOW_GROUPING_BUTTON = "plebz_show_grouping_button"
        const val SYMBOL_ACCENT = "plebz_symbol_accent"

        /** Plebz */
        const val LAYOUT_MODE = "plebz_layout_mode"
        const val APP_ICON = "app_icon"
        const val VISUAL_EFFECTS = "visual_effects"
        const val VIEW_MODE = "view_mode"
        const val LIBRARY_DENSITY = "library_density"
        const val GRID_SPACING = "grid_spacing"
        const val EPISODE_POSTER_MODE = "episode_poster_mode"
        const val SHOW_EPISODE_NUMBER = "show_episode_number_on_cards"
        const val SHOW_SEASON_POSTERS = "show_season_posters_on_tabs"
        const val HIDE_SPOILERS = "hide_spoilers"
        const val SHOW_WATCHED_INDICATORS = "show_watched_indicators"
        const val CONTINUE_WATCHING_ACTION = "continue_watching_action"
        const val EPISODE_ACTION = "episode_action"
        const val USE_GLOBAL_HUBS = "use_global_hubs"
        const val SHOW_SERVER_NAME = "show_server_name_on_hubs"
        const val SHOW_EXPLORE_TAB = "show_explore_tab"
        const val ALWAYS_KEEP_SIDEBAR_OPEN = "always_keep_sidebar_open"
        const val GROUP_LIBRARIES_BY_SERVER = "group_libraries_by_server"
        const val SHOW_NAV_BAR_LABELS = "show_nav_bar_labels"
        const val SHOW_UNWATCHED_COUNT = "show_unwatched_count"
        const val LIVE_TV_DEFAULT_FAVORITES = "live_tv_default_favorites"

        private fun visualEffectsLabel(effects: VisualEffects) = when (effects) {
            VisualEffects.AUTO -> T.settings.visualEffectsAuto
            VisualEffects.FULL -> T.settings.visualEffectsFull
            VisualEffects.REDUCED -> T.settings.visualEffectsReduced
        }

        private fun gridSpacingLabel(spacing: GridSpacing) = when (spacing) {
            GridSpacing.TIGHT -> T.settings.gridSpacingTight
            GridSpacing.NORMAL -> T.settings.gridSpacingNormal
            GridSpacing.SPACIOUS -> T.settings.gridSpacingSpacious
        }

        private fun episodePosterLabel(mode: EpisodePosterMode) = when (mode) {
            EpisodePosterMode.SERIES_POSTER -> T.settings.seriesPoster
            EpisodePosterMode.SEASON_POSTER -> T.settings.seasonPoster
            EpisodePosterMode.EPISODE_THUMBNAIL -> T.settings.episodeThumbnail
        }
    }
}

/** Plebz: a coloured-symbols accent's name. */
private fun accentLabel(accent: PlebzAccent): String = when (accent) {
    PlebzAccent.BLAU -> T.plebzTheme.blau
    PlebzAccent.MINT -> T.plebzTheme.mint
    PlebzAccent.KORALLE -> T.plebzTheme.koralle
    PlebzAccent.FLIEDER -> T.plebzTheme.flieder
}

/** Plebz: a start intro's name. */
private fun startIntroLabel(style: StartIntroStyle): String = when (style) {
    StartIntroStyle.FILM -> T.plebzTheme.startIntroFilm
    StartIntroStyle.SHORT -> T.plebzTheme.startIntroShort
    StartIntroStyle.OFF -> T.plebzTheme.startIntroOff
}

/** Plebz: what a start intro shows, under its name in the choices. */
private fun startIntroDescription(style: StartIntroStyle): String = when (style) {
    StartIntroStyle.FILM -> T.plebzTheme.startIntroFilmDescription
    StartIntroStyle.SHORT -> T.plebzTheme.startIntroShortDescription
    StartIntroStyle.OFF -> T.plebzTheme.startIntroOffDescription
}

/** Plebz: what the screensaver shows, by name. */
private fun saverShowsLabel(shows: SaverShows): String = when (shows) {
    SaverShows.ALL -> T.plebzSaver.contentAll
    SaverShows.PICTURES -> T.plebzSaver.contentPictures
    SaverShows.CLOCK -> T.plebzSaver.contentClock
}

/** Plebz: what that means, under its name in the choices. */
private fun saverShowsDescription(shows: SaverShows): String = when (shows) {
    SaverShows.ALL -> T.plebzSaver.contentAllDescription
    SaverShows.PICTURES -> T.plebzSaver.contentPicturesDescription
    SaverShows.CLOCK -> T.plebzSaver.contentClockDescription
}
