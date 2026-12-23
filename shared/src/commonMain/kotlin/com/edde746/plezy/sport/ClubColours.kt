package com.edde746.plezy.sport

// Plebz: ported from Plebz 2.x's lib/services/sport/club_colours.dart.

/**
 * The colour a club is known by (ARGB), for the Sport page's grounds and the "Jetzt live" tiles: the one viewers know
 * from shirts and broadcasts, not whatever a crest is drawn in (St. Pauli is brown). Null for a club in black and white,
 * and for one not listed. German clubs by OpenLigaDB team id (stable across seasons and leagues); the European cups'
 * clubs by folded name.
 */
fun clubColourFor(team: SportTeam): Long? = CLUB_COLOURS[team.id] ?: europeanClubColour(team)

/** Whether [team] is one of the German clubs listed here: what a European cup's page puts first. */
fun isGermanClub(team: SportTeam): Boolean = team.id in CLUB_COLOURS || team.id in BLACK_AND_WHITE

private fun europeanClubColour(team: SportTeam): Long? {
    val names = "${fold(team.name)} | ${fold(team.shortName)}"
    return EUROPEAN_CLUB_COLOURS.firstOrNull { (key, _) -> key in names }?.second
}

private fun fold(name: String): String = name.lowercase()
    .replace(Regex("[áàâä]"), "a")
    .replace(Regex("[éèê]"), "e")
    .replace(Regex("[íì]"), "i")
    .replace(Regex("[óòôöø]"), "o")
    .replace(Regex("[úùü]"), "u")
    .replace('ç', 'c')
    .replace('ş', 's')
    .replace('ğ', 'g')
    .replace('ı', 'i')

/**
 * The European cups' clubs by name, in German as OpenLigaDB writes them ("Inter Mailand", "SSC Neapel") and in short;
 * longer names first, so "Atlético Madrid" is not "Real Madrid". Clubs in black and white stay out.
 */
private val EUROPEAN_CLUB_COLOURS: List<Pair<String, Long>> = listOf(
    // England
    "manchester city" to 0xFF6CABDDL,
    "man city" to 0xFF6CABDDL,
    "man'city" to 0xFF6CABDDL,
    "manchester united" to 0xFFDA291CL,
    "manu" to 0xFFDA291CL,
    "liverpool" to 0xFFC8102EL,
    "arsenal" to 0xFFEF0107L,
    "chelsea" to 0xFF034694L,
    "tottenham" to 0xFF132257L,
    "aston villa" to 0xFF670E36L,
    "nottingham" to 0xFFDD0000L,
    "crystal palace" to 0xFF1B458FL,
    "brighton" to 0xFF0057B8L,
    // Spain
    "atletico" to 0xFFCB3524L,
    "barcelona" to 0xFFA50044L,
    "villarreal" to 0xFFFFE667L,
    // After Villarreal, which would otherwise be read as Aston Villa.
    "villa" to 0xFF670E36L,
    "betis" to 0xFF00954CL,
    "athletic" to 0xFFEE2523L,
    "bilbao" to 0xFFEE2523L,
    "girona" to 0xFFCD2534L,
    "celta" to 0xFF8AC3EEL,
    "real sociedad" to 0xFF0067B1L,
    // Italy
    "inter" to 0xFF0068A8L,
    "ac mailand" to 0xFFFB090BL,
    "ac milan" to 0xFFFB090BL,
    "milan" to 0xFFFB090BL,
    "napoli" to 0xFF12A0D7L,
    "neapel" to 0xFF12A0D7L,
    "atalanta" to 0xFF1E71B8L,
    "as rom" to 0xFF8E1F2FL,
    "roma" to 0xFF8E1F2FL,
    "lazio" to 0xFF87D8F7L,
    "bologna" to 0xFFA21C26L,
    "fiorentina" to 0xFF482E92L,
    "como" to 0xFF0A3D91L,
    // France
    "paris" to 0xFF004170L,
    "psg" to 0xFF004170L,
    "marseille" to 0xFF2FAEE0L,
    "monaco" to 0xFFE2001AL,
    "lille" to 0xFFE01E13L,
    "lens" to 0xFFE30613L,
    "lyon" to 0xFF1A3D8FL,
    "nizza" to 0xFFE30613L,
    "nice" to 0xFFE30613L,
    // Portugal
    "benfica" to 0xFFE83030L,
    "porto" to 0xFF003C8FL,
    "sporting" to 0xFF008057L,
    "braga" to 0xFFDC0028L,
    // Netherlands, Belgium
    "ajax" to 0xFFD2122EL,
    "psv" to 0xFFED1C24L,
    "feyenoord" to 0xFFE2001AL,
    "az alkmaar" to 0xFFDB0021L,
    "brugge" to 0xFF0067B1L,
    "brugg" to 0xFF0067B1L,
    "union saint-gilloise" to 0xFFFCD116L,
    "union sg" to 0xFFFCD116L,
    "anderlecht" to 0xFF4C2C92L,
    "genk" to 0xFF0E3B87L,
    // Scotland, Scandinavia
    "celtic" to 0xFF018749L,
    "rangers" to 0xFF1B458FL,
    "kopenhagen" to 0xFF1F3D8BL,
    "copenhagen" to 0xFF1F3D8BL,
    "bodo" to 0xFFFFE600L,
    "glimt" to 0xFFFFE600L,
    "molde" to 0xFF003F87L,
    "viking" to 0xFF0F4C99L,
    "malmo" to 0xFF7DBDE8L,
    // Austria, Switzerland
    "salzburg" to 0xFFD3003AL,
    "young boys" to 0xFFFFDD00L,
    "basel" to 0xFFE30613L,
    // Eastern Europe, Turkey, Greece, Cyprus, elsewhere
    "galatasaray" to 0xFFA90432L,
    "fenerbahce" to 0xFF002D72L,
    "olympiakos" to 0xFFD71920L,
    "olympiacos" to 0xFFD71920L,
    "aek" to 0xFFF7D417L,
    "panathinaikos" to 0xFF007A33L,
    "slavia" to 0xFFCE1126L,
    "sparta prag" to 0xFFA6192EL,
    "plzen" to 0xFF00529FL,
    "shakhtar" to 0xFFF68E1EL,
    "schachtar" to 0xFFF68E1EL,
    "dynamo kiew" to 0xFF1B4F9CL,
    "roter stern" to 0xFFDA291CL,
    "crvena zvezda" to 0xFFDA291CL,
    "dinamo zagreb" to 0xFF0047ABL,
    "ferencvaros" to 0xFF00843DL,
    "kairat" to 0xFFFFD700L,
    "pafos" to 0xFF00205BL,
    "sabah" to 0xFF1E4FA0L,
    "legia" to 0xFF00843DL,
    "ludogorez" to 0xFF00843DL,
)

/** SV 07 Elversberg, SC Verl, SSV Ulm 1846. */
private val BLACK_AND_WHITE = setOf(198, 114, 564)

private val CLUB_COLOURS: Map<Int, Long> = mapOf(
    // 1. Bundesliga
    65 to 0xFFE32219L, // 1. FC Köln
    80 to 0xFFD4011DL, // 1. FC Union Berlin
    81 to 0xFFC3141EL, // 1. FSV Mainz 05
    6 to 0xFFE32221L, // Bayer 04 Leverkusen
    7 to 0xFFFDE100L, // Borussia Dortmund
    87 to 0xFF1F8F3FL, // Borussia Mönchengladbach
    91 to 0xFFE1000FL, // Eintracht Frankfurt
    95 to 0xFFBA3733L, // FC Augsburg
    40 to 0xFFDC052DL, // FC Bayern München
    9 to 0xFF004D9DL, // FC Schalke 04
    100 to 0xFF005CA9L, // Hamburger SV
    1635 to 0xFFDD0741L, // RB Leipzig
    112 to 0xFFE2001AL, // SC Freiburg
    31 to 0xFF005EA8L, // SC Paderborn 07
    134 to 0xFF1D9053L, // SV Werder Bremen
    175 to 0xFF1961B5L, // TSG Hoffenheim
    16 to 0xFFE32219L, // VfB Stuttgart
    // 198 SV 07 Elversberg: black and white.
    // 2. Bundesliga
    199 to 0xFFE30613L, // 1. FC Heidenheim 1846
    76 to 0xFFE2001AL, // 1. FC Kaiserslautern
    78 to 0xFF0062A8L, // 1. FC Magdeburg
    79 to 0xFFA51E36L, // 1. FC Nürnberg
    83 to 0xFF004E95L, // DSC Arminia Bielefeld
    177 to 0xFFFFD300L, // Dynamo Dresden
    74 to 0xFFFFCD00L, // Eintracht Braunschweig
    93 to 0xFFE30613L, // Energie Cottbus
    98 to 0xFF5C3C2CL, // FC St. Pauli
    55 to 0xFFD4001AL, // Hannover 96
    54 to 0xFF005CA9L, // Hertha BSC
    104 to 0xFF004D9DL, // Holstein Kiel
    105 to 0xFF00387DL, // Karlsruher SC
    115 to 0xFF009A44L, // SpVgg Greuther Fürth
    118 to 0xFF004E9EL, // SV Darmstadt 98
    129 to 0xFF005BA1L, // VfL Bochum
    36 to 0xFF5E2B7EL, // VfL Osnabrück
    131 to 0xFF65B32EL, // VfL Wolfsburg
    // 3. Liga
    417 to 0xFF00519EL, // 1. FC Saarbrücken
    23 to 0xFFFFED00L, // Alemannia Aachen
    171 to 0xFFD2001EL, // FC Ingolstadt 04
    185 to 0xFFE2001AL, // Fortuna Düsseldorf
    1718 to 0xFFE3000FL, // Fortuna Köln
    102 to 0xFF00519EL, // Hansa Rostock
    181 to 0xFFD7001DL, // Jahn Regensburg
    107 to 0xFF004F9FL, // MSV Duisburg
    188 to 0xFF00843DL, // Preußen Münster
    109 to 0xFFE30613L, // Rot-Weiss Essen
    529 to 0xFFD90F1EL, // SG Sonnenhof Großaspach
    599 to 0xFF005AA0L, // SV Meppen
    553 to 0xFF003D8FL, // SV Waldhof Mannheim
    174 to 0xFFE30613L, // SV Wehen Wiesbaden
    2396 to 0xFF1961B5L, // TSG 1899 Hoffenheim II
    126 to 0xFFE30613L, // TSV Havelse
    184 to 0xFFE32219L, // VfB Stuttgart II
    2199 to 0xFFD7001DL, // Viktoria Köln
    398 to 0xFFE30613L, // Würzburger Kickers
    2952 to 0xFF00843DL, // 1. FC Schweinfurt 05
    66 to 0xFF5B2C86L, // Erzgebirge Aue
    125 to 0xFF5DA9DDL, // TSV 1860 München
    // 114 SC Verl, 564 SSV Ulm 1846: black and white.
)
