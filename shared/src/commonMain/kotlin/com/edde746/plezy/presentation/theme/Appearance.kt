package com.edde746.plezy.presentation.theme

import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.model.EpisodePosterMode
import com.edde746.plezy.model.FormFactor
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.settings.CustomThemePalette
import com.edde746.plezy.settings.GridSpacing
import com.edde746.plezy.settings.LayoutMode
import com.edde746.plezy.settings.StartupSection
import com.edde746.plezy.settings.PlebzAccent
import com.edde746.plezy.settings.ThemeMode
import com.edde746.plezy.settings.ViewMode
import com.edde746.plezy.settings.VisualEffects
import com.edde746.plezy.settings.StartIntroStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * The appearance and browsing settings ([AppSettings]) as stored ([observe], [read]); [Appearance.of] turns them into
 * what the UIs draw.
 */
data class AppearanceSettings(
    /** Null: never chosen, the device's default ([AppSettings.defaultThemeMode]). */
    val themeMode: ThemeMode? = null,
    val customThemePalette: CustomThemePalette? = null,
    /** The TV layout on any device. */
    val forceTvMode: Boolean = false,
    val showNavBarLabels: Boolean = true,
    val alwaysKeepSidebarOpen: Boolean = false,
    val showExploreTab: Boolean = true,
    val startupSection: StartupSection = StartupSection.DISCOVER,
    /** Null: never chosen, the device's default ([AppSettings.defaultGridSpacing]). */
    val gridSpacing: GridSpacing? = null,
    /** 1 most compact to 5 most comfortable. */
    val libraryDensity: Int = 3,
    val viewMode: ViewMode = ViewMode.GRID,
    val episodePosterMode: EpisodePosterMode = EpisodePosterMode.EPISODE_THUMBNAIL,
    val tvFullCardLayout: Boolean = false,
    val focusGlow: Boolean = true,
    val showHeroSection: Boolean = true,
    val visualEffects: VisualEffects = VisualEffects.AUTO,
    /** Null: never chosen, the car's default ([AppSettings.automotiveUiScale]). */
    val automotiveUiScale: Double? = null,
    /** Plebz: the layout the app takes ([AppSettings.layoutMode]). */
    val layoutMode: LayoutMode = LayoutMode.AUTO,
    /** Plebz: [AppSettings.backToRowStart]. */
    val backToRowStart: Boolean = true,
    /** Plebz: [AppSettings.ultraBlur]. */
    val ultraBlur: Boolean = false,
    /** Plebz: [AppSettings.showSportTab]. */
    val showSportTab: Boolean = true,
    /** Plebz: [AppSettings.showDownloads]. */
    val showDownloads: Boolean = true,
    /** Plebz: [AppSettings.colouredSymbols]. */
    val colouredSymbols: Boolean = false,
    /** Plebz: [AppSettings.symbolAccent]. */
    val symbolAccent: PlebzAccent = PlebzAccent.MINT,
    /** Plebz: [AppSettings.darkGround]. */
    val darkGround: Boolean = false,
    /** Plebz: [AppSettings.showGroupingButton]. */
    val showGroupingButton: Boolean = false,
    /** Plebz: [AppSettings.lightDetailPages]. */
    val lightDetailPages: Boolean = false,
    /** Plebz: [AppSettings.greyArtwork]. */
    val greyArtwork: Boolean = false,
    /** Plebz: [AppSettings.coverSize]; null while never chosen. */
    val coverSize: Int? = null,
    /** Plebz: [AppSettings.coverTitles]. */
    val coverTitles: Boolean = false,
    /** Plebz: [AppSettings.startIntro]. */
    val startIntro: StartIntroStyle = StartIntroStyle.FILM,
) {
    companion object {
        private val SETTINGS = listOf(
            AppSettings.themeMode, AppSettings.customThemePalette, AppSettings.forceTvMode, AppSettings.showNavBarLabels,
            AppSettings.alwaysKeepSidebarOpen, AppSettings.showExploreTab, AppSettings.startupSection, AppSettings.gridSpacing,
            AppSettings.libraryDensity, AppSettings.viewMode, AppSettings.episodePosterMode, AppSettings.tvFullCardLayout,
            AppSettings.focusGlow, AppSettings.showHeroSection, AppSettings.visualEffects, AppSettings.automotiveUiScale,
            // Plebz
            AppSettings.layoutMode, AppSettings.backToRowStart, AppSettings.ultraBlur, AppSettings.showSportTab,
            AppSettings.colouredSymbols, AppSettings.symbolAccent, AppSettings.darkGround, AppSettings.showGroupingButton,
            AppSettings.lightDetailPages, AppSettings.greyArtwork, AppSettings.showDownloads, AppSettings.startIntro,
            AppSettings.coverSize, AppSettings.coverTitles,
        )

        /** The stored settings now and after every change. */
        fun observe(settings: DeviceSettingsRepository): Flow<AppearanceSettings> =
            settings.observe(SETTINGS).map { of(it) }

        /** The stored settings now: the first frame paints them, no default flashing first. */
        suspend fun read(settings: DeviceSettingsRepository): AppearanceSettings = of(settings.values(SETTINGS))

        private fun of(values: List<Any?>): AppearanceSettings = AppearanceSettings(
            themeMode = values[0] as ThemeMode?,
            customThemePalette = values[1] as CustomThemePalette?,
            forceTvMode = values[2] as Boolean,
            showNavBarLabels = values[3] as Boolean,
            alwaysKeepSidebarOpen = values[4] as Boolean,
            showExploreTab = values[5] as Boolean,
            startupSection = values[6] as StartupSection,
            gridSpacing = values[7] as GridSpacing?,
            libraryDensity = values[8] as Int,
            viewMode = values[9] as ViewMode,
            episodePosterMode = values[10] as EpisodePosterMode,
            tvFullCardLayout = values[11] as Boolean,
            focusGlow = values[12] as Boolean,
            showHeroSection = values[13] as Boolean,
            visualEffects = values[14] as VisualEffects,
            automotiveUiScale = values[15] as Double?,
            layoutMode = values[16] as LayoutMode,
            backToRowStart = values[17] as Boolean,
            ultraBlur = values[18] as Boolean,
            showSportTab = values[19] as Boolean,
            colouredSymbols = values[20] as Boolean,
            symbolAccent = values[21] as PlebzAccent,
            darkGround = values[22] as Boolean,
            showGroupingButton = values[23] as Boolean,
            lightDetailPages = values[24] as Boolean,
            greyArtwork = values[25] as Boolean,
            showDownloads = values[26] as Boolean,
            startIntro = values[27] as StartIntroStyle,
            coverSize = values[28] as Int?,
            coverTitles = values[29] as Boolean,
        )
    }
}

/**
 * What the UIs draw with ([of]): the theme, the effective form factor (a device in Force TV mode lays out as a TV), and
 * the card and layout settings with the device's defaults applied.
 */
data class Appearance(
    val theme: AppTheme,
    val formFactor: FormFactor,
    val gridSpacing: GridSpacing,
    val libraryDensity: Int,
    val viewMode: ViewMode,
    /** Episodes show their own 16:9 thumbnail, not their series' or season's poster. */
    val episodeThumbnails: Boolean,
    val tvFullCardLayout: Boolean,
    val focusGlow: Boolean,
    val showHeroSection: Boolean,
    val showNavBarLabels: Boolean,
    val alwaysKeepSidebarOpen: Boolean,
    /** The visual effects tier the user picked; Auto leaves it to the hardware (`ArtworkDisplay.of`). */
    val visualEffects: VisualEffects,
    /** A car's display (Android Automotive, [com.edde746.plezy.app.AppPlatform.automotive]): Now Playing's transport keeps its full size. */
    val automotive: Boolean,
    /**
     * How much larger the whole interface draws than the platform's own density: the car's display scale (1.35 unless
     * the user picked one, 1.0 to 2.0) on a head unit, 1 everywhere else whatever is stored.
     */
    val uiScale: Double,
    /** Plebz: the layout the viewer chose ([AppSettings.layoutMode]); [formFactor] already follows it. */
    val layoutMode: LayoutMode = LayoutMode.AUTO,
    /** Plebz: Back in a row of cards first goes to its first card ([AppSettings.backToRowStart]); TV only. */
    val backToRowStart: Boolean = false,
    /** Plebz: Home's and Explore's ground in the focused Plex title's colours ([AppSettings.ultraBlur]); TV only. */
    val ultraBlur: Boolean = false,
    /**
     * Plebz: the coloured symbols' accent ([AppSettings.colouredSymbols]), null while they are off: then the symbols,
     * the star, the progress and the switches stay black and white.
     */
    val symbolAccent: PlebzAccent? = null,
    /** Plebz: Light's pages on the dark ground, its islands light ([AppSettings.darkGround]). */
    val darkGround: Boolean = false,
    /** Plebz: the library band's grouping button ([AppSettings.showGroupingButton]). */
    val showGroupingButton: Boolean = false,
    /** Plebz: the detail pages light under Light ([AppSettings.lightDetailPages]). */
    val lightDetailPages: Boolean = false,
    /** Plebz: artwork drawn in greys, logos in colour ([AppSettings.greyArtwork]). */
    val greyArtwork: Boolean = false,
    /** Plebz: title and year under a TV's covers in rows and libraries ([AppSettings.coverTitles]). */
    val coverTitles: Boolean = false,
    /** Plebz: what plays while the app starts ([AppSettings.startIntro]). */
    val startIntro: StartIntroStyle = StartIntroStyle.FILM,
) {
    val tv: Boolean get() = formFactor == FormFactor.TV

    companion object {
        /**
         * [settings] on a device of [detected] form factor, [automotive] on a car's display; Supporter themes paint only
         * while [supporterUnlocked]. Force TV mode makes a handheld or desktop a TV.
         */
        fun of(settings: AppearanceSettings, detected: FormFactor, supporterUnlocked: Boolean, automotive: Boolean = false): Appearance {
            // Plebz: the layout choice decides, Force TV mode still holding under Automatic.
            val formFactor = settings.layoutMode.formFactor(detected, settings.forceTvMode)
            val tv = formFactor == FormFactor.TV
            return Appearance(
                theme = AppTheme.resolve(settings.themeMode, settings.customThemePalette?.let(Palette::of), supporterUnlocked, tv),
                formFactor = formFactor,
                gridSpacing = settings.gridSpacing ?: AppSettings.defaultGridSpacing(tv),
                // Plebz: a TV's covers have a size of their own.
                libraryDensity = if (tv) AppSettings.coverSize(settings.coverSize, settings.libraryDensity) else settings.libraryDensity.coerceIn(1, 5),
                viewMode = settings.viewMode,
                episodeThumbnails = settings.episodePosterMode == EpisodePosterMode.EPISODE_THUMBNAIL,
                tvFullCardLayout = settings.tvFullCardLayout,
                focusGlow = settings.focusGlow,
                showHeroSection = settings.showHeroSection,
                showNavBarLabels = settings.showNavBarLabels,
                alwaysKeepSidebarOpen = settings.alwaysKeepSidebarOpen,
                visualEffects = settings.visualEffects,
                automotive = automotive,
                uiScale = if (automotive) AppSettings.automotiveUiScale(settings.automotiveUiScale, isAutomotive = true) else 1.0,
                layoutMode = settings.layoutMode,
                backToRowStart = tv && settings.backToRowStart,
                ultraBlur = tv && settings.ultraBlur,
                symbolAccent = settings.symbolAccent.takeIf { settings.colouredSymbols },
                darkGround = settings.darkGround,
                showGroupingButton = settings.showGroupingButton,
                lightDetailPages = settings.lightDetailPages,
                greyArtwork = settings.greyArtwork,
                coverTitles = tv && settings.coverTitles,
                startIntro = settings.startIntro,
            )
        }
    }
}
