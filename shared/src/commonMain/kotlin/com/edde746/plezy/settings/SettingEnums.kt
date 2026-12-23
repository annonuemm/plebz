package com.edde746.plezy.settings

import com.edde746.plezy.model.FormFactor
import com.edde746.plezy.strings.Locales
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import dev.edde746.mpv.engine.DeinterlaceMode as EngineDeinterlaceMode

// The choices of Plezy's settings. Each value is stored as the name Plezy's earlier releases gave it: never rename one.

/**
 * The app's theme ([AppSettings.themeMode]). [SYSTEM] follows the platform between [LIGHT] and [DARK]; every other
 * value is one fixed palette, [CUSTOM] the one in [AppSettings.customThemePalette].
 */
@Serializable
enum class ThemeMode {
    @SerialName("system") SYSTEM,
    @SerialName("light") LIGHT,
    @SerialName("dark") DARK,
    @SerialName("oled") OLED,
    @SerialName("ember") EMBER,
    @SerialName("glacier") GLACIER,
    @SerialName("forest") FOREST,
    @SerialName("plum") PLUM,
    @SerialName("paper") PAPER,
    @SerialName("custom") CUSTOM,

    // Plebz: Clean Material 3 Expressive themes: neutral Graphite or OLED ground with a restrained signal accent.
    @SerialName("graphitBlau") GRAPHIT_BLAU,
    @SerialName("graphitMint") GRAPHIT_MINT,
    @SerialName("graphitBernstein") GRAPHIT_BERNSTEIN,
    @SerialName("graphitKoralle") GRAPHIT_KORALLE,
    @SerialName("graphitFlieder") GRAPHIT_FLIEDER,
    @SerialName("oledBlau") OLED_BLAU,
    @SerialName("oledMint") OLED_MINT,
    @SerialName("oledBernstein") OLED_BERNSTEIN,
    @SerialName("oledKoralle") OLED_KORALLE,
    @SerialName("oledFlieder") OLED_FLIEDER,

    // Plebz: legacy Glas enum values kept for settings deserialization only; migrated transparently to Clean M3 in AppTheme.
    @SerialName("glasEisblau") GLAS_EISBLAU,
    @SerialName("glasMint") GLAS_MINT,
    @SerialName("glasFlieder") GLAS_FLIEDER,
    @SerialName("glasGrau") GLAS_GRAU,
    @SerialName("glasRot") GLAS_ROT,
    @SerialName("glasPlebz") GLAS_PLEBZ,

    // Plebz: Monochrom (2026-12-17), the only looks offered: Automatic follows the device's clock (light by day).
    @SerialName("monoAuto") MONO_AUTO,
    @SerialName("monoLight") MONO_LIGHT,
    @SerialName("monoDark") MONO_DARK,
    @SerialName("monoOled") MONO_OLED,
    ;

    /** The presets and Custom are Supporter perks; the built-in four are free in every build. */
    val isSupporterPerk: Boolean get() = when (this) {
        SYSTEM, LIGHT, DARK, OLED -> false
        // Plebz: Clean M3 themes (and legacy Glas aliases) are Plebz's own look, free in every build.
        GRAPHIT_BLAU, GRAPHIT_MINT, GRAPHIT_BERNSTEIN, GRAPHIT_KORALLE, GRAPHIT_FLIEDER,
        OLED_BLAU, OLED_MINT, OLED_BERNSTEIN, OLED_KORALLE, OLED_FLIEDER,
        GLAS_EISBLAU, GLAS_MINT, GLAS_FLIEDER, GLAS_GRAU, GLAS_ROT, GLAS_PLEBZ,
        MONO_AUTO, MONO_LIGHT, MONO_DARK, MONO_OLED -> false
        else -> true
    }

    /** Plebz: maps retired Glas and Clean M3 selections to Monochrom: Graphite and Glas to Dark, OLED to OLED. */
    fun migrateLegacy(): ThemeMode = when (this) {
        GLAS_EISBLAU, GLAS_GRAU, GLAS_MINT, GLAS_FLIEDER, GLAS_PLEBZ, GLAS_ROT,
        GRAPHIT_BLAU, GRAPHIT_MINT, GRAPHIT_BERNSTEIN, GRAPHIT_KORALLE, GRAPHIT_FLIEDER -> MONO_DARK
        OLED_BLAU, OLED_MINT, OLED_BERNSTEIN, OLED_KORALLE, OLED_FLIEDER -> MONO_OLED
        else -> this
    }

    companion object {
        /** Plebz: Clean M3 Graphite themes in picker order. */
        val PLEBZ_GRAPHIT: List<ThemeMode> = listOf(GRAPHIT_BLAU, GRAPHIT_MINT, GRAPHIT_BERNSTEIN, GRAPHIT_KORALLE, GRAPHIT_FLIEDER)

        /** Plebz: Clean M3 OLED Black themes in picker order. */
        val PLEBZ_OLED: List<ThemeMode> = listOf(OLED_BLAU, OLED_MINT, OLED_BERNSTEIN, OLED_KORALLE, OLED_FLIEDER)

        /** Plebz: the Monochrom modes in picker order. */
        val PLEBZ_MONO: List<ThemeMode> = listOf(MONO_AUTO, MONO_LIGHT, MONO_DARK, MONO_OLED)
    }
}

/**
 * Plebz: the colour the "coloured symbols" switch ([AppSettings.colouredSymbols]) gives the focused and current
 * place's symbol, the star, the watch progress and a switch that is on, as `0xAARRGGBB`: [dark] (tone 80) on a dark
 * ground, [light] (tone 40) on a light one. No amber: dark yellows and oranges turn brown (design audit 2026-12-17).
 */
@Serializable
enum class PlebzAccent(val dark: Long, val light: Long) {
    @SerialName("blau") BLAU(0xFF5EA8FF, 0xFF0B5FB0),
    @SerialName("mint") MINT(0xFF3CD69A, 0xFF006C4C),
    @SerialName("koralle") KORALLE(0xFFFF7A6B, 0xFFB02A30),
    @SerialName("flieder") FLIEDER(0xFFB894FF, 0xFF6B4BB3),
    ;

    /** This accent on a ground that [dark] or not. */
    fun on(dark: Boolean): Long = if (dark) this.dark else light
}

/** Plebz: what plays while the app starts ([AppSettings.startIntro]): the film, the short drawn intro, nothing. */
@Serializable
enum class StartIntroStyle {
    @SerialName("film") FILM,
    @SerialName("short") SHORT,
    @SerialName("off") OFF,
}

/** Plebz: what the screensaver shows ([AppSettings.saverShows]): everything, pictures of titles alone, the clock alone. */
@Serializable
enum class SaverShows {
    @SerialName("all") ALL,
    @SerialName("pictures") PICTURES,
    @SerialName("clock") CLOCK,
}

/** The section the app opens in ([AppSettings.startupSection]). */
@Serializable
enum class StartupSection {
    @SerialName("discover") DISCOVER,
    @SerialName("libraries") LIBRARIES,
    @SerialName("liveTv") LIVE_TV,
    @SerialName("explore") EXPLORE,
    @SerialName("search") SEARCH,
}

/** The gap between cards in media grids ([AppSettings.gridSpacing]). */
@Serializable
enum class GridSpacing {
    @SerialName("tight") TIGHT,
    @SerialName("normal") NORMAL,
    @SerialName("spacious") SPACIOUS,
}

/** How libraries and lists show their items ([AppSettings.viewMode]). */
@Serializable
enum class ViewMode {
    @SerialName("grid") GRID,
    @SerialName("list") LIST,
}

/** What selecting a Continue Watching item does ([AppSettings.continueWatchingAction]). */
@Serializable
enum class ContinueWatchingAction {
    @SerialName("play") PLAY,
    @SerialName("details") DETAILS,
}

/** What selecting an episode does ([AppSettings.episodeAction]). */
@Serializable
enum class EpisodeAction {
    @SerialName("play") PLAY,
    @SerialName("details") DETAILS,
}

/** mpv's `sub-ass-override` ([AppSettings.subAssOverride]). */
@Serializable
enum class SubAssOverride {
    @SerialName("no") NO,
    @SerialName("yes") YES,
    @SerialName("scale") SCALE,
    @SerialName("force") FORCE,
    @SerialName("strip") STRIP,
}

/**
 * The resolution styled and image subtitles are drawn at ([AppSettings.subtitleRenderResolution]): Apple platforms
 * choose between [SCREEN] and [VIDEO]; Android between [SCREEN] and the fractions of it.
 */
@Serializable
enum class SubtitleRenderResolution(val androidRenderScale: Double) {
    @SerialName("screen") SCREEN(1.0),
    @SerialName("video") VIDEO(1.0),
    @SerialName("threeQuarter") THREE_QUARTER(0.75),
    @SerialName("half") HALF(0.5),
    @SerialName("third") THIRD(1.0 / 3),
    @SerialName("quarter") QUARTER(0.25),
}

/** Who reduces HDR to what the display shows on Linux's native video plane ([AppSettings.hdrToneMapping]). */
@Serializable
enum class HdrToneMapping {
    @SerialName("compositor") COMPOSITOR,
    @SerialName("player") PLAYER,
}

/** Who converts HDR for a display without HDR output on Android's mpv ([AppSettings.hdrSdrConversion]); [wire] is the engine's name. */
@Serializable
enum class HdrSdrConversion(val wire: String) {
    @SerialName("auto") AUTO("auto"),
    @SerialName("device") DEVICE("device"),
    @SerialName("player") PLAYER("player"),
}

/** What mpv does with interlaced video ([AppSettings.deinterlaceMode]); [engine] is the engine's mode. */
@Serializable
enum class DeinterlaceMode(val engine: EngineDeinterlaceMode) {
    @SerialName("off") OFF(EngineDeinterlaceMode.OFF),
    @SerialName("video") VIDEO(EngineDeinterlaceMode.VIDEO),

    /** Interlaced 29.97 and 30 fps video rebuilt into its film frames: field-rate video stutters, so it is opt-in. */
    @SerialName("film") FILM(EngineDeinterlaceMode.FILM),
}

/** Android's visual effects budget ([AppSettings.visualEffects]). */
@Serializable
enum class VisualEffects {
    @SerialName("auto") AUTO,
    @SerialName("full") FULL,
    @SerialName("reduced") REDUCED,
}

/** Which libraries a tracker scrobbles ([AppSettings.trackerFilterMode]): all but the listed ones, or only them. */
@Serializable
enum class TrackerLibraryFilterMode {
    @SerialName("blacklist") BLACKLIST,
    @SerialName("whitelist") WHITELIST,
}

/**
 * Where a change made in the player's options persists and is applied from again ([ScopedPlayerPrefs]): nowhere
 * ([OFF], the session only), one value everywhere ([GLOBAL]), one per library or one per show or movie.
 */
@Serializable
enum class PlayerSettingScope {
    @SerialName("off") OFF,
    @SerialName("global") GLOBAL,
    @SerialName("library") LIBRARY,
    @SerialName("title") TITLE,
    ;

    /** Whether values are kept per library or title; the global value is then only the fallback. */
    val keysEntries: Boolean get() = this == LIBRARY || this == TITLE
}

/**
 * The interface languages a user can choose ([AppSettings.appLocale]), stored by name; [tag] is the language's BCP 47
 * tag.
 */
enum class AppLocale(val tag: String) {
    EN("en"),
    AZ("az"),
    BG("bg"),
    CS("cs"),
    DA("da"),
    DE("de"),
    ES("es"),
    FR("fr"),
    HU("hu"),
    IT("it"),
    JA("ja"),
    KK("kk"),
    KO("ko"),
    NB("nb"),
    NL("nl"),
    PL("pl"),
    PT("pt"),
    PT_PT("pt-PT"),
    RU("ru"),
    SV("sv"),
    TR("tr"),
    UZ("uz"),
    ZH("zh"),
    ZH_HANT("zh-Hant"),
    ;

    /** The stored name: `zh`, `zhHant`. */
    val storedName: String get() = camelName(this)

    companion object {
        /**
         * The language a stored [AppSettings.appLocale] names: null for none (the device's languages decide), English
         * for a name this build doesn't know.
         */
        fun fromStored(stored: String?): AppLocale? {
            if (stored.isNullOrEmpty()) return null
            return entries.firstOrNull { it.storedName == stored } ?: EN
        }

        /** The language whose strings [tag] shows (`en-GB` → [EN], `pt-AO` → [PT_PT]), English for one without strings. */
        fun forTag(tag: String): AppLocale = Locales.resolve(tag).let { shown -> entries.first { it.tag == shown } }
    }
}

/**
 * Plebz: the layout the app takes ([AppSettings.layoutMode], Plebz 2.x's Layout): the device's own, or the one the
 * viewer chose. A tablet's layout keeps at least a medium window's (the rail) and a phone's a compact one (the bar),
 * whatever the window's width.
 */
@Serializable
enum class LayoutMode {
    @SerialName("auto") AUTO,
    @SerialName("tv") TV,
    @SerialName("tablet") TABLET,
    @SerialName("phone") PHONE,
    @SerialName("desktop") DESKTOP;

    /** The form factor the app lays out as on a device of [detected] form factor; [forceTv] is Plezy's Force TV mode. */
    fun formFactor(detected: FormFactor, forceTv: Boolean = false): FormFactor = when (this) {
        AUTO -> if (forceTv) FormFactor.TV else detected
        TV -> FormFactor.TV
        TABLET, PHONE -> FormFactor.HANDHELD
        DESKTOP -> FormFactor.DESKTOP
    }
}
