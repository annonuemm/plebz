package com.edde746.plezy.livetv

/*
 * Plebz: IPTV group label cleanup, country-code splitting, German country headings, and trailing "RAW" stripping,
 * ported from Plebz 2.x's lib/utils/live_tv_group_label.dart and live_tv_screen_groups.dart.
 */

private val NOT_COUNTRIES_2 = setOf("TV", "HD", "SD", "FM", "AM", "XX", "PP")

private val COUNTRY_CODES_3 = setOf(
    "GER", "AUT", "SUI", "SWI", "USA", "CAN", "MEX", "BRA", "ARG", "GBR", "ENG", "IRL",
    "FRA", "ESP", "POR", "ITA", "NED", "NLD", "BEL", "LUX", "DEN", "DNK", "SWE", "NOR",
    "FIN", "ISL", "POL", "CZE", "SVK", "HUN", "ROU", "BUL", "GRE", "GRC", "TUR", "RUS",
    "UKR", "SRB", "CRO", "HRV", "BIH", "MKD", "SLO", "SVN", "ALB", "ARA", "UAE", "KSA",
    "EGY", "MAR", "TUN", "DZA", "ISR", "IND", "PAK", "CHN", "JPN", "KOR", "THA", "VIE",
    "PHI", "IDN", "MYS", "AUS", "NZL", "RSA", "NGA",
)

private const val SEPARATORS = "•·|:/>~–—-"

private val BARE_PREFIX = Regex("^([A-Za-z]{2,3})\\s*[$SEPARATORS]+\\s*(.+)$")
private val BRACKETED_PREFIX = Regex("^[\\[(|]\\s*([A-Za-z]{2,3})\\s*[\\])|]\\s*[$SEPARATORS]*\\s*(.+)$")
private val TRAILING_RAW = Regex("\\s*[•·|:/\\-–—]?\\s*RAW$", RegexOption.IGNORE_CASE)

private val COUNTRY_NAMES = mapOf(
    "DE" to "Deutschland",
    "GER" to "Deutschland",
    "AT" to "Österreich",
    "AUT" to "Österreich",
    "CH" to "Schweiz",
    "SUI" to "Schweiz",
    "UK" to "Großbritannien",
    "GB" to "Großbritannien",
    "US" to "USA",
    "USA" to "USA",
    "NL" to "Niederlande",
    "BE" to "Belgien",
    "FR" to "Frankreich",
    "IT" to "Italien",
    "ES" to "Spanien",
    "PT" to "Portugal",
    "PL" to "Polen",
    "TR" to "Türkei",
    "DK" to "Dänemark",
    "SE" to "Schweden",
    "NO" to "Norwegen",
    "FI" to "Finnland",
    "GR" to "Griechenland",
    "HR" to "Kroatien",
    "RS" to "Serbien",
    "RO" to "Rumänien",
    "HU" to "Ungarn",
    "CZ" to "Tschechien",
    "RU" to "Russland",
    "UA" to "Ukraine",
    "AR" to "Arabisch",
    "IN" to "Indien",
    "CA" to "Kanada",
    "AU" to "Australien",
    "BR" to "Brasilien",
    "MX" to "Mexiko",
)

data class LiveTvGroupCountrySplit(val country: String?, val rest: String)

private fun isCountryCode(token: String): Boolean {
    if (token != token.uppercase() && token != token.lowercase()) return false
    val code = token.uppercase()
    return if (code.length == 2) code !in NOT_COUNTRIES_2 else code in COUNTRY_CODES_3
}

/**
 * [group] as it should read on screen. With [stripCountryPrefix] off, [group] is returned untouched; with it on,
 * one leading country code and its separator are removed (unless nothing remains behind it).
 */
fun liveTvGroupLabel(group: String, stripCountryPrefix: Boolean): String {
    if (!stripCountryPrefix) return group
    val trimmed = group.trim()
    val match = BRACKETED_PREFIX.matchEntire(trimmed) ?: BARE_PREFIX.matchEntire(trimmed) ?: return group
    if (!isCountryCode(match.groupValues[1])) return group
    val rest = match.groupValues[2].trim()
    return rest.ifEmpty { group }
}

/** [group]'s leading country code and the name behind it (`DE • Doku` → `DE`, `Doku`). */
fun liveTvGroupCountrySplit(group: String): LiveTvGroupCountrySplit {
    val trimmed = group.trim()
    val match = BRACKETED_PREFIX.matchEntire(trimmed) ?: BARE_PREFIX.matchEntire(trimmed)
        ?: return LiveTvGroupCountrySplit(null, trimmed)
    if (!isCountryCode(match.groupValues[1])) return LiveTvGroupCountrySplit(null, trimmed)
    val rest = match.groupValues[2].trim()
    return if (rest.isEmpty()) {
        LiveTvGroupCountrySplit(null, trimmed)
    } else {
        LiveTvGroupCountrySplit(match.groupValues[1].uppercase(), rest)
    }
}

/** A country code as a heading over its groups: German name where known, else the uppercased code. */
fun liveTvCountryHeading(code: String): String = COUNTRY_NAMES[code.uppercase()] ?: code.uppercase()

/** [names] with a trailing "RAW" removed where doing so leaves every resulting name distinct and non-empty. */
fun liveTvWithoutRawMark(names: List<String>): List<String> {
    val stripped = names.map { it.replace(TRAILING_RAW, "").trim() }
    val counts = HashMap<String, Int>()
    for (name in stripped) {
        counts[name] = (counts[name] ?: 0) + 1
    }
    return names.mapIndexed { index, original ->
        val candidate = stripped[index]
        if (candidate.isEmpty() || (counts[candidate] ?: 0) > 1 || candidate == original) original else candidate
    }
}
