package com.edde746.plezy.sport

/*
 * Plebz: the Sport table that thinks along (design plan 2026-12-19, stage 2): each club's form over its last five games,
 * and the table with the games being played counted in.
 */

/** A game's outcome for one club. */
enum class SportFormResult { WIN, DRAW, LOSS }

/**
 * Each club's last [count] finished games, oldest first, by club id: from [season] (the whole season, fetched once a day)
 * with [fresher] (the matchday on show, fetched by the minute) taking the place of the same games.
 */
fun sportForm(season: List<SportMatch>, fresher: List<SportMatch>, count: Int = 5): Map<Int, List<SportFormResult>> {
    val byTeam = HashMap<Int, MutableList<Pair<Long, SportFormResult>>>()
    for (match in mergedSeason(season, fresher)) {
        if (!match.isFinished) continue
        val score = match.result ?: continue
        val home = when {
            score.home > score.away -> SportFormResult.WIN
            score.home < score.away -> SportFormResult.LOSS
            else -> SportFormResult.DRAW
        }
        val away = when (home) {
            SportFormResult.WIN -> SportFormResult.LOSS
            SportFormResult.LOSS -> SportFormResult.WIN
            SportFormResult.DRAW -> SportFormResult.DRAW
        }
        byTeam.getOrPut(match.home.id) { ArrayList() } += match.kickoff to home
        byTeam.getOrPut(match.away.id) { ArrayList() } += match.kickoff to away
    }
    return byTeam.mapValues { (_, games) -> games.sortedBy { it.first }.takeLast(count).map { it.second } }
}

/** A row of the table as it stands with the running games: [moved] places up (positive) or down since the last whistle. */
data class SportLiveRow(val row: SportTableRow, val moved: Int = 0, val playing: Boolean = false)

/**
 * The [table] with the games of [matches] being played at [now] counted in, places sorted again by points, goal difference
 * and goals scored; null when no game is on or none could be counted.
 *
 * Whether the provider's table already holds a running game is not told; a club's game is counted only while its table
 * line has as many games as [season] (with [matches]) knows it finished, so a game is never counted twice. Without the
 * season nothing is counted.
 */
fun sportLiveTable(table: List<SportTableRow>, matches: List<SportMatch>, season: List<SportMatch>, now: Long): List<SportLiveRow>? {
    if (table.isEmpty() || season.isEmpty()) return null
    val live = matches.filter { it.isLive(now) }
    if (live.isEmpty()) return null
    val finished = HashMap<Int, Int>()
    for (match in mergedSeason(season, matches)) {
        if (!match.isFinished) continue
        finished[match.home.id] = (finished[match.home.id] ?: 0) + 1
        finished[match.away.id] = (finished[match.away.id] ?: 0) + 1
    }
    val rows = table.associateBy { it.team.id }.toMutableMap()
    val playing = HashSet<Int>()
    var counted = false
    for (match in live) {
        val score = match.scoreAt(now) ?: continue
        listOf(Triple(match.home.id, score.home, score.away), Triple(match.away.id, score.away, score.home)).forEach { (id, own, other) ->
            val row = rows[id] ?: return@forEach
            playing += id
            if (row.played != (finished[id] ?: -1)) return@forEach
            counted = true
            rows[id] = row.copy(
                played = row.played + 1,
                won = row.won + if (own > other) 1 else 0,
                drawn = row.drawn + if (own == other) 1 else 0,
                lost = row.lost + if (own < other) 1 else 0,
                goalsFor = row.goalsFor + own,
                goalsAgainst = row.goalsAgainst + other,
                points = row.points + when {
                    own > other -> 3
                    own == other -> 1
                    else -> 0
                },
            )
        }
    }
    if (!counted) return null
    val sorted = rows.values.sortedWith(
        compareByDescending<SportTableRow> { it.points }
            .thenByDescending { it.goalDifference }
            .thenByDescending { it.goalsFor }
            .thenBy { it.position },
    )
    return sorted.mapIndexed { index, row ->
        SportLiveRow(row.copy(position = index + 1), moved = row.position - (index + 1), playing = row.team.id in playing)
    }
}

private fun mergedSeason(season: List<SportMatch>, fresher: List<SportMatch>): Collection<SportMatch> {
    val byId = LinkedHashMap<Int, SportMatch>()
    season.forEach { byId[it.id] = it }
    fresher.forEach { byId[it.id] = it }
    return byId.values
}

/**
 * The lines of [table] around the clubs [teamIds]: each club with the place before and after it, in table order, split
 * into runs where places are skipped (the home screen's game spotlight shows the runs with a gap between them).
 */
fun sportTableExcerpt(table: List<SportLiveRow>, teamIds: Collection<Int>, around: Int = 1): List<List<SportLiveRow>> {
    if (table.isEmpty()) return emptyList()
    val wanted = HashSet<Int>()
    table.forEachIndexed { index, line ->
        if (line.row.team.id in teamIds) for (i in (index - around)..(index + around)) if (i in table.indices) wanted += i
    }
    val runs = ArrayList<MutableList<SportLiveRow>>()
    var last = -2
    for (index in wanted.sorted()) {
        if (index != last + 1) runs.add(ArrayList())
        runs.last().add(table[index])
        last = index
    }
    return runs
}

/**
 * Plebz: what the home screen's spotlight shows beside a game of the "Jetzt live" row: the game as it stands, the table
 * around its two clubs ([excerpt]; live while it is played) and where it airs ([broadcast]).
 */
data class SportSpotlightGame(
    val match: SportMatch,
    val league: SportLeague,
    val excerpt: List<List<SportLiveRow>> = emptyList(),
    val broadcast: SportBroadcast? = null,
)

/** The broadcast to name for a game: one the guide names for the game itself, before a Konferenz, before a league channel. */
fun SportBroadcastResult.best(): SportBroadcast? =
    broadcasts.firstOrNull { it.kind == SportBroadcastKind.MATCH } ?: broadcasts.firstOrNull() ?: leagueChannels.firstOrNull()

/** The league shortcut and game id of a "Jetzt live" game card's id (`live_now:game:<league>:<id>`). */
fun liveNowGameCardKey(cardId: String): Pair<SportLeague, Int>? {
    val parts = cardId.split(':')
    if (parts.size != 4 || parts[0] != "live_now" || parts[1] != "game") return null
    val league = SportLeague.entries.firstOrNull { it.shortcut == parts[2] } ?: return null
    return league to (parts[3].toIntOrNull() ?: return null)
}
