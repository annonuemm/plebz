package com.edde746.plezy.launcher

import com.edde746.plezy.links.DeepLink
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Plebz: the rows this app keeps for a launcher signed with its key and for its own screensaver (Plebz 2.x's
 * `HomeRows`): one JSON snapshot, and the addresses of the pictures it names by key. The addresses carry server
 * credentials and never leave the app: the platform keeps them sealed and serves the pictures itself.
 *
 * Schema 1 is Plebz 2.x's, so a launcher reads either app with one reader; fields may be added, never renamed.
 */
interface LauncherRows {
    /** Where the snapshot's pictures are served from: `content://<authority>/art/<key>`. */
    val artBase: String

    /** What is written from now on is [owner]'s (a key, not a name); what is kept of another's goes. */
    fun begin(owner: String)

    /** Replaces what is kept. Returns at once; the work runs in the background, the latest winning. */
    fun publish(snapshot: String, sources: Map<String, String>)

    /** Empties what is kept: signed out, or a profile whose rows may not show. */
    fun clear()

    /** A launcher in front asks for fresh rows ([onRefresh]); taken only while the app runs. */
    var onRefresh: (() -> Unit)?
}

/** Plebz: a picture's shape on a tile. */
enum class LauncherShape(val id: String) { POSTER("poster"), LANDSCAPE("landscape"), LOGO("logo") }

/** Plebz: a club on a game's tile. */
data class LauncherTeam(val name: String, val short: String, val crest: String?, val colour: Long?)

/**
 * Plebz: one tile. Times are epoch milliseconds, pictures addresses (written by key). [kind] is `movie`, `episode`,
 * `show`, `season`, `game` or `channel`; [open] the link OK follows, [play] and [details] the ones a menu offers.
 */
data class LauncherTile(
    val id: String,
    val kind: String,
    val title: String,
    val open: String,
    val subtitle: String? = null,
    val image: String? = null,
    val shape: LauncherShape? = null,
    val backdrop: String? = null,
    val logo: String? = null,
    val summary: String? = null,
    val facts: List<String> = emptyList(),
    val badge: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val progress: Double? = null,
    val durationMs: Long? = null,
    val offsetMs: Long? = null,
    val startsAt: Long? = null,
    val endsAt: Long? = null,
    val addedAt: Long? = null,
    /** When it was last watched: a launcher sorts it among other apps' titles by this. */
    val watchedAt: Long? = null,
    val live: Boolean? = null,
    val home: LauncherTeam? = null,
    val away: LauncherTeam? = null,
    val score: String? = null,
    val league: String? = null,
    /** The favourite club plays. */
    val favourite: Boolean = false,
    /** Rated for adults only: never on a screensaver. */
    val adult: Boolean = false,
    val play: String? = null,
    val details: String? = null,
)

/** Plebz: one row; [selected] marks the one of a group to open on (the favourite club's league). */
data class LauncherRow(val id: String, val title: String, val tiles: List<LauncherTile>, val subtitle: String? = null, val selected: Boolean = false)

/** Plebz: everything one snapshot holds, before its time is written on it. */
data class LauncherContent(
    /** The profile's name, for a launcher to show; null without one. */
    val profile: String? = null,
    /** There are other profiles to switch to. */
    val switchable: Boolean = false,
    /** Only the clock may show: the profile asks for its PIN when the app opens. */
    val locked: Boolean = false,
    val rows: List<LauncherRow> = emptyList(),
)

/** Plebz: a snapshot written out: [json] with its time, [sources] the pictures' addresses by key. */
data class LauncherPayload(val json: String, val sources: Map<String, String>)

/** Plebz: [content] as the snapshot of [updatedAt] (epoch milliseconds), its pictures under [artBase]. */
fun launcherPayload(content: LauncherContent, artBase: String, updatedAt: Long): LauncherPayload {
    val sources = LinkedHashMap<String, String>()
    fun art(address: String?): String? {
        if (address.isNullOrEmpty()) return null
        val key = launcherArtKey(address)
        sources[key] = address
        return "$artBase/$key"
    }
    val json = buildJsonObject {
        put("schema", SCHEMA)
        put("updatedAt", updatedAt)
        if (content.locked) put("locked", true)
        content.profile?.let { name ->
            put(
                "profile",
                buildJsonObject {
                    put("name", name)
                    if (content.switchable) put("switchable", true)
                },
            )
        }
        put("rows", buildJsonArray { for (row in content.rows) add(row.toJson(::art)) })
    }
    return LauncherPayload(json.toString(), sources)
}

private fun LauncherRow.toJson(art: (String?) -> String?): JsonObject = buildJsonObject {
    put("id", id)
    put("title", title)
    subtitle?.let { put("subtitle", it) }
    if (selected) put("selected", true)
    put("items", buildJsonArray { for (tile in tiles) add(tile.toJson(art)) })
}

private fun LauncherTile.toJson(art: (String?) -> String?): JsonObject = buildJsonObject {
    put("id", id)
    put("kind", kind)
    put("title", title)
    subtitle?.let { put("subtitle", it) }
    art(image)?.let { put("image", it) }
    shape?.let { put("imageShape", it.id) }
    season?.let { put("season", it) }
    episode?.let { put("episode", it) }
    progress?.let { put("progress", it) }
    startsAt?.let { put("startsAt", it) }
    endsAt?.let { put("endsAt", it) }
    addedAt?.let { put("addedAt", it) }
    watchedAt?.let { put("watchedAt", it) }
    live?.let { put("live", it) }
    home?.let { put("home", it.toJson(art)) }
    away?.let { put("away", it.toJson(art)) }
    score?.let { put("score", it) }
    art(backdrop)?.let { put("backdrop", it) }
    summary?.let { put("summary", it) }
    if (facts.isNotEmpty()) put("facts", JsonArray(facts.map(::JsonPrimitive)))
    badge?.let { put("badge", it) }
    league?.let { put("league", it) }
    art(logo)?.let { put("logo", it) }
    durationMs?.let { put("durationMs", it) }
    offsetMs?.let { put("offsetMs", it) }
    if (favourite) put("favourite", true)
    if (adult) put("adult", true)
    put("open", open)
    play?.let { put("play", it) }
    details?.let { put("details", it) }
}

private fun LauncherTeam.toJson(art: (String?) -> String?): JsonObject = buildJsonObject {
    put("name", name)
    if (short != name) put("short", short)
    art(crest)?.let { put("image", it) }
    colour?.let { put("colour", "#" + (it and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()) }
}

private const val SCHEMA = 1

/** Plebz: the link of the tile [cardId] of "Jetzt live" or of a reminder: its kind and a key, not the source it is of. */
internal fun launcherCardLink(kind: String, cardId: String): String = DeepLink.Now(launcherCardKey(kind, cardId)).toUrl()

internal fun launcherCardKey(kind: String, cardId: String): String = "$kind-" + launcherArtKey(cardId).take(20)

internal const val CARD_CHANNEL = "channel"
internal const val CARD_GAME = "game"
internal const val CARD_REMINDER = "reminder"

/** Plebz: the key an artwork [address] goes by: 40 hex digits, telling nothing of the address. */
internal fun launcherArtKey(address: String): String = com.edde746.plezy.data.recovery.digest(address).take(40)
