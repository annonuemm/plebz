package com.edde746.plezy.sport

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Plebz: a goal seen while the Sport page or the home screen was open: when ([at], epoch seconds) and for whom. */
data class SportGoalMoment(val at: Long, val home: Boolean)

/**
 * Plebz: notices goals (the user's call 2026-12-19, design plan "Tor-Moment"): every score the Sport page and the home
 * screen are given goes through [observe]; a game whose score went up since it was last seen gets a [SportGoalMoment].
 * A game seen for the first time never does (a page opened after the goal shows no goal). Shared by both, so a goal is
 * noticed once whichever saw it first. Main-thread state.
 */
class SportGoalWatch {
    private val scores = HashMap<Int, SportScore>()
    private val mutableMoments = MutableStateFlow<Map<Int, SportGoalMoment>>(emptyMap())

    /** The goals noticed, by game id, while they are worth showing ([SHOWN] seconds). */
    val moments: StateFlow<Map<Int, SportGoalMoment>> = mutableMoments.asStateFlow()

    /** Takes in the scores of [matches] at [now]; returns the goals now worth showing. */
    fun observe(matches: Collection<SportMatch>, now: Long): Map<Int, SportGoalMoment> {
        val found = HashMap<Int, SportGoalMoment>()
        for (match in matches) {
            val score = match.scoreAt(now) ?: continue
            val before = scores.put(match.id, score) ?: continue
            val home = score.home - before.home
            val away = score.away - before.away
            // A score that went down is the provider correcting itself, not a goal.
            if (home <= 0 && away <= 0) continue
            found[match.id] = SportGoalMoment(now, home = home >= away)
        }
        mutableMoments.update { old -> (old + found).filterValues { now - it.at < SHOWN } }
        return mutableMoments.value
    }

    /** The goal of [matchId] worth showing at [now], if any. */
    fun momentOf(matchId: Int, now: Long): SportGoalMoment? = mutableMoments.value[matchId]?.takeIf { now - it.at < SHOWN }

    companion object {
        /** How long "TOR" stays on a tile (seconds). */
        const val SHOWN = 10L
    }
}
