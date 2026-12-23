package com.edde746.plezy.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.edde746.plezy.ui.components.PlebzButtonLook
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalPlezyColors

/**
 * Plebz: a page's commands at its top right (Monochrom, design audit 2026-12-17: the navigation shows places, a page's
 * commands stand on the page): round glyph buttons, bare at rest, the focus pill on focus. Harness names
 * `page.action.<id>`.
 */
@Composable
internal fun PlebzPageActions(
    actions: List<PlebzPageAction>,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onDown: (() -> Unit)? = null,
) {
    if (actions.isEmpty()) return
    // Plebz: a page that sends Up here names the row ([focusRequester], its first glyph or the one used last) and takes
    // Down back ([onDown]): nothing below the glyphs lines up with them.
    val reach = Modifier
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester).focusRestorer() else Modifier)
        .then(
            if (onDown != null) {
                Modifier.onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || event.key != Key.DirectionDown) return@onKeyEvent false
                    onDown()
                    true
                }
            } else {
                Modifier
            },
        )
    Row(modifier.then(reach).focusGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        for (action in actions) PlebzGlyphButton(action.icon, action.label, action.onClick, Modifier.layoutProbe("page.action.${action.id}"))
    }
}

/** A command of [PlebzPageActions]: its [icon], its [label] (the button's description), and what it does. */
internal class PlebzPageAction(val id: String, val icon: ImageVector, val label: String, val onClick: () -> Unit)

/** Plebz: a round bare glyph button [PLEBZ_GLYPH_BUTTON] across, the text colour at rest, the focus pill on focus. */
@Composable
internal fun PlebzGlyphButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    PlezySurface(
        onClick = onClick,
        modifier = modifier.size(PLEBZ_GLYPH_BUTTON).semantics { contentDescription = label },
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = LocalPlezyColors.current.text,
        contentAlignment = Alignment.Center,
        grows = false,
        hitTarget = true,
        look = PlebzButtonLook.BARE,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(18.dp))
    }
}

internal val PLEBZ_GLYPH_BUTTON = 36.dp
