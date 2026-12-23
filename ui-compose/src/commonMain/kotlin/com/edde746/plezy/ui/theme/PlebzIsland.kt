package com.edde746.plezy.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.icons.PlezyIcons

/*
 * Plebz: Monochrom's one panel form, the island (design audit 2026-12-17, B1): round (28 dp), opaque in the theme's
 * surface, a shadow instead of a hairline (on OLED black a faint white contour, as a shadow doesn't show there). The
 * navigation island and its card, Live TV's group column and the live player's group list all take it, and their rows
 * the same rules: muted at rest, the one on show in the place fill, semibold, with a check; focus the pill opposite the
 * ground.
 */

/** The island's corner. */
val PLEBZ_ISLAND_CORNER = 28.dp

/** The island's shape. */
val PlebzIslandShape = RoundedCornerShape(PLEBZ_ISLAND_CORNER)

/**
 * Plebz: Monochrom's one tile corner (package C), for every tile that is not a poster: Explore's provider, studio and
 * genre tiles, the library's genre plates, Sport's games. A tile with a picture takes the posters' focus ring
 * (`focusRing`), a plate of words the focus fill ([com.edde746.plezy.ui.components.PlezySurface]).
 */
val PlebzTileShape = RoundedCornerShape(16.dp)

/** Draws [colors]' island ([fill], the surface by default) in [shape] under this element, clipped to it. */
fun Modifier.plebzIsland(colors: PlezyColorSet, shape: Shape = PlebzIslandShape, fill: Color = colors.surface): Modifier = this
    .shadow(6.dp, shape, clip = false)
    .background(fill, shape)
    .then(if (colors.background == Color.Black) Modifier.border(1.dp, Color.White.copy(alpha = 0.06f), shape) else Modifier)
    .clip(shape)

/**
 * A row of an island: a [height] pill [label] with [icon] before it where it has one, [trailing] at its end (a count, a
 * tag), and a check while it is [selected] (the one on show), which also takes the place fill and semibold. Muted at
 * rest; [LocalContentColor] (the focus pill's ink) while focused. [onLongClick] opens a menu where there is one.
 */
@Composable
fun PlebzIslandRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 30.dp,
    textSize: TextUnit = 13.sp,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    trailing: (@Composable (ink: Color, focused: Boolean) -> Unit)? = null,
) {
    val colors = LocalPlezyColors.current
    var focused by remember { mutableStateOf(false) }
    PlezySurface(
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .then(if (selected && colors.placeBorder.alpha > 0f) Modifier.border(1.dp, colors.placeBorder, CircleShape) else Modifier)
            .onFocusChanged { focused = it.isFocused },
        shape = CircleShape,
        color = if (selected) colors.place else Color.Transparent,
        contentColor = colors.text,
        role = Role.Tab,
        selected = selected,
        contentAlignment = Alignment.CenterStart,
        grows = false,
    ) {
        val lit = focused || selected
        val ink = if (lit) LocalContentColor.current else colors.textMuted
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, Modifier.size(15.dp), tint = plebzSymbolTint(lit, onFocusFill = focused) ?: ink)
                Spacer(Modifier.width(10.dp))
            }
            Text(
                label,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall.copy(fontSize = textSize, lineHeight = textSize * 1.25f, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing(ink, focused)
            }
            if (selected) {
                Spacer(Modifier.width(8.dp))
                Icon(PlezyIcons.Check, contentDescription = null, Modifier.size(15.dp), tint = ink)
            }
        }
    }
}
