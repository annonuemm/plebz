package com.edde746.plezy.launcher.saver

import com.edde746.plezy.format.formatDurationTextual
import com.edde746.plezy.launcher.LauncherRowId
import com.edde746.plezy.settings.SaverShows
import com.edde746.plezy.strings.T
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** Plebz: what OK does on a scene. */
enum class SaverOk { OPEN, TUNE, RESUME, NOTHING }

/** Plebz: a club on the screensaver's game: [crest] an artwork key. */
data class SaverTeam(val name: String, val crest: String?, val colour: Int?)

data class SaverGame(val home: SaverTeam, val away: SaverTeam, val score: String?)

/** Plebz: one line of "Heute Abend". */
data class SaverDate(val atMillis: Long, val title: String, val place: String?)

/** Plebz: one picture of the screensaver, or the clock ([picture], [game] and [dates] all empty). */
data class SaverScene(
    val id: String,
    val title: String,
    /** Why it is here, in one sentence. */
    val reason: String,
    /** The artwork's key ([com.edde746.plezy.launcher.launcherPayload]'s). */
    val picture: String? = null,
    val logo: String? = null,
    val link: String? = null,
    val ok: SaverOk = SaverOk.NOTHING,
    /** Something is on right now: the red dot stays. */
    val live: Boolean = false,
    val game: SaverGame? = null,
    val dates: List<SaverDate> = emptyList(),
) {
    val isClock: Boolean get() = picture == null && game == null && dates.isEmpty()

    companion object {
        val CLOCK = SaverScene("clock", "", "")
    }
}

/** Plebz: a title paused under the screensaver: it comes first, and OK plays on. */
data class SaverPaused(val id: String, val title: String, val leftMillis: Long?)

/**
 * Plebz: which scene comes next (the screensaver "Leinwand"). What is paused comes first; then in turn Continue
 * Watching, a title of the libraries, what is on, something new, and what is still to come today. A running game of the
 * favourite club takes every second turn. Nothing comes twice in a row while there is anything else.
 *
 * It says nothing that is no longer true: games and channels go three minutes after the rows were last written, "new" a
 * day after. Titles for adults, and a locked profile's anything, never show; an episode shows its series' picture and
 * its number alone. [localHour] and [clock] read a time in the device's zone.
 */
class SaverPlan(
    private val shows: SaverShows,
    private val clock: (epochMillis: Long) -> String,
    private val localHour: (epochMillis: Long) -> Int,
) {
    private var rows: Map<String, List<JsonObject>> = emptyMap()
    private var updatedAt = 0L
    private var locked = false
    private var paused: SaverPaused? = null
    private var pausedShown = false

    private var turn = 0
    private var sinceClub = 1
    private val cursors = HashMap<Pool, Int>()
    private val history = ArrayList<String>()
    private var at = -1

    private enum class Pool { CONTINUE, LIBRARY, LIVE, NEW, TONIGHT }

    /** Takes the rows as they were written last; null for none (signed out). */
    fun take(snapshot: String?) {
        val json = snapshot?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
        locked = (json?.get("locked") as? JsonPrimitive)?.booleanOrNull == true
        updatedAt = (json?.get("updatedAt") as? JsonPrimitive)?.longOrNull ?: 0
        rows = (json?.get("rows") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.associate { row ->
            row.text("id").orEmpty() to (row["items"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        }
    }

    fun pause(paused: SaverPaused?) {
        this.paused = paused
    }

    /** The scene to show now, [now] in epoch milliseconds; the clock when there is nothing else. */
    fun next(now: Long): SaverScene {
        if (at in 0 until history.lastIndex) {
            // After steps back: forward again along the same way.
            for (i in at + 1..history.lastIndex) {
                find(history[i], now)?.let {
                    at = i
                    return it
                }
            }
        }
        val scene = choose(now)
        history += scene.id
        if (history.size > HISTORY) history.removeAt(0)
        at = history.lastIndex
        return scene
    }

    /** The scene before the one on show, null when there is none that still holds. */
    fun previous(now: Long): SaverScene? {
        for (i in at - 1 downTo 0) {
            find(history[i], now)?.let {
                at = i
                return it
            }
        }
        return null
    }

    /** The scene [id] as the rows have it now (a goal, a programme that ended), null when it no longer holds. */
    fun find(id: String, now: Long): SaverScene? = if (id == SaverScene.CLOCK.id) SaverScene.CLOCK else all(now).values.flatten().firstOrNull { it.id == id } ?: pausedScene()?.takeIf { it.id == id }

    /** A game or a channel is on: the rows are worth reading again. */
    fun follows(now: Long): Boolean = all(now)[Pool.LIVE].orEmpty().isNotEmpty()

    private fun choose(now: Long): SaverScene {
        if (shows == SaverShows.CLOCK || locked) return SaverScene.CLOCK
        if (!pausedShown) {
            pausedShown = true
            pausedScene()?.let { return it }
        }
        val pools = all(now)
        val last = history.lastOrNull()
        val club = pools[Pool.LIVE].orEmpty().firstOrNull { it.id in clubGames(now) }
        if (club != null && sinceClub >= 1 && last != club.id) {
            sinceClub = 0
            return club
        }
        sinceClub++
        repeat(ORDER.size * 2) {
            val pool = ORDER[turn % ORDER.size]
            turn++
            val scenes = pools[pool].orEmpty().filter { it.id != club?.id }
            if (scenes.isEmpty()) return@repeat
            repeat(scenes.size) {
                val index = cursors.getOrElse(pool) { 0 }
                cursors[pool] = index + 1
                val scene = scenes[index % scenes.size]
                if (scene.id != last) return scene
            }
        }
        // One scene alone: it stays rather than the clock taking turns with it.
        return pools.values.flatten().firstOrNull() ?: SaverScene.CLOCK
    }

    private fun clubGames(now: Long): Set<String> =
        items(LauncherRowId.LIVE_NOW).filter { it.flag("favourite") && it.flag("live") && now - updatedAt < LIVE_FOR }.mapNotNull { it.text("id") }.toSet()

    private fun pausedScene(): SaverScene? {
        val paused = paused ?: return null
        val item = (items(LauncherRowId.CONTINUE) + items(LauncherRowId.LIBRARY) + items(LauncherRowId.NEW)).firstOrNull { it.text("id") == paused.id }
        if (item?.flag("adult") == true) return null
        return SaverScene(
            "paused:${paused.id}",
            item?.text("title") ?: paused.title,
            join(T.plebzSaver.paused, paused.leftMillis?.let(::left)),
            picture = item?.key("backdrop"),
            logo = item?.key("logo"),
            ok = SaverOk.RESUME,
        ).takeIf { it.picture != null }
    }

    private fun all(now: Long): Map<Pool, List<SaverScene>> {
        if (shows == SaverShows.CLOCK || locked) return emptyMap()
        val seen = HashSet<String>()
        fun titles(row: String, reason: (JsonObject) -> String?) = items(row).filter { !it.flag("adult") && it.key("backdrop") != null && seen.add(it.showKey()) }.mapNotNull { item ->
            reason(item)?.let { titleScene(item, it) }
        }
        val pools = HashMap<Pool, List<SaverScene>>()
        pools[Pool.CONTINUE] = titles(LauncherRowId.CONTINUE, ::resumeReason)
        pools[Pool.NEW] = if (now - updatedAt < NEW_FOR) titles(LauncherRowId.NEW) { newReason(it, now) } else emptyList()
        pools[Pool.LIBRARY] = titles(LauncherRowId.LIBRARY) { T.plebzSaver.library }
        if (shows == SaverShows.ALL) {
            pools[Pool.LIVE] = if (now - updatedAt < LIVE_FOR) items(LauncherRowId.LIVE_NOW).mapNotNull { liveScene(it, now) } else emptyList()
            pools[Pool.TONIGHT] = listOfNotNull(tonight(now))
        }
        return pools
    }

    private fun titleScene(item: JsonObject, reason: String) = SaverScene(
        item.text("id").orEmpty(), item.text("title").orEmpty(), reason,
        picture = item.key("backdrop"), logo = item.key("logo"),
        link = item.text("details") ?: item.text("open"), ok = SaverOk.OPEN,
    )

    private fun resumeReason(item: JsonObject): String {
        val season = item.int("season")
        val episode = item.int("episode")
        val duration = item.long("durationMs")
        val offset = item.long("offsetMs")
        val left = if (duration != null && offset != null && offset > 0) left(duration - offset) else null
        return when {
            season == null || episode == null -> join(T.plebzSaver.resume, left)
            left == null -> T.plebzSaver.nextEpisode(season = season.toString(), episode = episode.toString())
            else -> join(T.plebzSaver.resumeEpisode(season = season.toString(), episode = episode.toString()), left)
        }
    }

    private fun newReason(item: JsonObject, now: Long): String? {
        val added = item.long("addedAt") ?: return null
        // Calendar days: what came last evening is "since yesterday" after midnight.
        val hours = (now - added) / HOUR
        val days = ((hours + 23 - localHour(now)) / 24).coerceAtLeast(0)
        return when (days) {
            0L -> T.plebzSaver.newToday
            1L -> T.plebzSaver.newYesterday
            else -> T.plebzSaver.newDays(n = days.toString())
        }
    }

    private fun liveScene(item: JsonObject, now: Long): SaverScene? {
        if (!item.flag("live")) return null
        val id = item.text("id") ?: return null
        val link = item.text("open")
        if (item.text("kind") == "game") {
            val home = item.team("home") ?: return null
            val away = item.team("away") ?: return null
            return SaverScene(
                id, item.text("title").orEmpty(), join(item.text("league").orEmpty(), item.text("subtitle")),
                link = link, ok = SaverOk.TUNE, live = true, game = SaverGame(home, away, item.text("score")),
            )
        }
        val until = item.long("endsAt")
        val picture = item.key("backdrop") ?: return null
        if (until != null && until <= now) return null
        val channel = item.text("subtitle").orEmpty()
        val reason = if (until != null) T.plebzSaver.channelUntil(channel = channel, time = clock(until)) else T.plebzSaver.channel(channel = channel)
        return SaverScene(id, item.text("title").orEmpty(), reason, picture = picture, link = link, ok = SaverOk.TUNE, live = true)
    }

    /** What is still to come today: the reminders and the games, the earliest three. */
    private fun tonight(now: Long): SaverScene? {
        val midnight = now + (24 - localHour(now)) * HOUR
        val coming = (items(LauncherRowId.REMINDERS) + items(LauncherRowId.LIVE_NOW).filter { !it.flag("live") && it.text("kind") == "game" })
            .mapNotNull { item ->
                val starts = item.long("startsAt")?.takeIf { it in now + 1..<midnight } ?: return@mapNotNull null
                SaverDate(starts, item.text("title").orEmpty(), item.text("league") ?: item.text("subtitle"))
            }
            .sortedBy { it.atMillis }.distinct().take(DATES)
        if (coming.isEmpty()) return null
        val evening = coming.all { localHour(it.atMillis) >= EVENING }
        return SaverScene("tonight", if (evening) T.plebzSaver.tonight else T.plebzSaver.today, "", dates = coming)
    }

    private fun items(row: String): List<JsonObject> = rows[row].orEmpty()

    companion object {
        private val ORDER = listOf(Pool.CONTINUE, Pool.LIBRARY, Pool.LIVE, Pool.NEW, Pool.LIBRARY, Pool.TONIGHT)
        private const val HOUR = 3_600_000L
        private const val LIVE_FOR = 3 * 60_000L
        private const val NEW_FOR = 24 * HOUR
        private const val HISTORY = 40
        private const val DATES = 3
        private const val EVENING = 17

        /** The night's hours, when only the clock shows. */
        fun isNight(hour: Int): Boolean = hour >= 23 || hour < 6

        private fun left(millis: Long): String = T.plebzSaver.left(time = formatDurationTextual(millis.coerceAtLeast(60_000)))

        private fun join(first: String, second: String?): String = listOfNotNull(first.ifEmpty { null }, second?.ifEmpty { null }).joinToString(" · ")

        private fun JsonElement?.primitive(): JsonPrimitive? = this as? JsonPrimitive
        private fun JsonObject.text(name: String): String? = get(name).primitive()?.contentOrNull?.ifEmpty { null }
        private fun JsonObject.long(name: String): Long? = get(name).primitive()?.longOrNull
        private fun JsonObject.int(name: String): Int? = get(name).primitive()?.intOrNull
        private fun JsonObject.flag(name: String): Boolean = get(name).primitive()?.booleanOrNull == true
        private fun JsonObject.key(name: String): String? = text(name)?.substringAfterLast('/')

        /** A series once, whichever of its episodes a row names. */
        private fun JsonObject.showKey(): String = text("backdrop").orEmpty()

        private fun JsonObject.team(name: String): SaverTeam? = (get(name) as? JsonObject)?.let { team ->
            SaverTeam(team.text("short") ?: team.text("name") ?: return null, team.key("image"), team.text("colour")?.removePrefix("#")?.toIntOrNull(16))
        }
    }
}
