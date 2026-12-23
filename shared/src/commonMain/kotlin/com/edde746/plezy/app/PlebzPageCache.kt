package com.edde746.plezy.app

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/**
 * Plebz: what a pushed Explore page loaded (a Plex section's rows, a Seerr shelf's), kept for a while, so that coming
 * back to it from a detail page shows it at once and the cursor finds the card it left instead of the first one while
 * the page loaded again. A few pages, the newest kept, each for [maxAge]; cleared whenever the session's cached answers
 * are (a profile switch, a rebind). Used on the main thread only.
 */
class PlebzPageCache(private val capacity: Int = 6, private val maxAge: Duration = 10.minutes, private val clock: TimeSource = TimeSource.Monotonic) {
    private class Entry(val value: Any, val mark: kotlin.time.TimeMark)

    private val entries = LinkedHashMap<String, Entry>()

    /** The page stored under [key] while it is young enough, else null. */
    operator fun get(key: String): Any? {
        val entry = entries[key] ?: return null
        if (entry.mark.elapsedNow() > maxAge) {
            entries.remove(key)
            return null
        }
        // Newest use last.
        entries.remove(key)
        entries[key] = entry
        return entry.value
    }

    fun put(key: String, value: Any) {
        entries.remove(key)
        entries[key] = Entry(value, clock.markNow())
        while (entries.size > capacity) entries.remove(entries.keys.first())
    }

    fun clear() = entries.clear()
}
