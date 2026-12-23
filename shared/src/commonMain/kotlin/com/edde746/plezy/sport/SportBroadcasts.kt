package com.edde746.plezy.sport

// Plebz: ported from Plebz 2.x's lib/services/sport/sport_broadcast_matching.dart.

import com.edde746.plezy.livetv.LiveTvChannel
import com.edde746.plezy.livetv.LiveTvProgram
import com.edde746.plezy.livetv.liveTvNonEmpty
import com.edde746.plezy.livetv.liveTvProgramMatchesChannel
import com.edde746.plezy.livetv.scopeKey

/** What a found broadcast is to the fixture it was found for. */
enum class SportBroadcastKind {
    /** The guide names both clubs: this game, on this channel. */
    MATCH,

    /** A Konferenz of the league, running while the game is played. */
    CONFERENCE,

    /** Nothing named the game: a channel of the viewer's own for the league, where the game most likely is. */
    LEAGUE_CHANNEL,
}

/** One place to watch a fixture: a channel, and the guide entry that put it there (null for a league channel without one). */
data class SportBroadcast(val channel: LiveTvChannel, val program: LiveTvProgram?, val kind: SportBroadcastKind)

/**
 * When a game is looked for in the guide: a quarter of an hour after kickoff. A programme on air then is the broadcast;
 * one that ended at kickoff was the build-up, one that starts later the analysis.
 */
const val SPORT_BROADCAST_PROBE_SECONDS = 15 * 60L

/**
 * [text] as the matching compares it: lower case, `ä`/`ae` and friends to one vowel, `ß` to `ss`, every other character
 * a space, runs of spaces as one. Folding both spellings lets "Köln", "Koeln" and "Koln" meet; the same fold runs over
 * club names and the guide, so a word mangled by it is mangled alike on both sides.
 */
fun sportFold(text: String): String {
    val buffer = StringBuilder()
    for (char in text.lowercase()) {
        val folded = FOLDED_LETTERS[char]
        when {
            folded != null -> buffer.append(folded)
            char in 'a'..'z' || char in '0'..'9' -> buffer.append(char)
            else -> buffer.append(' ')
        }
    }
    val spelled = buffer.toString().replace("ae", "a").replace("oe", "o").replace("ue", "u")
    return spelled.split(' ').filter { it.isNotEmpty() }.joinToString(" ")
}

private val FOLDED_LETTERS = mapOf(
    'ä' to "a", 'ö' to "o", 'ü' to "u", 'ß' to "ss", 'á' to "a", 'à' to "a", 'â' to "a", 'å' to "a", 'é' to "e",
    'è' to "e", 'ê' to "e", 'í' to "i", 'ó' to "o", 'ò' to "o", 'ø' to "o", 'ú' to "u", 'ç' to "c", 'ñ' to "n",
    'š' to "s", 'č' to "c", 'ć' to "c", 'ž' to "z", 'ı' to "i",
)

/** Words several clubs share, which on their own name none of them. */
private val SHARED_WORDS = setOf(
    "borussia", "eintracht", "fortuna", "viktoria", "sport", "sportverein", "verein", "club", "city", "spvgg", "rot",
    "weiss", "blau", "schwarz",
)

/** What guides call a club that none of its names contain. */
private val ALIASES_BY_SHORT_NAME = mapOf("dortmund" to listOf("bvb"), "hsv" to listOf("hamburg"))

/**
 * Everything a guide might call [team], folded: its full and short name as they stand, each distinctive word of them,
 * and the odd abbreviation ("BVB"). "Borussia" names two clubs and so names neither.
 */
fun sportTeamTokens(team: SportTeam): Set<String> {
    val tokens = HashSet<String>()
    for (name in setOf(team.name, team.shortName)) {
        val folded = sportFold(name)
        if (folded.length >= 3) tokens += folded
        for (word in folded.split(' ')) if (word.length >= 4 && word !in SHARED_WORDS) tokens += word
        tokens += ALIASES_BY_SHORT_NAME[folded].orEmpty()
    }
    return tokens
}

private fun names(folded: String, tokens: Set<String>): Boolean {
    val padded = " $folded "
    return tokens.any { " $it " in padded }
}

private fun hasWords(folded: String, phrases: List<String>): Boolean {
    val padded = " $folded "
    return phrases.any { " $it " in padded }
}

/** The league [folded] names, if any. Folded as [sportFold] folds them: "league" loses its "ue" to "u". */
private fun leagueNamedIn(folded: String): SportLeague? = when {
    hasWords(folded, listOf("champions leagu")) -> SportLeague.CHAMPIONS_LEAGUE
    hasWords(folded, listOf("europa leagu")) -> SportLeague.EUROPA_LEAGUE
    hasWords(folded, listOf("dfb pokal", "dfbpokal")) -> SportLeague.DFB_POKAL
    hasWords(folded, listOf("3 liga", "dritte liga", "3 fussball liga")) -> SportLeague.LIGA_3
    hasWords(folded, listOf("2 bundesliga", "zweite bundesliga", "2 liga")) -> SportLeague.BUNDESLIGA_2
    hasWords(folded, listOf("bundesliga")) -> SportLeague.BUNDESLIGA_1
    else -> null
}

/**
 * Words that make a programme a football broadcast, for the one case that needs telling: both clubs named only in the
 * description. Football, not sport and not "live": "Sky Sport News" and "Sportschau live" mention the pairing without
 * showing it.
 */
private val FOOTBALL_HINTS = listOf("bundesliga", "liga", "leagu", "pokal", "fussball", "football", "soccer", "konferenz")

/** The provider's name of [this] channel, not the viewer's rename. */
private val LiveTvChannel.sourceName: String get() = callSign ?: title ?: number.orEmpty()

private fun titleText(program: LiveTvProgram): String =
    sportFold(listOfNotNull(program.title, program.subtitle, program.grandparentTitle, program.parentTitle).joinToString(" "))

private fun coversProbe(program: LiveTvProgram, probe: Long): Boolean {
    val begins = program.beginsAt ?: return false
    val ends = program.endsAt ?: return false
    return begins <= probe && ends > probe
}

/**
 * Where [match] of [league] can be watched, going by the guide. A programme is the game when it is on air
 * [SPORT_BROADCAST_PROBE_SECONDS] after kickoff and names both clubs: in its titles, or, for a programme that otherwise
 * reads as football, in its description. A Konferenz of the same league on air then comes after them. One entry per
 * airing: a station in several qualities shares one guide, and the first copy in [channels] (the viewer's order)
 * stands for the rest. The game before the Konferenz, then the programme starting closest to kickoff.
 */
fun findSportBroadcasts(match: SportMatch, league: SportLeague, channels: List<LiveTvChannel>, programs: Iterable<LiveTvProgram>): List<SportBroadcast> {
    val kickoff = match.kickoff
    val probe = kickoff + SPORT_BROADCAST_PROBE_SECONDS
    val home = sportTeamTokens(match.home)
    val away = sportTeamTokens(match.away)
    val byIdentifier = channelsByIdentifier(channels)
    val found = ArrayList<Pair<SportBroadcast, Int>>()
    for (program in programs) {
        if (!coversProbe(program, probe)) continue
        val titles = titleText(program)
        val (kind, rank) = when {
            names(titles, home) && names(titles, away) -> SportBroadcastKind.MATCH to 0
            hasWords(titles, listOf("konferenz")) -> SportBroadcastKind.CONFERENCE to 2
            else -> {
                val summary = sportFold(program.summary.orEmpty())
                if (names(summary, home) && names(summary, away)) SportBroadcastKind.MATCH to 1 else continue
            }
        }
        for (channel in channelsOf(program, byIdentifier)) {
            if (kind == SportBroadcastKind.CONFERENCE) {
                // The programme's own words decide the league; only a Konferenz naming none borrows the channel's.
                val named = leagueNamedIn(sportFold("$titles ${program.summary.orEmpty()}")) ?: leagueNamedIn(sportFold(channel.sourceName))
                if (named != league) continue
            }
            if (rank == 1) {
                val hints = sportFold((listOf(titles) + program.genres + channel.sourceName + channel.lineup.orEmpty()).joinToString(" "))
                if (!hasWords(hints, FOOTBALL_HINTS)) continue
            }
            found += SportBroadcast(channel, program, kind) to rank
        }
    }
    val order = channels.withIndex().associate { (index, channel) -> channel.scopeKey to index }
    found.sortWith(
        compareBy<Pair<SportBroadcast, Int>> { it.second }
            .thenBy { kotlin.math.abs((it.first.program?.beginsAt ?: 0) - kickoff) }
            .thenBy { order[it.first.channel.scopeKey] ?: 0 },
    )
    val seen = HashSet<String>()
    return found.map { it.first }.filter { seen.add(airingKey(it)) }
}

/**
 * Words in a channel's name that make it another sport's or another country's, whoever runs it ("MagentaSport
 * Eishockey", "Sky Sport Austria"). Folded like the names they are looked for in ("frauen" becomes "fraun").
 */
private val OTHER_SPORTS = listOf(
    "frauen", "basketball", "eishockey", "hockey", "handball", "tennis", "golf", "darts", "nfl", "nba", "nhl", "f1",
    "formel", "motorsport", "boxen", "ufc", "premier league", "laliga", "serie a", "ligue 1", "austria",
).map(::sportFold)

private val DAZN = Regex("(^| )dazn[0-9]*( |$)")

/**
 * The leagues a channel carries by who broadcasts it, read off its name whatever a playlist puts around it ("DE: DAZN 1
 * FHD"). The rights of 2025/26 to 2028/29 (3. Liga to 2026/27): Sky's Bundesliga channels, Top Event and Mix carry
 * both Bundesligen and the DFB-Pokal (Sky Sport News no game; "Sky Sports" is the British one); DAZN the Bundesliga's
 * Saturday Konferenz, its Sundays and the Champions League; Prime Video one Champions League game a week; Nitro the
 * Europa League's free game; MagentaSport every 3. Liga game. A league, not a kickoff.
 */
fun sportBroadcasterLeagues(channelName: String): Set<SportLeague> {
    val folded = sportFold(channelName)
    if (hasWords(folded, OTHER_SPORTS)) return emptySet()
    val compact = folded.replace(" ", "")
    if ("magentasport" in compact) return setOf(SportLeague.LIGA_3)
    if (DAZN.containsMatchIn(folded)) return setOf(SportLeague.BUNDESLIGA_1, SportLeague.CHAMPIONS_LEAGUE)
    if ("primevideo" in compact || "amazonprime" in compact) return setOf(SportLeague.CHAMPIONS_LEAGUE)
    if (hasWords(folded, listOf("nitro"))) return setOf(SportLeague.EUROPA_LEAGUE)
    val sky = hasWords(folded, listOf("sky")) || "skysport" in compact || "skybundesliga" in compact
    if (sky && !hasWords(folded, listOf("sports", "news")) &&
        (hasWords(folded, listOf("bundesliga", "top event", "mix")) || "topevent" in compact)
    ) {
        return setOf(SportLeague.BUNDESLIGA_1, SportLeague.BUNDESLIGA_2, SportLeague.DFB_POKAL)
    }
    return emptySet()
}

/**
 * The viewer's own channels for [league], for when the guide names nothing: a group naming the league's channels ("Sport
 * • Bundesliga"), then channels whose own name does ("Sky Sport Bundesliga 3"), then the league's broadcasters' ([sportBroadcasterLeagues]).
 * A Bundesliga group serves both Bundesligen, not the 3. Liga. Each with what is on it at the game, when the guide knows.
 */
fun sportLeagueChannels(
    match: SportMatch,
    league: SportLeague,
    channels: List<LiveTvChannel>,
    programs: Iterable<LiveTvProgram>,
    limit: Int = 12,
): List<SportBroadcast> {
    fun carries(name: String): Boolean {
        val named = leagueNamedIn(sportFold(name)) ?: return false
        if (!league.isDomestic || league == SportLeague.LIGA_3) return named == league
        return named == SportLeague.BUNDESLIGA_1 || named == SportLeague.BUNDESLIGA_2
    }
    val byGroup = channels.filter { carries(it.lineup.orEmpty()) }
    val byName = channels.filter { !carries(it.lineup.orEmpty()) && carries(it.sourceName) }
    val taken = (byGroup + byName).toSet()
    val picked = byGroup + byName + channels.filter { it !in taken && league in sportBroadcasterLeagues(it.sourceName) }
    if (picked.isEmpty()) return emptyList()
    val probe = match.kickoff + SPORT_BROADCAST_PROBE_SECONDS
    val byIdentifier = channelsByIdentifier(picked)
    val onAir = HashMap<String, LiveTvProgram>()
    for (program in programs) {
        if (!coversProbe(program, probe)) continue
        for (channel in channelsOf(program, byIdentifier)) onAir.getOrPut(channel.scopeKey) { program }
    }
    val seen = HashSet<String>()
    val result = ArrayList<SportBroadcast>()
    for (channel in picked) {
        val program = onAir[channel.scopeKey]
        val broadcast = SportBroadcast(channel, program, SportBroadcastKind.LEAGUE_CHANNEL)
        if (!seen.add(if (program == null) channel.scopeKey else airingKey(broadcast))) continue
        result += broadcast
        if (result.size == limit) break
    }
    return result
}

/** One airing: a programme on a station, however many copies list it. */
private fun airingKey(broadcast: SportBroadcast): String =
    "${broadcast.channel.identifier ?: broadcast.channel.scopeKey}@${broadcast.program?.beginsAt}"

private fun channelsByIdentifier(channels: List<LiveTvChannel>): Map<String, List<LiveTvChannel>> {
    val index = HashMap<String, MutableList<LiveTvChannel>>()
    for (channel in channels) {
        for (id in setOfNotNull(channel.key, liveTvNonEmpty(channel.identifier))) index.getOrPut(id) { ArrayList() } += channel
    }
    return index
}

private fun channelsOf(program: LiveTvProgram, byIdentifier: Map<String, List<LiveTvChannel>>): List<LiveTvChannel> {
    val id = liveTvNonEmpty(program.channelIdentifier) ?: return emptyList()
    return byIdentifier[id].orEmpty().filter { liveTvProgramMatchesChannel(program, it) }
}
