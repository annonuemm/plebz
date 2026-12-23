package com.edde746.plezy.presentation.sport

// Plebz: the Sport page's words for days, kickoffs and states, as Plebz 2.x writes them.

import com.edde746.plezy.format.clockTime
import com.edde746.plezy.presentation.livetv.localDay
import com.edde746.plezy.presentation.livetv.localUtcOffsetSeconds
import com.edde746.plezy.presentation.livetv.localizedDate
import com.edde746.plezy.sport.SportBoardRow
import com.edde746.plezy.sport.SportBoardRowKind
import com.edde746.plezy.sport.SportLeague
import com.edde746.plezy.sport.SportMatch
import com.edde746.plezy.sport.SportStageReason
import com.edde746.plezy.sport.sportMatchdayLabel
import com.edde746.plezy.strings.T

object SportText {
    private fun day(epochSeconds: Long): Long = localDay(epochSeconds * 1000, ::localUtcOffsetSeconds)

    /** "Freitag, 18. Dezember". */
    fun longDate(epochDay: Long): String = localizedDate(epochDay, "MMMMEEEEd", T.locale)

    /** "Fr., 18. Dez.". */
    fun shortDate(epochDay: Long): String = localizedDate(epochDay, "MMMEEEd", T.locale)

    /** "Freitag". */
    fun weekday(epochSeconds: Long): String = localizedDate(day(epochSeconds), "EEEE", T.locale)

    fun time(epochSeconds: Long, use24HourClock: Boolean): String = clockTime(epochSeconds, use24HourClock)

    /** "Heute", "Morgen", "Gestern" before a date close by, else nothing. */
    private fun relative(epochDay: Long, today: Long): String? = when (epochDay - today) {
        0L -> T.plebzSport.today
        1L -> T.plebzSport.tomorrow
        -1L -> T.plebzSport.yesterday
        else -> null
    }

    /** A row's heading: "Morgen · Freitag, 18. Dezember", "Dienstag · 21:00" after a row of the same day, "Mit deutschen Vereinen". */
    fun rowHeading(row: SportBoardRow, previous: SportBoardRow?, now: Long, use24HourClock: Boolean): String {
        if (row.kind == SportBoardRowKind.GERMAN_CLUBS) return T.plebzSport.withGermanClubs
        val today = day(now)
        val date = if (row.sameDayAs(previous)) localizedDate(row.day, "EEEE", T.locale) else longDate(row.day)
        val dated = relative(row.day, today)?.takeIf { !row.sameDayAs(previous) }?.let { "$it · $date" } ?: date
        val kickoff = row.kickoff ?: return dated
        return "$dated · ${time(kickoff, use24HourClock)}"
    }

    /** The matchday bar's middle: "Spieltag 14 · Fr., 18. Dez. – So., 20. Dez.". */
    fun matchdayLabel(league: SportLeague, order: Int, name: String?): String = sportMatchdayLabel(league, order, name)

    /** The matchday's days: "Fr., 18. Dez. – So., 20. Dez.", one date for a matchday of one day, null without games. */
    fun matchdayDates(matches: List<SportMatch>): String? {
        if (matches.isEmpty()) return null
        val first = day(matches.minOf { it.kickoff })
        val last = day(matches.maxOf { it.kickoff })
        return if (first == last) shortDate(first) else "${shortDate(first)} – ${shortDate(last)}"
    }

    /** "Freitag, 18. Dezember · 20:30". */
    fun kickoffLine(match: SportMatch, use24HourClock: Boolean): String = "${longDate(day(match.kickoff))} · ${time(match.kickoff, use24HourClock)}"

    /** The stage's label: why this game stands there. */
    fun stageLabel(reason: SportStageReason): String = when (reason) {
        SportStageReason.LIVE -> T.plebzSport.live
        SportStageReason.FAVOURITE -> T.plebzSport.yourClub
        SportStageReason.GERMAN_CLUB -> T.plebzSport.germanClub
        SportStageReason.NEXT -> T.plebzSport.nextMatch
        SportStageReason.FINISHED -> T.plebzSport.finalScore
    }

    /** The score now ("2:1"), or the kickoff before it starts. */
    fun scoreOrKickoff(match: SportMatch, now: Long, use24HourClock: Boolean): String {
        val score = match.scoreAt(now)
        val started = match.isFinished || match.isLive(now) || now >= match.kickoff
        return if (score != null && started) "${score.home}:${score.away}" else time(match.kickoff, use24HourClock)
    }

    /** Under the score: "LIVE", "Halbzeit", "Endstand", "n. V.", "4:3 i. E.", or the weekday before kickoff. */
    fun stateLine(match: SportMatch, now: Long): String? {
        val penalties = match.penalties
        return when {
            match.isLive(now) -> T.plebzSport.live
            match.isFinished && penalties != null -> T.plebzSport.onPenalties("${penalties.home}:${penalties.away}")
            match.isFinished && match.afterExtraTime -> T.plebzSport.afterExtraTime
            match.isFinished -> T.plebzSport.finalScore
            now < match.kickoff -> weekday(match.kickoff)
            else -> null
        }
    }

    /** Under a cup tie's score on a tile: "n. V." or "4:3 i. E."; null for anything else. */
    fun decidedLine(match: SportMatch): String? {
        val penalties = match.penalties
        return when {
            !match.isFinished -> null
            penalties != null -> T.plebzSport.onPenalties("${penalties.home}:${penalties.away}")
            match.afterExtraTime -> T.plebzSport.afterExtraTime
            else -> null
        }
    }

    /** The match window's head: "Spieltag 14 · Sonntag, 20. Dezember · 15:30". */
    fun sheetHead(match: SportMatch, league: SportLeague, use24HourClock: Boolean): String =
        "${sportMatchdayLabel(league, match.matchday.order, match.matchday.name)} · ${kickoffLine(match, use24HourClock)}"

    /**
     * Plebz: where a game being played stands, guessed from its kickoff (the provider tells no minute): "1. Halbzeit" for
     * the first 47 minutes, "Halbzeitpause" for the next quarter hour, then "2. Halbzeit".
     */
    fun phase(match: SportMatch, now: Long): String {
        val minutes = (now - match.kickoff) / 60
        return when {
            minutes < 47 -> T.plebzSport.firstHalf
            minutes < 63 -> T.plebzSport.halftimeBreak
            else -> T.plebzSport.secondHalf
        }
    }

    /** Plebz: "Heute", "Morgen", "Samstag", "Sa., 9. Jan.": a day's games to come in the matchday's row, whose tiles name the kickoff. */
    fun dayLabel(kickoff: Long, now: Long): String {
        val date = day(kickoff)
        val today = day(now)
        return relative(date, today) ?: if (date - today in 0..6) weekday(kickoff) else shortDate(date)
    }

    /** Plebz: whether two kickoffs are on one day, as the viewer's clock has it. */
    fun sameDay(kickoff: Long, other: Long): Boolean = day(kickoff) == day(other)

    /** Plebz: "Heute 15:30", "Morgen 20:30", "Sa. 15:30": a group of games of one kickoff in the matchday's row. */
    fun slotLabel(kickoff: Long, now: Long, use24HourClock: Boolean): String {
        val date = day(kickoff)
        // Plebz: a kickoff a week or more away by its date ("Di., 9. Feb."), so two weeks' Tuesdays stay apart.
        val words = relative(date, day(now)) ?: localizedDate(date, if (date - day(now) >= 7 || date < day(now) - 6) "MMMEEEd" else "EEE", T.locale)
        return "$words ${time(kickoff, use24HourClock)}"
    }

    /**
     * Plebz: the stage's line above the clubs, after the live mark where the game is on: "2. Halbzeit · BayArena",
     * "Morgen 15:30 · BayArena", "Endstand · Freitag"; "Dein Verein" first for the viewer's club.
     */
    fun stageEyebrow(match: SportMatch, now: Long, use24HourClock: Boolean, favouriteClub: Int): String {
        val parts = ArrayList<String>()
        if (favouriteClub != 0 && (match.home.id == favouriteClub || match.away.id == favouriteClub)) parts += T.plebzSport.yourClub
        when {
            match.isLive(now) -> {
                parts += phase(match, now)
                match.stadium?.takeIf { it.isNotBlank() }?.let { parts += it }
            }
            match.isFinished || now >= match.kickoff -> {
                parts += stateLine(match, now) ?: T.plebzSport.finalScore
                parts += weekday(match.kickoff)
            }
            else -> {
                parts += slotLabel(match.kickoff, now, use24HourClock).let { label ->
                    // A day further off than tomorrow by its full name: "Samstag 15:30".
                    if (relative(day(match.kickoff), day(now)) == null) "${weekday(match.kickoff)} ${time(match.kickoff, use24HourClock)}" else label
                }
                match.stadium?.takeIf { it.isNotBlank() }?.let { parts += it }
            }
        }
        return parts.joinToString(" · ")
    }

    /**
     * Plebz: the stage's one line under its scoreboard (design 2026-12-19, A), each fact once and none the scoreboard
     * shows: "Heute · in 11 Std 30 Min · 3. gegen 6. · Sky Bundesliga zeigt es ab 15:15", "2. Halbzeit · 3. gegen 6. ·
     * Halbzeit 1:0 · Läuft auf Sky Bundesliga", "Endstand · Samstag · 3. gegen 6. · Halbzeit 1:0 · 30.210 Zuschauer";
     * "Dein Verein" first for the viewer's club, [pauseHead] ("Winterpause") before the date, [where] (the channel) last.
     */
    fun stageLine(
        match: SportMatch,
        now: Long,
        homePlace: Int?,
        awayPlace: Int?,
        favouriteClub: Int,
        pauseHead: String?,
        where: String?,
    ): String {
        val parts = ArrayList<String>()
        if (favouriteClub != 0 && (match.home.id == favouriteClub || match.away.id == favouriteClub)) parts += T.plebzSport.yourClub
        pauseHead?.let { parts += it }
        when {
            match.isLive(now) -> parts += phase(match, now)
            match.isFinished || now >= match.kickoff -> {
                parts += stateLine(match, now) ?: T.plebzSport.finalScore
                parts += weekday(match.kickoff)
            }
            else -> {
                val date = day(match.kickoff)
                val today = day(now)
                parts += relative(date, today) ?: if (date - today in 2..6) weekday(match.kickoff) else shortDate(date)
                startsIn(match.kickoff, now)?.let { parts += it }
            }
        }
        stageFacts(match, homePlace, awayPlace, now)?.let { parts += it }
        where?.let { parts += it }
        return parts.joinToString(" · ")
    }

    /** Plebz: a pause as the stage's line names it: "Winterpause". */
    fun pauseHead(pause: com.edde746.plezy.sport.SportPause): String = pauseWord(pause.kind)

    /** Plebz: the name of a pause: "Winterpause", "Sommerpause", "Spielpause". */
    fun pauseWord(kind: com.edde746.plezy.sport.SportPauseKind): String = when (kind) {
        com.edde746.plezy.sport.SportPauseKind.WINTER -> T.plebzSport.pauseWinter
        com.edde746.plezy.sport.SportPauseKind.SUMMER -> T.plebzSport.pauseSummer
        com.edde746.plezy.sport.SportPauseKind.BREAK -> T.plebzSport.pauseBreak
    }

    /** Plebz: the stage's line above the clubs in a pause: "Winterpause · Freitag, 16. Januar · 20:30". */
    fun pauseEyebrow(match: SportMatch, pause: com.edde746.plezy.sport.SportPause, use24HourClock: Boolean): String =
        "${pauseWord(pause.kind)} · ${kickoffLine(match, use24HourClock)}"

    /** Plebz: under the stage's clubs: "3. gegen 6. · Halbzeit 1:0"; null when there is neither. */
    fun stageFacts(match: SportMatch, homePlace: Int?, awayPlace: Int?, now: Long): String? {
        val parts = ArrayList<String>()
        if (homePlace != null && awayPlace != null) parts += T.plebzSport.places(homePlace.toString(), awayPlace.toString())
        match.halftimeAt(now)?.let { half -> if (match.isFinished || match.isLive(now)) parts += "${T.plebzSport.halftime} ${half.home}:${half.away}" }
        if (match.isFinished) match.spectators?.let { parts += T.plebzSport.spectators(localizedSpectators(it)) }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    private fun localizedSpectators(count: Int): String {
        val digits = count.toString()
        val grouped = StringBuilder()
        digits.forEachIndexed { index, char ->
            if (index > 0 && (digits.length - index) % 3 == 0) grouped.append(if (T.locale.startsWith("de")) '.' else ',')
            grouped.append(char)
        }
        return grouped.toString()
    }

    /** Plebz: how long until kickoff, "in 45 Min", "in 2 Std 10 Min"; null once it began or a day or more ahead. */
    fun startsIn(kickoff: Long, now: Long): String? {
        val minutes = (kickoff - now + 59) / 60
        return when {
            minutes <= 0 || minutes >= 24 * 60 -> null
            minutes < 60 -> T.plebzSport.startsInMinutes(minutes.toString())
            else -> T.plebzSport.startsInHours((minutes / 60).toString(), (minutes % 60).toString())
        }
    }

    /** A broadcast's times: "18:15–20:55". */
    fun span(begins: Long?, ends: Long?, use24HourClock: Boolean): String? {
        begins ?: return null
        ends ?: return time(begins, use24HourClock)
        return "${time(begins, use24HourClock)}–${time(ends, use24HourClock)}"
    }
}
