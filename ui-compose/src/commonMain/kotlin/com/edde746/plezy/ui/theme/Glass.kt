package com.edde746.plezy.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp

/*
 * Plebz: the ground of sheets, dialogs and side panels: Monochrom's island (design audit 2026-12-17, B1), the theme's
 * opaque surface with a shadow instead of a hairline (on OLED black a faint white contour, as a shadow doesn't show).
 */

/** Plebz: the ground of a sheet, a dialog or a side panel in [shape]: [plebzIsland]'s, unclipped. */
@Composable
internal fun Modifier.paneGround(shape: Shape): Modifier {
    val colors = LocalPlezyColors.current
    return shadow(6.dp, shape, clip = false)
        .background(colors.surface, shape)
        .then(if (colors.background == Color.Black) Modifier.border(1.dp, Color.White.copy(alpha = 0.06f), shape) else Modifier)
}
