package com.edde746.plezy.ui.adaptive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.PlebzFork
import com.edde746.plezy.model.FormFactor

/**
 * Plebz: whether a TV layout takes Plebz 2.x's arrangement ([PlebzFork.tvArrangement]). Plezy's own tests of its TV
 * screens provide false, so they keep describing the arrangement Plezy draws.
 */
val LocalPlebzTvArrangement = staticCompositionLocalOf { PlebzFork.tvArrangement }

/**
 * Plebz: the screens' margin at their sides in the TV arrangement, for Plezy's 48 dp: Plebz 2.x's flush inset (24 at its
 * smallest scale, 0.85), the place capsule's and the header's distance from the edges.
 */
val PLEBZ_TV_MARGIN = 20.dp

/** Plebz: the TV layout in Plebz 2.x's arrangement ([LocalPlebzTvArrangement]). */
val plebzTvArrangement: Boolean
    @Composable @ReadOnlyComposable
    get() = LocalPlebzTvArrangement.current && LocalWindowLayout.current.formFactor == FormFactor.TV

/**
 * Plebz: whether these rows stand under a spotlight (Home, Explore, a library's recommended rows). They stand closer
 * there, a heading without air of its own above it, and what that frees goes to the covers ([PLEBZ_COVER_BONUS]).
 */
val LocalPlebzSpotlightRows = staticCompositionLocalOf { false }

/** Plebz: the gap between rows under a spotlight, beside the room a row keeps for its focused cover's growth. */
val PLEBZ_ROW_GAP = 8.dp

/** Plebz: how much wider than a grid's column a cover is in a row under a spotlight; a row need not end at the margin. */
val PLEBZ_COVER_BONUS = 12.dp
