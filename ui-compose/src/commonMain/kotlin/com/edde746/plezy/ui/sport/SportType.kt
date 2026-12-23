package com.edde746.plezy.ui.sport

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.edde746.plezy.ui.theme.PlezyColors

/**
 * Plebz: the Sport page's type, five sizes and no others (the user's report 2026-12-22: some fifteen, half a point
 * apart, some words spaced, some in capitals): the scoreboard 30, a tile's score 16, headings 14, words and the table
 * 12, small labels 10; all set without extra spacing. Beside the ink there is one quieter colour, [muted].
 */
internal object SportType {
    private val SCORE = 30.sp
    private val SCORE_PHONE = 26.sp
    private val TILE_SCORE = 16.sp
    private val HEADING = 14.sp
    private val BODY = 12.sp
    private val CAPTION = 10.sp

    /** The stage's clubs and their score, one line of one size. */
    @Composable
    fun score(wideTv: Boolean = true): TextStyle = of(if (wideTv) SCORE else SCORE_PHONE, FontWeight.Bold)

    val tileScore: TextStyle @Composable get() = of(TILE_SCORE, FontWeight.Bold)

    val heading: TextStyle @Composable get() = of(HEADING, FontWeight.Bold)

    val body: TextStyle @Composable get() = of(BODY, FontWeight.Normal)

    val caption: TextStyle @Composable get() = of(CAPTION, FontWeight.Normal)

    val muted: Color @Composable get() = PlezyColors.Text.copy(alpha = 0.66f)

    @Composable
    private fun of(size: TextUnit, weight: FontWeight): TextStyle =
        LocalTextStyle.current.copy(fontSize = size, lineHeight = size * 1.3f, fontWeight = weight, letterSpacing = 0.sp)
}
