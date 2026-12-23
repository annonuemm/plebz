package com.edde746.plezy.sport

// Plebz: ported from Plebz 2.x's lib/services/sport/sport_models.dart. Times are epoch seconds.

import io.ktor.http.Url
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * The competitions the Sport destination can follow, in their default order. [shortcut] is OpenLigaDB's name for the
 * competition, the one part of every URL that changes between them. The three German leagues are on by default; the
 * European cups and the DFB-Pokal are switched on under "Ligen verwalten" ([SportLeagueLayout]).
 */
enum class SportLeague(val shortcut: String) {
    BUNDESLIGA_1("bl1"),
    BUNDESLIGA_2("bl2"),
    LIGA_3("bl3"),
    CHAMPIONS_LEAGUE("ucl"),

    /** OpenLigaDB names the Europa League after its season: `uel2026` is 2026/27's; the next season needs the next. */
    EUROPA_LEAGUE("uel2026"),
    DFB_POKAL("dfb"),
    ;

    /** A German league: numbered matchdays, a table with promotion and relegation, the clubs a favourite is chosen from. */
    val isDomestic: Boolean get() = this == BUNDESLIGA_1 || this == BUNDESLIGA_2 || this == LIGA_3

    /** A European cup, whose German clubs the Sport page puts first. */
    val isEuropean: Boolean get() = this == CHAMPIONS_LEAGUE || this == EUROPA_LEAGUE

    /** Whether the competition has a table: the cup is knock-out only. */
    val hasTable: Boolean get() = this != DFB_POKAL

    /** Shown unless the viewer hides it. */
    val shownByDefault: Boolean get() = isDomestic

    companion object {
        fun fromShortcut(shortcut: String): SportLeague? = entries.firstOrNull { it.shortcut == shortcut }
    }
}

/**
 * Which competitions the Sport destination shows, and in which order: what "Ligen verwalten" arranges. Stored as every
 * competition's shortcut in order, a minus before each hidden one (`bl1,bl2,-ucl`); one the stored order doesn't know
 * yet goes to the end, shown or hidden by its default.
 */
data class SportLeagueLayout(val order: List<SportLeague>, val hidden: Set<SportLeague>) {
    /** The ones on show, in order. Never empty: the last one cannot be hidden, and a layout hiding all shows the first. */
    val visible: List<SportLeague> get() = order.filterNot { it in hidden }.ifEmpty { listOf(order.first()) }

    fun isHidden(league: SportLeague): Boolean = league !in visible

    fun withOrder(order: List<SportLeague>): SportLeagueLayout = copy(order = order)

    /** [league] hidden or shown; hiding the last one on show is refused. */
    fun withHidden(league: SportLeague, hide: Boolean): SportLeagueLayout {
        if (hide && visible == listOf(league)) return this
        return copy(hidden = if (hide) hidden + league else hidden - league)
    }

    fun encode(): String = order.joinToString(",") { (if (it in hidden) "-" else "") + it.shortcut }

    companion object {
        val STANDARD: SportLeagueLayout = decode("")

        fun decode(stored: String): SportLeagueLayout {
            val order = ArrayList<SportLeague>()
            val hidden = HashSet<SportLeague>()
            for (raw in stored.split(',')) {
                val entry = raw.trim()
                if (entry.isEmpty()) continue
                val hide = entry.startsWith('-')
                val league = SportLeague.fromShortcut(if (hide) entry.substring(1) else entry) ?: continue
                if (league in order) continue
                order += league
                if (hide) hidden += league
            }
            for (league in SportLeague.entries) {
                if (league in order) continue
                order += league
                if (!league.shownByDefault) hidden += league
            }
            return SportLeagueLayout(order, hidden)
        }
    }
}

/** A club as a fixture or a table row names it. [shortName] is what a narrow column calls it ("Bayern", "Verl"). */
data class SportTeam(val id: Int, val name: String, val shortName: String, val iconUrl: String? = null) {
    companion object {
        fun fromJson(raw: JsonElement?): SportTeam? {
            val json = raw as? JsonObject ?: return null
            val id = json.int("teamId") ?: json.int("teamInfoId") ?: return null
            val name = json.text("teamName") ?: return null
            return SportTeam(id, name, json.text("shortName") ?: name, json.text("teamIconUrl")?.let(::crestUrl))
        }
    }
}

/**
 * The width every Wikimedia crest is asked for: one of Wikimedia's standard thumbnail steps (100px answers 400; 120,
 * 250, 330, 500 and 960 are served). 250 covers the largest crest on screen at a television's density.
 */
const val CREST_THUMBNAIL_WIDTH = 250

/**
 * [url] as something the app can draw. About half the clubs' crests are Wikimedia originals in SVG, the rest thumbnails
 * at whatever width or large originals; Wikimedia renders any of its files as a PNG thumbnail from a URL built out of
 * the original's, so every upload.wikimedia.org link is rewritten to that thumbnail at [CREST_THUMBNAIL_WIDTH]. Anything
 * else (imgur, the DFB) is left alone.
 */
fun crestUrl(url: String): String {
    val parsed = runCatching { Url(url) }.getOrNull() ?: return url
    if (parsed.host != "upload.wikimedia.org") return url
    val segments = parsed.segments.filter { it.isNotEmpty() }
    if (segments.size < 5 || segments[0] != "wikipedia") return url
    val path: List<String> = when {
        segments[2] == "thumb" && segments.size == 7 -> {
            // wikipedia/<wiki>/thumb/a/ab/<file>/<N>px-<name>
            val name = segments[6]
            val marker = name.indexOf("px-")
            if (marker < 0) return url
            segments.take(6) + "${CREST_THUMBNAIL_WIDTH}px-${name.substring(marker + 3)}"
        }
        segments.size == 5 -> {
            // wikipedia/<wiki>/a/ab/<file>
            val file = segments[4]
            val png = if (file.lowercase().endsWith(".svg")) ".png" else ""
            listOf(segments[0], segments[1], "thumb", segments[2], segments[3], file, "${CREST_THUMBNAIL_WIDTH}px-$file$png")
        }
        else -> return url
    }
    // Rebuilt from the decoded segments, so a query (`?utm_source=…`) is dropped and every name encoded exactly once.
    return "https://${parsed.host}/" + path.joinToString("/") { it.encodeURLPathPart() }
}

/** A score, home first. */
data class SportScore(val home: Int, val away: Int) {
    override fun toString(): String = "$home:$away"
}

/** One goal, with the score it made. [isOvertime]: scored in stoppage or extra time ("90+3"). */
data class SportGoal(
    val minute: Int?,
    val scorer: String?,
    val score: SportScore,
    val isOwnGoal: Boolean = false,
    val isPenalty: Boolean = false,
    val isOvertime: Boolean = false,
) {
    /** Which side scored, read off the score it changed: an own goal counts for the other side. */
    fun scoredByHome(before: SportScore): Boolean = score.home > before.home

    companion object {
        fun fromJson(raw: JsonElement?): SportGoal? {
            val json = raw as? JsonObject ?: return null
            val home = json.int("scoreTeam1") ?: return null
            val away = json.int("scoreTeam2") ?: return null
            return SportGoal(
                minute = json.int("matchMinute"),
                scorer = json.text("goalGetterName"),
                score = SportScore(home, away),
                isOwnGoal = json.bool("isOwnGoal"),
                isPenalty = json.bool("isPenalty"),
                isOvertime = json.bool("isOvertime"),
            )
        }
    }
}

/** A matchday ("4. Spieltag") by its position in the season. */
data class SportMatchday(val order: Int, val name: String) {
    companion object {
        fun fromJson(raw: JsonElement?): SportMatchday? {
            val json = raw as? JsonObject ?: return null
            val order = json.int("groupOrderID") ?: return null
            return SportMatchday(order, (json["groupName"] as? JsonPrimitive)?.contentOrNull ?: "$order")
        }
    }
}

/**
 * One fixture. [kickoff] in epoch seconds, from the provider's UTC field (its "local" one is Germany's clock).
 * [result] is the official result once there is one: after extra time where the game went into it ([afterExtraTime]),
 * else after ninety minutes; [penalties] a shoot-out's score.
 */
data class SportMatch(
    val id: Int,
    val season: Int,
    val matchday: SportMatchday,
    val kickoff: Long,
    val home: SportTeam,
    val away: SportTeam,
    val isFinished: Boolean,
    val result: SportScore? = null,
    val afterExtraTime: Boolean = false,
    val penalties: SportScore? = null,
    val halftime: SportScore? = null,
    val goals: List<SportGoal> = emptyList(),
    val stadium: String? = null,
    val city: String? = null,
    val spectators: Int? = null,
) {
    /** Whether the provider has told anything from the game itself: it sets a score or goal at the whistle, not before. */
    private val reported: Boolean get() = result != null || halftime != null || goals.isNotEmpty()

    /**
     * Whether the whistle has gone and the final one has not: the provider's flag says when it is over; that it began,
     * the kickoff or anything told from the game (a device whose clock is behind still sees a game on). Three hours past
     * kickoff without the flag is a provider that stopped updating, not a match still being played.
     */
    fun isLive(now: Long): Boolean = !isFinished && now < kickoff + 3 * 3600 && (now >= kickoff || reported)

    /**
     * The score to show: the official one once it exists, else what the goals add up to, nothing before kickoff. While
     * the game is on the provider tells a goal before its score follows, so the one with more goals is the newer.
     */
    fun scoreAt(now: Long): SportScore? {
        val official = result
        val counted = goals.lastOrNull()?.score
        if (official != null && counted != null && !isFinished) {
            return if (counted.home + counted.away > official.home + official.away) counted else official
        }
        return official ?: counted ?: if (isFinished || isLive(now)) SportScore(0, 0) else null
    }

    /** The half-time score once the first half is behind: the provider sets 0:0 at the whistle and fills it in at the break. */
    fun halftimeAt(now: Long): SportScore? = if (isFinished || now >= kickoff + 60 * 60) halftime else null

    companion object {
        fun fromJson(raw: JsonElement?): SportMatch? {
            val json = raw as? JsonObject ?: return null
            val id = json.int("matchID") ?: return null
            val season = json.int("leagueSeason") ?: return null
            val matchday = SportMatchday.fromJson(json["group"]) ?: return null
            val kickoff = kickoffOf(json) ?: return null
            val home = SportTeam.fromJson(json["team1"]) ?: return null
            val away = SportTeam.fromJson(json["team2"]) ?: return null
            var result: SportScore? = null
            var extraTime: SportScore? = null
            var penalties: SportScore? = null
            var halftime: SportScore? = null
            (json["matchResults"] as? JsonArray)?.forEach { entry ->
                val result1 = (entry as? JsonObject) ?: return@forEach
                val a = result1.int("pointsTeam1") ?: return@forEach
                val b = result1.int("pointsTeam2") ?: return@forEach
                // 1: half-time, 2: after ninety minutes; a cup tie adds 3, after extra time ("Nachspielzeit"), and 5,
                // the shoot-out.
                when (result1.int("resultTypeID")) {
                    1 -> halftime = SportScore(a, b)
                    2 -> result = SportScore(a, b)
                    3 -> extraTime = SportScore(a, b)
                    5 -> penalties = SportScore(a, b)
                }
            }
            val goals = (json["goals"] as? JsonArray).orEmpty().mapNotNull(SportGoal::fromJson)
                .sortedBy { it.score.home + it.score.away }
            val location = json["location"] as? JsonObject
            return SportMatch(
                id = id,
                season = season,
                matchday = matchday,
                kickoff = kickoff,
                home = home,
                away = away,
                isFinished = json.bool("matchIsFinished"),
                result = extraTime ?: result,
                afterExtraTime = extraTime != null,
                penalties = penalties,
                halftime = halftime,
                goals = goals,
                stadium = location?.text("locationStadium"),
                city = location?.text("locationCity"),
                spectators = json.int("numberOfViewers")?.takeIf { it > 0 },
            )
        }

        private fun kickoffOf(json: JsonObject): Long? {
            json.text("matchDateTimeUTC")?.let { parseIsoInstant(it) }?.let { return it }
            // Germany's wall clock, as the provider writes it without a zone: the best there is.
            return json.text("matchDateTime")?.let { parseIsoInstant(it, assumeOffsetSeconds = 3600) }
        }
    }
}

/** One line of the league table; [position] is its place, counted from one in the order the provider sends. */
data class SportTableRow(
    val position: Int,
    val team: SportTeam,
    val played: Int,
    val won: Int,
    val drawn: Int,
    val lost: Int,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val points: Int,
) {
    val goalDifference: Int get() = goalsFor - goalsAgainst

    companion object {
        fun listFromJson(raw: JsonElement?): List<SportTableRow> {
            val list = raw as? JsonArray ?: return emptyList()
            val rows = ArrayList<SportTableRow>()
            for (entry in list) {
                val json = entry as? JsonObject ?: continue
                val team = SportTeam.fromJson(json) ?: continue
                fun number(key: String) = json.int(key) ?: 0
                rows += SportTableRow(
                    position = rows.size + 1,
                    team = team,
                    played = number("matches"),
                    won = number("won"),
                    drawn = number("draw"),
                    lost = number("lost"),
                    goalsFor = number("goals"),
                    goalsAgainst = number("opponentGoals"),
                    points = number("points"),
                )
            }
            return rows
        }
    }
}

private val ISO = Regex("""(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})(?::(\d{2})(?:\.\d+)?)?\s*(Z|[+-]\d{2}:?\d{2})?""")

/** An ISO-8601 time as epoch seconds; without a zone [assumeOffsetSeconds] (UTC by default). */
internal fun parseIsoInstant(text: String, assumeOffsetSeconds: Int = 0): Long? {
    val match = ISO.matchEntire(text.trim()) ?: return null
    val g = match.groupValues
    val days = daysFromCivil(g[1].toInt(), g[2].toInt(), g[3].toInt())
    val wall = days * 86_400L + g[4].toInt() * 3600 + g[5].toInt() * 60 + (g[6].ifEmpty { "0" }.toInt())
    val zone = g[7]
    val offset = when {
        zone.isEmpty() -> assumeOffsetSeconds
        zone == "Z" -> 0
        else -> {
            val digits = zone.substring(1).replace(":", "")
            val minutes = digits.substring(0, 2).toInt() * 60 + digits.substring(2, 4).toInt()
            (if (zone[0] == '-') -minutes else minutes) * 60
        }
    }
    return wall - offset
}

/** Days since 1970-01-01 of a civil date (Howard Hinnant's days-from-civil). */
internal fun daysFromCivil(year: Int, month: Int, day: Int): Long {
    val y = (if (month <= 2) year - 1 else year).toLong()
    val era = y.floorDiv(400)
    val yoe = y - era * 400
    val mp = (month + 9) % 12
    val doy = (153 * mp + 2) / 5 + day - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146_097 + doe - 719_468
}

private fun JsonObject.int(key: String): Int? = (get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

private fun JsonObject.bool(key: String): Boolean = (get(key) as? JsonPrimitive)?.booleanOrNull == true

private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
