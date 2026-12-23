package com.edde746.plezy.sport

// Plebz: ported from Plebz 2.x's lib/services/sport/sport_league_names.dart.

import com.edde746.plezy.strings.T

/** What [league] is called on screen. */
fun sportLeagueName(league: SportLeague): String = when (league) {
    SportLeague.BUNDESLIGA_1 -> T.plebzSport.bundesliga1
    SportLeague.BUNDESLIGA_2 -> T.plebzSport.bundesliga2
    SportLeague.LIGA_3 -> T.plebzSport.liga3
    SportLeague.CHAMPIONS_LEAGUE -> T.plebzSport.championsLeague
    SportLeague.EUROPA_LEAGUE -> T.plebzSport.europaLeague
    SportLeague.DFB_POKAL -> T.plebzSport.dfbPokal
}

private val NUMBERED_MATCHDAY = Regex("""^\s*(\d+)\.\s*Spieltag\s*$""")

/**
 * What a matchday is called: "Spieltag 4" for a numbered one, the provider's own name for a cup round ("Achtelfinale
 * Hinspiele", "2. Runde"). [name] is the provider's; [order] the matchday's place in the season.
 */
fun sportMatchdayLabel(league: SportLeague, order: Int, name: String? = null): String {
    if (league.isDomestic) return T.plebzSport.matchday(order.toString())
    NUMBERED_MATCHDAY.find(name.orEmpty())?.let { return T.plebzSport.matchday(it.groupValues[1].toInt().toString()) }
    return name?.trim()?.takeIf { it.isNotEmpty() } ?: T.plebzSport.matchday(order.toString())
}
