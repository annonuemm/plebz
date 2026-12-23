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
