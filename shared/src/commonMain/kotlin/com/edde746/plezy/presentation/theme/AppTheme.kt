package com.edde746.plezy.presentation.theme

import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.settings.ThemeMode

/**
 * The theme the app paints ([resolve]): the effective [mode] and its [palette], null for System, which follows the
 * platform between [Palette.LIGHT] and [Palette.DARK] ([paletteFor]). [lockedStored] is the stored choice while only a
 * missing Supporter entitlement keeps it off screen, so a theme picker can mark it as still saved.
 */
data class AppTheme(val mode: ThemeMode, val palette: Palette?, val lockedStored: ThemeMode?) {
    /**
     * The palette on screen, System resolved against the platform's [systemDark]; Plebz: Monochrom's Automatic against
     * [night] (the device's clock, [PlebzDaylight]), as a TV box rarely has a system dark mode.
     */
    fun paletteFor(systemDark: Boolean, night: Boolean = systemDark): Palette = palette ?: when (mode) {
        ThemeMode.MONO_AUTO -> if (night) Palette.MONO_DARK else Palette.MONO_LIGHT
        else -> if (systemDark) Palette.DARK else Palette.LIGHT
    }

    /**
     * The light and dark slots a platform theme fills, for a platform that switches them itself: a dark palette fills
     * the dark slot with Light as the light one, a light palette the light slot with Dark as the dark one; System fills
     * both with Light and Dark.
     */
    val light: Palette get() = palette?.takeUnless { it.isDark } ?: if (mono) Palette.MONO_LIGHT else Palette.LIGHT
    val dark: Palette get() = palette?.takeIf { it.isDark } ?: if (mono) Palette.MONO_DARK else Palette.DARK

    /** Plebz: one of the Monochrom modes. */
    val mono: Boolean get() = mode in ThemeMode.PLEBZ_MONO

    companion object {
        /**
         * What [stored] (null: never chosen) paints. A Supporter perk ([ThemeMode.isSupporterPerk]) paints only while
         * [unlocked], Custom only with a saved [custom] palette; otherwise the device's default
         * ([AppSettings.defaultThemeMode]) paints, and the stored choice is never rewritten, so regaining the
         * entitlement brings it back.
         */
        fun resolve(stored: ThemeMode?, custom: Palette?, unlocked: Boolean, tv: Boolean): AppTheme {
            val fallback = AppSettings.defaultThemeMode(tv)
            // Plebz: migrate retired Glas selections transparently to their Clean M3 Graphite counterpart.
            val chosen = (stored ?: fallback).migrateLegacy()
            val missingCustom = chosen == ThemeMode.CUSTOM && custom == null
            val locked = chosen.isSupporterPerk && !unlocked
            val mode = if (locked || missingCustom) fallback else chosen
            val lockedStored = chosen.takeIf { locked && !missingCustom && it != mode }
            return AppTheme(mode, paletteOf(mode, custom), lockedStored)
        }

        private fun paletteOf(mode: ThemeMode, custom: Palette?): Palette? = when (mode) {
            ThemeMode.SYSTEM -> null
            ThemeMode.LIGHT -> Palette.LIGHT
            ThemeMode.DARK -> Palette.DARK
            ThemeMode.OLED -> Palette.OLED
            ThemeMode.EMBER -> Palette.EMBER
            ThemeMode.GLACIER -> Palette.GLACIER
            ThemeMode.FOREST -> Palette.FOREST
            ThemeMode.PLUM -> Palette.PLUM
            ThemeMode.PAPER -> Palette.PAPER
            // Plebz: Clean Material 3 Expressive palettes (legacy Glas aliases migrate above).
            ThemeMode.GRAPHIT_BLAU, ThemeMode.GLAS_EISBLAU, ThemeMode.GLAS_GRAU -> Palette.GRAPHIT_BLAU
            ThemeMode.GRAPHIT_MINT, ThemeMode.GLAS_MINT -> Palette.GRAPHIT_MINT
            ThemeMode.GRAPHIT_BERNSTEIN -> Palette.GRAPHIT_BERNSTEIN
            ThemeMode.GRAPHIT_KORALLE, ThemeMode.GLAS_ROT -> Palette.GRAPHIT_KORALLE
            ThemeMode.GRAPHIT_FLIEDER, ThemeMode.GLAS_FLIEDER, ThemeMode.GLAS_PLEBZ -> Palette.GRAPHIT_FLIEDER
            ThemeMode.OLED_BLAU -> Palette.OLED_BLAU
            ThemeMode.OLED_MINT -> Palette.OLED_MINT
            ThemeMode.OLED_BERNSTEIN -> Palette.OLED_BERNSTEIN
            ThemeMode.OLED_KORALLE -> Palette.OLED_KORALLE
            ThemeMode.OLED_FLIEDER -> Palette.OLED_FLIEDER
            ThemeMode.CUSTOM -> custom
            // Plebz: Monochrom; Automatic follows the clock ([paletteFor]).
            ThemeMode.MONO_AUTO -> null
            ThemeMode.MONO_LIGHT -> Palette.MONO_LIGHT
            ThemeMode.MONO_DARK -> Palette.MONO_DARK
            ThemeMode.MONO_OLED -> Palette.MONO_OLED
        }
    }
}
