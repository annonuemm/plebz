package com.edde746.plezy.ui.libraries

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.ui.components.PlebzButtonLook
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.plebzSymbolTint

/**
 * Plebz: Monochrom's one tab or filter pill (package C), for library tabs, the Merkliste's kinds, Seerr's Filme/Serien
 * and the person pages' filters. Bare at rest in the muted ink; the one on show in the place fill with its edge of light,
 * its words semibold; focus is [PlezySurface]'s pill, never growth. [icon] stands before the words; with
 * [labelShown] false only the icon shows (the library tabs name only the tab on show). [count] follows the words in
 * a lighter weight.
 */
@Composable
internal fun PlebzTabPill(
    label: String,
    current: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    labelShown: Boolean = true,
    count: Int? = null,
    height: Dp = PLEBZ_BAND_HEIGHT,
) {
    val colors = LocalPlezyColors.current
    var focused by remember { mutableStateOf(false) }
    PlezySurface(
        onClick = onClick,
        modifier = modifier
            .height(height)
            .widthIn(min = height)
            .onFocusChanged { focused = it.isFocused },
        shape = CircleShape,
        color = if (current) colors.place else Color.Transparent,
        contentColor = colors.text,
        role = Role.Tab,
        selected = current,
        contentAlignment = Alignment.Center,
        grows = false,
        look = if (current) PlebzButtonLook.EDGE else PlebzButtonLook.BARE,
    ) {
        val ink = if (focused || current) LocalContentColor.current else colors.textMuted
        Row(
            Modifier.padding(horizontal = if (labelShown) 12.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // "Farbige Symbole" (M1b): the lit symbol (focused or on show) in the accent.
            if (icon != null) {
                Icon(icon, contentDescription = null, Modifier.size(16.dp), tint = plebzSymbolTint(lit = focused || current, onFocusFill = focused) ?: ink)
            }
            if (labelShown) {
                Text(
                    buildAnnotatedString {
                        append(label)
                        if (count != null) withStyle(SpanStyle(fontWeight = FontWeight.Normal, color = ink.copy(alpha = 0.72f))) { append("  $count") }
                    },
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = ink,
                    maxLines = 1,
                )
            }
        }
    }
}
