package com.edde746.plezy.presentation.livetv

import android.icu.text.DateFormat
import android.icu.util.TimeZone
import android.icu.util.ULocale
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

actual fun localUtcOffsetSeconds(epochMillis: Long): Int = java.util.TimeZone.getDefault().getOffset(epochMillis) / 1000

internal actual fun localizedTime(epochMillis: Long, offsetSeconds: Int, skeleton: String, locale: String): String =
    format("t\u0000$skeleton\u0000$locale\u0000$offsetSeconds", Date(epochMillis)) {
        DateFormat.getInstanceForSkeleton(skeleton, ULocale.forLanguageTag(locale))
            .apply { timeZone = TimeZone.getTimeZone("GMT").cloneAsThawed().apply { rawOffset = offsetSeconds * 1000 } }
    }

internal actual fun localizedDate(epochDay: Long, skeleton: String, locale: String): String =
    format("d\u0000$skeleton\u0000$locale", Date(epochDay * 86_400_000L)) {
        DateFormat.getInstanceForSkeleton(skeleton, ULocale.forLanguageTag(locale)).apply { timeZone = TimeZone.GMT_ZONE }
    }

// Plebz: one formatter per skeleton, language and offset, made once. Making one finds the skeleton's best pattern,
// which on the box took seconds for a guide's thousands of times (2026-12-18: 4.5 s on the way back from the player).
// A DateFormat isn't safe to share between threads, so each use holds it.
private val formats = ConcurrentHashMap<String, DateFormat>()

private inline fun format(key: String, date: Date, make: () -> DateFormat): String {
    val format = formats[key] ?: make().let { formats.putIfAbsent(key, it) ?: it }
    return synchronized(format) { format.format(date) }
}
