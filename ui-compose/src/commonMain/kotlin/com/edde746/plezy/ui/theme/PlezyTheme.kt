package com.edde746.plezy.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import com.edde746.plezy.settings.PlebzAccent
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.presentation.theme.Palette
import com.edde746.plezy.strings.InterfaceLocale
import com.edde746.plezy.ui.focus.plezyFocusLook
import dev.edde746.focus.FocusVisibleIndication
import dev.edde746.focus.LocalFocusLook

/**
 * The colours the UI draws with, derived from a theme's [palette]: its six colours, and the tones built from them (a
 * raised fill a step from the background, faint and hover tints of the text). [PlezyColors] reads the current set.
 */
@Immutable
class PlezyColorSet(val palette: Palette) {
    val background = Color(palette.bg)
    val surface = Color(palette.surface)
    val outline = Color(palette.outline)
    val text = Color(palette.text)
    val textMuted = Color(palette.textMuted)
    val accent = Color(palette.accent)
    val onAccent = Color(palette.onAccent)

    /**
     * On TV, the rest of a text button: the text a little over whatever lies under it, see-through, so it shows as
     * [surfaceHigh] on the background and a step lighter on a sheet or a grouped row.
     */
    val tonalRest = text.copy(alpha = 0.118f)

    /** Solid chips, secondary buttons, icon buttons, grouped rows: the text a little over the background. */
    val surfaceHigh = tonalRest.compositeOver(background)

    /** Dropdown menus, hovered or pressed raised fills: a step past [surfaceHigh]. */
    val surfaceHighest = text.copy(alpha = 0.177f).compositeOver(background)
    val textFaint = text.copy(alpha = 0.38f)

    /** A text field's outline at rest: the text at half strength, at least 3:1 on the background and the surface. */
    val fieldBorder = text.copy(alpha = 0.5f)
    val hoverTint = text.copy(alpha = 0.12f)
    val isDark: Boolean = palette.isDark

    /**
     * A focused control's fill: the accent, where a keyboard moves focus; on TV ([tv]) the text colour (crisp white),
     * as a remote's focus stays clean monochrome. [onFocusFill] is the content on it.
     */
    fun focusFill(tv: Boolean): Color = if (tv) text else accent

    fun onFocusFill(tv: Boolean): Color = if (tv) background else onAccent

    /**
     * Secondary text in [content]: it at 70 % (the monochrome themes' [textMuted]), at 85 % where [content] is the
     * label colour on the accent (a keyboard-focused control's fill: Paper's teal and Ember's orange leave it less room),
     * so it reads at least 4.5:1 on the background, surfaces and raised fills of every built-in theme and on a focused
     * control's fill.
     */
    fun muted(content: Color): Color = content.copy(alpha = if (content == onAccent) 0.85f else 0.7f)

    /**
     * On TV, the rest of a primary button: the accent as a solid tint over the background, stronger than [accentRest]
     * (40 % on a dark theme, 50 % on a light one), in [text] set semibold, so it reads apart from a secondary's
     * [surfaceHigh] (at least 1.5:1 between the fills in every built-in theme) with its label at least 4.5:1 on it,
     * while only the focused control is ever a solid [focusFill].
     */
    // Plebz: Monochrom (accent = text) rests a step lighter, 30 % / 40 %, so the label keeps 4.5:1 on Dark's softer black.
    val primaryRest = accent.copy(alpha = if (accent == text) (if (isDark) 0.3f else 0.4f) else if (isDark) 0.4f else 0.5f).compositeOver(background)

    /**
     * Plebz: Monochrom's current place (design audit 2026-12-17): a step lighter than the island, the text at 14 % over
     * it on a dark theme, near-white on a light one, where [placeBorder] (the text at 10 %) gives it an edge.
     */
    val place = if (isDark) text.copy(alpha = 0.14f).compositeOver(surface) else Color.White.copy(alpha = 0.6f).compositeOver(surface)
    val placeBorder = if (isDark) Color.Transparent else text.copy(alpha = 0.1f)

    /**
     * On TV, the rest of a selected chip: the accent as a tint over the background, in [text], so only the focused
     * control is ever a solid [focusFill]. Plebz: under Monochrom (accent = text) the place tone, [place].
     */
    val accentRest = if (accent == text) place else accent.copy(alpha = 0.3f).compositeOver(background)

    /** Plebz: the red of live and recording, the one colour Monochrom keeps: #FF5C5C on a dark theme, #C62828 on a light one. */
    val live = if (isDark) Color(0xFFFF5C5C) else Color(0xFFC62828)

    /** Plebz: a card over the island (the navigation's fold-out card): a half step lighter than [surface]. */
    val surfaceOverIsland = if (isDark) text.copy(alpha = 0.045f).compositeOver(surface) else Color.White.copy(alpha = 0.3f).compositeOver(surface)

    /** Plebz: the track under a row of tabs or chips: the island colour on a dark theme, the ground a shade deeper on a light one. */
    val track = if (isDark) surface else text.copy(alpha = 0.045f).compositeOver(background)

    /** Plebz: dividers on the island: the text at 10 % (dark) or 12 % (light) over it. */
    val divider = text.copy(alpha = if (isDark) 0.1f else 0.12f).compositeOver(surface)

    /** Plebz: the veil over the page behind the island and dialogs: black 30 % on a light theme, deep black on a dark one. */
    val veil = when {
        !isDark -> Color.Black.copy(alpha = 0.3f)
        background == Color.Black -> Color.Black.copy(alpha = 0.72f)
        else -> Color(0xFF0C0D0F).copy(alpha = 0.7f)
    }

    /**
     * Errors: Apple's dark red on a dark theme; on a light one a deeper red that keeps 4.5:1 on its background. Plebz:
     * under Monochrom (accent = text) the text's own ink: red is live's alone, an error says itself in words and its
     * symbol (package C).
     */
    val error = if (accent == text) text else if (isDark) Color(0xFFFF453A) else Color(0xFFD70015)

    override fun equals(other: Any?): Boolean = other is PlezyColorSet && other.palette == palette

    override fun hashCode(): Int = palette.hashCode()
}

/** The colours of where the composition draws: the app's theme, or the player's white over the video. */
val LocalPlezyColors = staticCompositionLocalOf { PlezyColorSet(Palette.OLED) }

/**
 * The current theme's colours by role ([LocalPlezyColors]), and the few that never follow the theme (what is drawn on
 * artwork and over the video). Outlines only on text inputs, dividers only as hairlines.
 */
object PlezyColors {
    /** Every screen, bar and rail. */
    val Background: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.background

    /** Sheets, panels, cards. */
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.surface

    /** Solid chips, secondary buttons, icon buttons, grouped rows, badges. */
    val SurfaceHigh: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.surfaceHigh

    /** Dropdown menus; hovered or pressed [SurfaceHigh] elements; selected-but-not-primary states. */
    val SurfaceHighest: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.surfaceHighest

    /** Text and icons. */
    val Text: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.text

    /** Secondary text: captions, hints, values. */
    val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.textMuted

    /**
     * Secondary text in whatever colour the content around it takes ([LocalContentColor]: the theme's text, a focused
     * control's content, white over the video), at its muted level ([PlezyColorSet.muted]).
     */
    val MutedContent: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.muted(LocalContentColor.current)

    /** Disabled text and placeholder icons. */
    val TextFaint: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.textFaint

    /** A text field's outline at rest (Material's `outline`). */
    val FieldBorder: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.fieldBorder

    /**
     * Hovered or pressed, a control that rests transparent or translucent takes this tint over what lies under it,
     * never a solid surface.
     */
    val HoverTint: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.hoverTint

    /**
     * The accent: primary buttons, selected chips, progress, focused controls under a keyboard (on TV focus takes the
     * text colour, [PlezyColorSet.focusFill]); [OnPrimary] on it.
     */
    val Primary: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.accent
    val OnPrimary: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.onAccent

    /** A selected chip's rest on TV ([PlezyColorSet.accentRest]), with [Text] on it. */
    val AccentRest: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.accentRest

    /** Plezy's logo orange: the sign-in page's glow. */
    val Brand = Color(0xFFFF7E57)

    /** A text button's rest on TV and a round button's over a backdrop ([PlezyColorSet.tonalRest]), with [Text] on it. */
    val TonalRest: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.tonalRest

    /** Dividers only: never an outline on a chip, button or badge. */
    val Hairline: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.outline

    /** Errors: failed states, destructive actions. */
    val Error: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.error

    /**
     * The red of live: the player's live dot, beside LIVE in [OnVideo], and the Live TV guide's indicator. Plebz: the
     * theme's ([PlezyColorSet.live]), deeper on a light one; [LiveOnVideo] over pictures.
     */
    val Live: Color @Composable @ReadOnlyComposable get() = LocalPlezyColors.current.live

    /** Plebz: the red of live over a picture (the sport cards' artwork, the player), whatever the theme. */
    val LiveOnVideo = Color(0xFFFF5C5C)

    /** The track under the player's timeline and volume, filled in [OnVideo]. */
    val ProgressTrack = Color.White.copy(alpha = 0.24f)

    /** Progress on artwork (posters, thumbnails): [ArtworkProgressFill] on [ArtworkProgressTrack], over [ArtworkScrim]. */
    val ArtworkProgressFill = Color.White
    val ArtworkProgressTrack = Color.White.copy(alpha = 0.3f)
    val ArtworkScrim = Color.Black.copy(alpha = 0.6f)

    /**
     * The rest of a control over a picture: near-black at 85 %, the picture showing through faintly, with no outline.
     * White content on it stands well past 3:1 over any picture, light or dark.
     */
    val PictureButton = Color(0xFF1F1F1F).copy(alpha = 0.85f)

    /** Behind a dialog. */
    val Scrim = Color.Black.copy(alpha = 0.6f)

    /** Text, icons and primary fills over the video (the player's controls, menus and panels, through [OnVideoTheme]). */
    val OnVideo = Color.White

    /** Secondary text over the video: [OnVideo] at the muted alpha. */
    val OnVideoMuted = OnVideo.copy(alpha = 0.6f)
}

/** The player's colours: the OLED theme with pure white in every role of text, icons and primary fills. */
private val OnVideoPalette = Palette(0xFF000000, 0xFF0F0F0F, 0x1FFFFFFF, 0xFFFFFFFF, 0x99FFFFFF, 0xFFFFFFFF)

/**
 * Material's roles mapped onto [colors] as the dark theme maps its own palette: the background under every surface
 * role, the palette's surface as `surfaceContainer` and the two raised steps above it, the accent as primary, the text
 * in every other role of text and icons; every role set so no Material baseline tone leaks into a component's defaults
 * (menus, switches, text fields). Text fields are the one outlined element; dividers are the palette's hairline.
 */
private fun colorScheme(colors: PlezyColorSet): ColorScheme {
    val base = if (colors.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = colors.accent,
        onPrimary = colors.onAccent,
        primaryContainer = colors.surfaceHighest,
        onPrimaryContainer = colors.text,
        inversePrimary = colors.onAccent,
        secondary = colors.text,
        onSecondary = colors.background,
        secondaryContainer = colors.surfaceHighest,
        onSecondaryContainer = colors.text,
        tertiary = colors.text,
        onTertiary = colors.background,
        tertiaryContainer = colors.surfaceHighest,
        onTertiaryContainer = colors.text,
        background = colors.background,
        onBackground = colors.text,
        surface = colors.background,
        onSurface = colors.text,
        surfaceVariant = colors.surfaceHigh,
        onSurfaceVariant = colors.textMuted,
        surfaceTint = Color.Transparent,
        inverseSurface = colors.text,
        inverseOnSurface = colors.background,
        error = colors.error,
        // Plebz: on Monochrom's error (the text's ink) the ground, as on a focus fill.
        onError = if (colors.error == colors.text) colors.background else if (colors.isDark) Color.Black else Color.White,
        errorContainer = colors.error.copy(alpha = 0.24f).compositeOver(colors.background),
        onErrorContainer = colors.text,
        outline = colors.fieldBorder,
        outlineVariant = colors.outline,
        scrim = Color.Black,
        surfaceBright = colors.surfaceHighest,
        surfaceDim = colors.background,
        surfaceContainerLowest = colors.background,
        surfaceContainerLow = lerp(colors.background, colors.surface, 0.5f),
        surfaceContainer = colors.surface,
        surfaceContainerHigh = colors.surfaceHigh,
        surfaceContainerHighest = colors.surfaceHighest,
    )
}

/** Material's type scale with heavier titles, which read better over video and from across a room. */
private val typography = Typography().let { base ->
    base.copy(
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold),
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = base.labelSmall.copy(fontSize = 11.sp, letterSpacing = 0.4.sp),
    )
}

/**
 * Plebz: the typeface every style of the app's type takes, Inter as in Plebz 2.x (a neo-grotesque drawn for screens);
 * provided by the platform (the Android app bundles it), null keeps the platform's own.
 */
val LocalPlebzFontFamily = staticCompositionLocalOf<FontFamily?> { null }

/** Plebz: [this] with every style in [family] (none given: unchanged). */
private fun Typography.inFamily(family: FontFamily?): Typography {
    if (family == null) return this
    fun TextStyle.inFamily() = copy(fontFamily = family)
    return copy(
        displayLarge = displayLarge.inFamily(), displayMedium = displayMedium.inFamily(), displaySmall = displaySmall.inFamily(),
        headlineLarge = headlineLarge.inFamily(), headlineMedium = headlineMedium.inFamily(), headlineSmall = headlineSmall.inFamily(),
        titleLarge = titleLarge.inFamily(), titleMedium = titleMedium.inFamily(), titleSmall = titleSmall.inFamily(),
        bodyLarge = bodyLarge.inFamily(), bodyMedium = bodyMedium.inFamily(), bodySmall = bodySmall.inFamily(),
        labelLarge = labelLarge.inFamily(), labelMedium = labelMedium.inFamily(), labelSmall = labelSmall.inFamily(),
    )
}

/**
 * [this] with every style's text in [locales]: Compose shapes a style's text and picks its fallback fonts by the
 * platform's locales unless the style names its own, and the interface language needn't be the device's (Japanese
 * kanji in their Japanese forms, not Chinese, on a device set to English).
 */
private fun Typography.inLocale(locales: LocaleList): Typography {
    fun TextStyle.localized() = copy(localeList = locales)
    return copy(
        displayLarge = displayLarge.localized(), displayMedium = displayMedium.localized(), displaySmall = displaySmall.localized(),
        headlineLarge = headlineLarge.localized(), headlineMedium = headlineMedium.localized(), headlineSmall = headlineSmall.localized(),
        titleLarge = titleLarge.localized(), titleMedium = titleMedium.localized(), titleSmall = titleSmall.localized(),
        bodyLarge = bodyLarge.localized(), bodyMedium = bodyMedium.localized(), bodySmall = bodySmall.localized(),
        labelLarge = labelLarge.localized(), labelMedium = labelMedium.localized(), labelSmall = labelSmall.localized(),
    )
}

/**
 * [this] for content text: text from outside the app (an addon's titles, descriptions and names, a file's track and
 * chapter titles, a name someone typed), which can be in any script whatever the interface's language. Each paragraph
 * takes its direction from its first letter ([TextDirection.Content]; the interface's where it has none), so an English
 * description reads left to right in Arabic with its full stop at its end, and its lines keep to the interface's start
 * edge, level with the text around it ([TextAlign.Start] and [TextAlign.End] become the layout's left or right). The
 * typography's own direction, the interface's, stays on our strings and on those we build around content text: an
 * Arabic sentence that opens on "Trakt" or on a name still reads right to left.
 */
@Composable
@ReadOnlyComposable
fun TextStyle.contentDirection(): TextStyle = contentDirection(LocalLayoutDirection.current)

/** Non-composable variant of [contentDirection] for callers caching the resulting style by [layoutDirection]. */
fun TextStyle.contentDirection(layoutDirection: LayoutDirection): TextStyle {
    val rtl = layoutDirection == LayoutDirection.Rtl
    val align = when (textAlign) {
        TextAlign.Unspecified, TextAlign.Start -> if (rtl) TextAlign.Right else TextAlign.Left
        TextAlign.End -> if (rtl) TextAlign.Left else TextAlign.Right
        else -> textAlign
    }
    return copy(textAlign = align, textDirection = TextDirection.Content)
}

/**
 * [this] for text that wraps in a narrow card (a poster's title and caption, a profile tile's name): a word wider than
 * the card ("Осталось" at Android's largest font scale on a phone's 104 dp card) breaks between its syllables with a
 * hyphen, by the rules of the app's language, rather than at whichever letter fills the line. Android only: Compose
 * Desktop's Skia paragraphs don't read [Hyphens] (1.12.1), so there such a word still breaks at any letter.
 */
fun TextStyle.hyphenated(): TextStyle = copy(hyphens = Hyphens.Auto)
private val shapes = Shapes(
    // Plebz: Clean Material 3 Expressive corner scale (softer, modern radii for cards, tiles and sheets).
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Plebz: the signal accent ("Farbige Symbole" or the text's ink), preserved across [OnVideoTheme] so the player's expressive
 * progress bar and active toggle marks keep the selected signal colour while transport controls stay crisp white.
 */
val LocalPlebzSignalAccent = staticCompositionLocalOf { Color(Palette.GRAPHIT_BLAU.accent) }

/**
 * Plebz: Monochrom's coloured symbols (M1b), null while they are off: the focused and current place's symbol, the star,
 * the watch progress and a switch that is on take it; everything else stays black and white. [plebzSymbolTint] picks
 * its tone.
 */
val LocalPlebzSymbolAccent = staticCompositionLocalOf<PlebzAccent?> { null }

/**
 * Plebz: the coloured symbols' tint for a symbol that is [lit] (focused or the current place), null where it stays
 * black and white; [onFocusFill] on the focus pill, which is the opposite of the ground, so the opposite mode's tone.
 */
@Composable
fun plebzSymbolTint(lit: Boolean, onFocusFill: Boolean = false): Color? {
    val accent = LocalPlebzSymbolAccent.current ?: return null
    if (!lit) return null
    val dark = LocalPlezyColors.current.isDark
    return Color(accent.on(if (onFocusFill) !dark else dark))
}

/**
 * The app's theme in [palette] (the OLED one where none is given: tests, the desktop's splash); Plebz: with the
 * coloured symbols' [symbolAccent] when they are on.
 */
@Composable
fun PlezyTheme(palette: Palette = Palette.OLED, symbolAccent: PlebzAccent? = null, islandPalette: Palette? = null, content: @Composable () -> Unit) {
    val colors = remember(palette) { PlezyColorSet(palette) }
    val island = remember(islandPalette) { islandPalette?.let(::PlezyColorSet) }
    val symbol = symbolAccent?.let { Color(it.on(palette.isDark)) }
    CompositionLocalProvider(
        LocalPlebzSignalAccent provides (symbol ?: colors.accent),
        LocalPlebzSymbolAccent provides symbolAccent,
        LocalPlebzIslandColors provides island,
    ) {
        ColorsTheme(colors, content)
    }
}

/**
 * Plebz: the colours the islands over the page take (the navigation island and its card, the library tab row, the
 * guide's group column, sheets, dialogs, menus, the settings' cards) where they differ from the page's: Monochrom's
 * Light under its dark ground ([com.edde746.plezy.presentation.theme.Appearance.darkGround]); null: the page's own.
 */
val LocalPlebzIslandColors = staticCompositionLocalOf<PlezyColorSet?> { null }

/** Plebz: [content] in the islands' colours ([LocalPlebzIslandColors]), its signal accent and symbols with them. */
@Composable
fun PlebzIslandColors(content: @Composable () -> Unit) {
    val island = LocalPlebzIslandColors.current
    if (island == null || island === LocalPlezyColors.current) return content()
    val symbol = LocalPlebzSymbolAccent.current?.let { Color(it.on(island.isDark)) }
    CompositionLocalProvider(LocalPlebzSignalAccent provides (symbol ?: island.accent)) { ColorsTheme(island, content) }
}

/**
 * [PlezyTheme] for what is drawn over the video (the player's overlay, and the sheets it opens): pure white in every
 * role that has the text colour elsewhere, so the text, icons, timeline, primary and focus fills in it, Material's
 * components and every [PlezySurface][com.edde746.plezy.ui.components.PlezySurface] are white without naming a colour.
 */
@Composable
fun OnVideoTheme(content: @Composable () -> Unit) =
    // Plebz: the islands over the video keep its colours.
    CompositionLocalProvider(LocalPlebzIslandColors provides null) { ColorsTheme(onVideoColors, content) }

/** The colours over the video ([OnVideoTheme]). */
internal val onVideoColors = PlezyColorSet(OnVideoPalette)

/**
 * The app's type, shapes and motion in [colors] ([LocalPlezyColors] and Material's scheme from them), with their text
 * colour as the content colour wherever no Surface sets its own, the type in the interface language
 * ([InterfaceLocale]). A sheet or dialog, which the app's root composes, takes the [colors] of where it opens through
 * it, and focus looks as they say ([plezyFocusLook]). Clickable elements without an indication of their own get
 * Material's ripple, its focus layer drawn only while focus shows ([FocusVisibleRipple]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ColorsTheme(colors: PlezyColorSet, content: @Composable () -> Unit) {
    val language by InterfaceLocale.tag.collectAsState()
    // Plebz: the app's typeface (Inter) where the platform provides one.
    val family = LocalPlebzFontFamily.current
    val localized = remember(language, family) { typography.inFamily(family).inLocale(LocaleList(InterfaceLocale.glyphTag(language))) }
    val scheme = remember(colors) { colorScheme(colors) }
    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), typography = localized, shapes = shapes) {
        CompositionLocalProvider(
            LocalPlezyColors provides colors,
            LocalContentColor provides colors.text,
            LocalIndication provides FocusVisibleRipple,
        ) {
            CompositionLocalProvider(LocalFocusLook provides plezyFocusLook(), content = content)
        }
    }
}

/** Material's ripple, its focus layer drawn only while focus shows ([dev.edde746.focus.isFocusVisible]). */
private val FocusVisibleRipple = FocusVisibleIndication(ripple())

/**
 * Plebz: a cinema surface (the full-screen detail stage, the player's sheets): dark in every Monochrom mode, so in
 * Light it takes the Dark palette, with the coloured symbols as they are; on a dark theme [content] as it is.
 */
@Composable
fun PlebzCinema(detail: Boolean = false, content: @Composable () -> Unit) {
    val colors = LocalPlezyColors.current
    // Plebz: a detail page light with its test switch on, wherever Light paints the islands or the pages.
    if (detail && LocalAppearance.current.lightDetailPages) {
        val island = LocalPlebzIslandColors.current
        if (island == null) return content()
        return PlezyTheme(Palette.MONO_LIGHT, symbolAccent = LocalPlebzSymbolAccent.current) {
            Box(Modifier.fillMaxSize().background(LocalPlezyColors.current.background)) { content() }
        }
    }
    // Plebz: a cinema's sheets stay dark under Light's dark ground too.
    if (colors.isDark) return CompositionLocalProvider(LocalPlebzIslandColors provides null, content)
    PlezyTheme(Palette.MONO_DARK, symbolAccent = LocalPlebzSymbolAccent.current) {
        Box(Modifier.fillMaxSize().background(LocalPlezyColors.current.background)) { content() }
    }
}
