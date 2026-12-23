package com.edde746.plezy.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.presentation.detail.InfoRowUi
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.PlebzIslandColors
import com.edde746.plezy.ui.theme.plebzIsland

/**
 * Plebz: a person page's facts (born, died, birthplace, …) as an island (Monochrom's one panel form, package C): label
 * muted in a column of its own, the value beside it in two lines at most. One for the Plex and the Seerr person page.
 */
@Composable
internal fun PlebzFactIsland(facts: List<InfoRowUi>, tag: String, modifier: Modifier = Modifier) {
    PlebzIslandColors {
        val colors = LocalPlezyColors.current
        Column(
            modifier
                .fillMaxWidth()
                .plebzIsland(colors)
                .padding(horizontal = 22.dp, vertical = 16.dp)
                .testTag(tag),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            for (fact in facts) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        fact.label,
                        Modifier.width(96.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        fact.value,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                        color = colors.text.copy(alpha = 0.92f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
