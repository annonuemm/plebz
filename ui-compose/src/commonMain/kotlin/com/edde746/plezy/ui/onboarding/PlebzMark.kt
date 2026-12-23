package com.edde746.plezy.ui.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.edde746.plezy.ui.icons.pathNodes
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.PlebzLogoGeometry as Logo

/**
 * Plebz's mark (the user's pick 2026-12-19, "Der rote Punkt"): the play triangle drawn as one thick
 * round-ended stroke, its stem running down like a "p", in the text's ink, its open end a dot in live red
 * ([Logo], the geometry the start intro and the launcher icon share). The viewport is the stroke's outer box, so the
 * mark fills it edge to edge.
 */
internal object PlebzMark {
    private const val LEFT = -13.5f
    private const val TOP = -9.9f
    private const val WIDTH = 112.34f
    private const val HEIGHT = 127.4f

    /** Width over height, for sizing the mark by its height. */
    const val ASPECT: Float = WIDTH / HEIGHT

    private val made = HashMap<Pair<Color, Color>, ImageVector>()

    /** The mark in [ink] with its dot in [dot]; one vector per pair of colours. */
    fun vector(ink: Color, dot: Color): ImageVector = made.getOrPut(ink to dot) {
        ImageVector.Builder(defaultWidth = 88.dp, defaultHeight = 100.dp, viewportWidth = WIDTH, viewportHeight = HEIGHT)
            .addGroup(translationX = -LEFT, translationY = -TOP)
            .addPath(
                pathNodes(Logo.MARK),
                fill = null,
                stroke = SolidColor(ink),
                strokeLineWidth = Logo.STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .addPath(pathNodes(DOT), fill = SolidColor(dot))
            .clearGroup()
            .build()
    }

    private val DOT = "M${Logo.DOT_X - Logo.DOT_R},${Logo.DOT_Y} A${Logo.DOT_R},${Logo.DOT_R} 0 1,0 ${Logo.DOT_X + Logo.DOT_R},${Logo.DOT_Y} " +
        "A${Logo.DOT_R},${Logo.DOT_R} 0 1,0 ${Logo.DOT_X - Logo.DOT_R},${Logo.DOT_Y} Z"
}

/** Plebz's mark [height] tall, in the theme's text ink with the live-red dot. */
@Composable
internal fun PlebzMarkImage(height: Dp, modifier: Modifier = Modifier, ink: Color = LocalPlezyColors.current.text) {
    Image(PlebzMark.vector(ink, LocalPlezyColors.current.live), contentDescription = null, modifier.size(height * PlebzMark.ASPECT, height))
}
