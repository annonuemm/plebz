package com.edde746.plezy.servers

import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.settings.ProfileSetting
import com.edde746.plezy.settings.ProfileSettingsRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.math.abs

/**
 * Plebz: Continue Watching entries hidden on this device (Plebz 2.x's store, under its key and in its shape), where the
 * server can't hide one itself: Jellyfin has no route for it, and a profile that keeps its progress on Simkl must not
 * change the account it shares.
 *
 * An entry is kept with the resume position it had when it was hidden. That is what keeps "hide" from meaning "never
 * show again": once the title is played anywhere its position moves, the kept one no longer matches, and the entry
 * comes back on its own.
 *
 * @param profileScope the active profile's settings scope; null without a profile, which hides nothing.
 */
class PlebzHiddenContinueWatching(private val settings: ProfileSettingsRepository, private val profileScope: () -> String?) {
    private val lock = Mutex()

    /** Hides [item] until its resume position moves. */
    suspend fun hide(item: MediaItem) {
        val scope = profileScope() ?: return
        lock.withLock { write(scope, read(scope) + (item.globalKey to positionOf(item))) }
    }

    /**
     * [items] without the entries hidden at their current position. An entry whose title has moved on is forgotten as
     * it is passed over, so the list can't grow without bound.
     */
    suspend fun visible(items: List<MediaItem>): List<MediaItem> {
        val scope = profileScope()
        if (scope == null || items.isEmpty()) return items
        val hidden = read(scope)
        if (hidden.isEmpty()) return items
        val movedOn = HashMap<String, Long>()
        val shown = items.filter { item ->
            val position = hidden[item.globalKey] ?: return@filter true
            if (abs(position - positionOf(item)) <= POSITION_TOLERANCE_MS) return@filter false
            movedOn[item.globalKey] = position
            true
        }
        // Only as read above: one hidden again meanwhile stays.
        if (movedOn.isNotEmpty()) lock.withLock { write(scope, read(scope).filterNot { (key, position) -> movedOn[key] == position }) }
        return shown
    }

    private suspend fun read(scope: String): Map<String, Long> =
        settings.value(scope, setting).orEmpty().mapNotNull { (key, value) -> (value as? JsonPrimitive)?.longOrNull?.let { key to it } }.toMap()

    private suspend fun write(scope: String, hidden: Map<String, Long>) =
        settings.set(scope, setting, hidden.takeIf { it.isNotEmpty() }?.let { JsonObject(it.mapValues { (_, position) -> JsonPrimitive(position) }) })

    companion object {
        val setting = ProfileSetting<JsonObject?>("hidden_continue_watching", null, JsonObject.serializer().nullable)

        /** Positions drift by a second or two between reports; anything larger is real viewing. */
        private const val POSITION_TOLERANCE_MS = 5000L

        /** The position of an entry not started yet (a next episode). */
        private const val NOT_STARTED = -1L

        private fun positionOf(item: MediaItem): Long = item.viewOffsetMs ?: NOT_STARTED
    }
}
