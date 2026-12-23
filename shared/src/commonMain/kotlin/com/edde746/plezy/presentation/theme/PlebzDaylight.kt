package com.edde746.plezy.presentation.theme

import com.edde746.plezy.presentation.livetv.localUtcOffsetSeconds
import kotlin.time.Clock

/**
 * Plebz: Monochrom's Automatic mode follows the device's clock, light from [DAY_STARTS] to [NIGHT_STARTS] (local
 * hours), dark otherwise: a fixed day, no location, no sunset tables.
 */
object PlebzDaylight {
    const val DAY_STARTS = 7
    const val NIGHT_STARTS = 19

    /** Night at local [hour] (0–23). */
    fun night(hour: Int): Boolean = hour < DAY_STARTS || hour >= NIGHT_STARTS

    /** Night now, on the device's clock and time zone. */
    fun nightNow(): Boolean {
        val millis = Clock.System.now().toEpochMilliseconds()
        val local = millis / 1000 + localUtcOffsetSeconds(millis)
        return night(((local / 3600) % 24).toInt().let { if (it < 0) it + 24 else it })
    }
}
