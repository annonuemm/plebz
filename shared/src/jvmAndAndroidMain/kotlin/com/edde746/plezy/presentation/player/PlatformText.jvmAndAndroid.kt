package com.edde746.plezy.presentation.player

import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

internal actual fun localizedDecimal(value: Double, minFractionDigits: Int, maxFractionDigits: Int, locale: String): String =
    DecimalFormats.of(locale, minFractionDigits, maxFractionDigits).format(value)

/**
 * Plebz: the formats made so far, per thread (a NumberFormat isn't thread-safe). Making one is costly on Android (ICU
 * looks up the locale's symbols and currencies): the player's option lists format hundreds of numbers when a playback
 * starts, and a new format for each cost a TV box some 0.4 s on the main thread (profile 2026-12-19).
 */
private object DecimalFormats {
    private data class Key(val locale: String, val min: Int, val max: Int)

    private val made = ThreadLocal.withInitial { HashMap<Key, NumberFormat>() }

    fun of(locale: String, min: Int, max: Int): NumberFormat = made.get().getOrPut(Key(locale, min, max)) {
        NumberFormat.getNumberInstance(Locale.forLanguageTag(locale)).apply {
            minimumFractionDigits = min
            maximumFractionDigits = max
            roundingMode = RoundingMode.HALF_UP
        }
    }
}
