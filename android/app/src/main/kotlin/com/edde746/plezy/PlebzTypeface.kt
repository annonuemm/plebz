package com.edde746.plezy

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

/**
 * Plebz: the app's typeface, Inter (SIL Open Font License, `assets/fonts/Inter-OFL.txt`), one variable file whose weight
 * axis gives each weight the type uses. Android 7.1 reads only the file's default instance and draws the heavier weights
 * synthetically.
 */
internal object PlebzTypeface {
    @OptIn(ExperimentalTextApi::class)
    val inter: FontFamily = FontFamily(
        listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
            Font(R.font.inter_variable, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
        },
    )
}
