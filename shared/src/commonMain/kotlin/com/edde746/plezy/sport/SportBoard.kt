package com.edde746.plezy.sport

// Plebz: ported from Plebz 2.x's lib/services/sport/sport_board.dart.

import com.edde746.plezy.presentation.livetv.localDay
import com.edde746.plezy.presentation.livetv.localUtcOffsetSeconds

/** Why a game stands on the Sport page's stage. */
enum class SportStageReason {
    /** Being played now (the favourite club's first). */
    LIVE,

    /** The favourite club plays it, before kickoff or after the whistle. */
    FAVOURITE,

    /** A European cup's game with a German club in it. */
    GERMAN_CLUB,

    /** The next game of the matchday to kick off. */
    NEXT,

    /** Every game is over: the first of them. */
    FINISHED,
}

data class SportStage(val match: SportMatch, val reason: SportStageReason)

/**
 * The game a matchday puts on its stage, and why (the user's order, 2026-11-03): a game being played now, the favourite
 * club's first, then a European cup's German club's; else the favourite club's game; in a European cup the next game
 * with a German club; else the next game; with every game over, the first. Null without games. [favouriteClub] 0: none.
 */
fun sportStageFor(matches: List<SportMatch>, league: SportLeague, favouriteClub: Int, now: Long): SportStage? {
    if (matches.isEmpty()) return null
    fun favourite(match: SportMatch) = favouriteClub != 0 && (match.home.id == favouriteClub || match.away.id == favouriteClub)
    fun german(match: SportMatch) = league.isEuropean && (isGermanClub(match.home) || isGermanClub(match.away))
    val live = matches.filter { it.isLive(now) }
    if (live.isNotEmpty()) return SportStage(live.firstOrNull(::favourite) ?: live.firstOrNull(::german) ?: live.first(), SportStageReason.LIVE)
    matches.firstOrNull(::favourite)?.let { return SportStage(it, SportStageReason.FAVOURITE) }
    val upcoming = matches.filter { !it.isFinished && it.kickoff > now }
    upcoming.firstOrNull(::german)?.let { return SportStage(it, SportStageReason.GERMAN_CLUB) }
    upcoming.firstOrNull()?.let { return SportStage(it, SportStageReason.NEXT) }
    return SportStage(matches.first(), SportStageReason.FINISHED)
}

/** What a row of the Sport page holds. */
enum class SportBoardRowKind {
    /** A European cup's games with German clubs, ahead of the rest. */
    GERMAN_CLUBS,

    /** The games of one day. */
    DAY,

    /** The games of one kickoff on a day with several (a cup's evening). */
    KICKOFF,
}

/**
 * One row of the Sport page. [day] is the local day it is played on (days since 1970-01-01; the first game's for
 * [SportBoardRowKind.GERMAN_CLUBS]); [kickoff] the kickoff it gathers, for [SportBoardRowKind.KICKOFF].
 */
data class SportBoardRow(val kind: SportBoardRowKind, val day: Long, val kickoff: Long? = null, val matches: List<SportMatch>) {
    /** Whether the row before it was on the same day: its name then leaves the date out ("Dienstag · 21:00"). */
    fun sameDayAs(previous: SportBoardRow?): Boolean = previous != null && previous.kind != SportBoardRowKind.GERMAN_CLUBS && previous.day == day
}

/**
 * A matchday as the Sport page's rows: a league's by day; a cup's by kickoff wherever a day has more than one, with a
 * European cup's German clubs in a row of their own ahead of the rest. [matches] in kickoff order.
 */
fun sportBoardRows(matches: List<SportMatch>, league: SportLeague, utcOffset: (Long) -> Int = ::localUtcOffsetSeconds): List<SportBoardRow> {
    if (matches.isEmpty()) return emptyList()
    fun dayOf(match: SportMatch) = localDay(match.kickoff * 1000, utcOffset)
    val rows = ArrayList<SportBoardRow>()
    if (league.isEuropean) {
        val german = matches.filter { isGermanClub(it.home) || isGermanClub(it.away) }
        if (german.isNotEmpty()) rows += SportBoardRow(SportBoardRowKind.GERMAN_CLUBS, dayOf(german.first()), matches = german)
    }
    for ((day, games) in matches.groupBy(::dayOf)) {
        val kickoffs = games.map { it.kickoff }.distinct()
        if (league.isDomestic || kickoffs.size < 2) {
            rows += SportBoardRow(SportBoardRowKind.DAY, day, matches = games)
            continue
        }
        for (kickoff in kickoffs) rows += SportBoardRow(SportBoardRowKind.KICKOFF, day, kickoff, games.filter { it.kickoff == kickoff })
    }
    return rows
}

/** Plebz: what kind of pause a league is in, by the month it falls in. */
enum class SportPauseKind { WINTER, SUMMER, BREAK }

/** Plebz: a league between two matchdays far apart: when it goes on, and the viewer's club's game then (null: none). */
data class SportPause(val resumesAt: Long, val kind: SportPauseKind, val favouriteGame: SportMatch?)

/** Plebz: a gap this long before the next kickoff is a pause, not an ordinary week (seconds; ten days). */
const val SPORT_PAUSE_SECONDS = 10 * 86_400L

/**
 * Plebz (design plan 2026-12-19, "Winterpause"): the current matchday is a pause when none of its games has begun and the
 * first is [SPORT_PAUSE_SECONDS] or more away. December and January make it the winter break, June to August the summer
 * break, any other month a break. [now] in epoch seconds.
 */
fun sportPause(matches: List<SportMatch>, favouriteClub: Int, now: Long, utcOffset: (Long) -> Int = ::localUtcOffsetSeconds): SportPause? {
    if (matches.isEmpty() || matches.any { it.isFinished || it.isLive(now) || now >= it.kickoff }) return null
    val first = matches.minOf { it.kickoff }
    if (first - now < SPORT_PAUSE_SECONDS) return null
    val kind = when (monthOfEpochDay(localDay(now * 1000, utcOffset))) {
        12, 1 -> SportPauseKind.WINTER
        6, 7, 8 -> SportPauseKind.SUMMER
        else -> SportPauseKind.BREAK
    }
    val favourite = matches.firstOrNull { favouriteClub != 0 && (it.home.id == favouriteClub || it.away.id == favouriteClub) }
    return SportPause(first, kind, favourite)
}

/** The month (1–12) of a day counted from 1970-01-01, by the proleptic Gregorian calendar. */
internal fun monthOfEpochDay(epochDay: Long): Int {
    // Howard Hinnant's civil_from_days.
    val z = epochDay + 719_468
    val era = z.floorDiv(146_097)
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    return (if (mp < 10) mp + 3 else mp - 9).toInt()
}
