package com.edde746.plezy.iptv

import io.ktor.http.URLBuilder
import io.ktor.http.Url
import kotlin.math.ceil
import com.edde746.plezy.presentation.livetv.localUtcOffsetSeconds
import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Plebz: catch-up (a provider's archive of what already aired), ported from Plebz 2.x
// (lib/services/iptv/iptv_catchup.dart). Nothing is recorded locally: the archive plays from the provider.

/** The archive window assumed when a provider offers one without saying how deep: what most panels serve. */
const val DEFAULT_IPTV_CATCHUP_DAYS = 7

/**
 * How a provider addresses its archive. There is no standard, only conventions, so it is a choice per source: what the
 * source declares is read first ([AUTOMATIC]); an explicit mode overrules it, for providers that ship an archive
 * without saying so or declare one shape and serve another.
 */
@Serializable
enum class IptvCatchupMode {
    /** As declared: `catchup="…"` on a playlist entry, or the panel's own archive flag for Xtream. */
    @SerialName("automatic")
    AUTOMATIC,

    /** Never an archive, whatever the source claims. */
    @SerialName("off")
    OFF,

    /** Xtream Codes: `/timeshift/{user}/{pass}/{minutes}/{Y-m-d:H-M}/{id}.ts`. */
    @SerialName("xtream")
    XTREAM,

    /** The live URL with the window as query parameters (`?utc=…&lutc=…`), or the entry's own `catchup-source`. */
    @SerialName("query")
    QUERY,

    /** The entry's `catchup-source` glued onto the live URL as it is. */
    @SerialName("append")
    APPEND,

    /** Flussonic: the last path segment carries the window (`index.m3u8` → `index-{start}-{duration}.m3u8`). */
    @SerialName("flussonic")
    FLUSSONIC,
    ;

    /** Whether this mode builds a URL on its own. */
    val isExplicit: Boolean get() = this != AUTOMATIC && this != OFF
}

/**
 * The mode [M3uCatchup] declares, or null when it declares none. `default` means "use `catchup-source`", falling back
 * to the query form without one, which is what [IptvCatchupMode.QUERY] does; a window without a form still says there
 * is an archive, and the query form is what a playlist naming no other means.
 */
val M3uCatchup.resolvedMode: IptvCatchupMode?
    get() = when (declaredMode) {
        "xc", "xtream", "xtream-codes" -> IptvCatchupMode.XTREAM
        "append" -> IptvCatchupMode.APPEND
        "default", "shift", "timeshift", "utc" -> IptvCatchupMode.QUERY
        "flussonic", "flussonic-hls", "flussonic-ts", "fs" -> IptvCatchupMode.FLUSSONIC
        else -> if (days != null) IptvCatchupMode.QUERY else null
    }

/**
 * How many days of archive a channel has, or null for none. Most specific first: the channel's own entry ([info]), what
 * the panel reports ([providerDays]), the source's fallback ([sourceDays]). An explicit [mode] is itself the assertion
 * that there is one, so it needs no word from the provider.
 */
fun iptvCatchupWindowDays(mode: IptvCatchupMode, info: M3uCatchup? = null, providerDays: Int? = null, sourceDays: Int? = null): Int? {
    if (mode == IptvCatchupMode.OFF) return null
    val declared = info?.resolvedMode != null || providerDays != null
    if (!mode.isExplicit && !declared) return null
    return info?.days ?: providerDays ?: sourceDays ?: DEFAULT_IPTV_CATCHUP_DAYS
}

/** The panel and login an Xtream source plays through; read off a live URL when the source is a playlist. */
data class XtreamAccess(val root: String, val username: String, val password: String)

/**
 * The URL that plays [start] from the archive, or null when [mode] can build none for this channel (a refusal to
 * guess: a wrong archive URL plays the live edge or an error, and both look like the app losing the viewer's place).
 *
 * [liveUrl] is where the channel plays live, which every convention but Xtream's derives from; [durationSeconds] how
 * much to serve (Xtream and Flussonic address a window, not a point); [now] the live edge, which some providers want
 * beside the start. Xtream's stamp is wall-clock time at [utcOffset] (the device's): what panels serve and established
 * players send.
 */
fun buildIptvCatchupUrl(
    mode: IptvCatchupMode,
    liveUrl: String,
    start: Instant,
    durationSeconds: Long,
    now: Instant,
    info: M3uCatchup? = null,
    xtream: XtreamAccess? = null,
    utcOffset: (epochMillis: Long) -> Int = ::localUtcOffsetSeconds,
): String? {
    val effective = if (mode == IptvCatchupMode.AUTOMATIC) info?.resolvedMode else mode
    val template = info?.source?.trim()
    return when (effective) {
        null, IptvCatchupMode.OFF, IptvCatchupMode.AUTOMATIC -> null
        IptvCatchupMode.XTREAM -> {
            // A playlist's entries are the panel's own live URLs, which carry the login: `…/live/user/pass/12345.ts`.
            val access = xtream ?: xtreamAccessFromLiveUrl(liveUrl) ?: return null
            // Stream id and container from the live URL: a merged channel has one id per copy.
            val (name, extension) = lastSegment(liveUrl) ?: return null
            val minutes = ceil(durationSeconds / 60.0).toLong().coerceIn(1, 24 * 60)
            val local = WallClock.of(start, utcOffset)
            val stamp = "${pad(local.year, 4)}-${pad(local.month)}-${pad(local.day)}:${pad(local.hour)}-${pad(local.minute)}"
            "${access.root}/timeshift/${access.username}/${access.password}/$minutes/$stamp/$name$extension"
        }
        IptvCatchupMode.APPEND -> {
            if (template.isNullOrEmpty()) return null
            liveUrl + expand(template, start, durationSeconds, now, utcOffset)
        }
        IptvCatchupMode.QUERY -> {
            if (!template.isNullOrEmpty()) {
                val expanded = expand(template, start, durationSeconds, now, utcOffset)
                // A whole URL replaces the live one; a bare query or fragment is glued on.
                if (expanded.startsWith("http://") || expanded.startsWith("https://")) expanded else liveUrl + expanded
            } else {
                val separator = if ('?' in liveUrl) '&' else '?'
                "$liveUrl${separator}utc=${start.epochSeconds}&lutc=${now.epochSeconds}"
            }
        }
        IptvCatchupMode.FLUSSONIC -> flussonicUrl(liveUrl, start, durationSeconds)
    }
}

/**
 * The panel and login an Xtream live URL carries, or null when [liveUrl] isn't shaped like one:
 * `{root}/live/{user}/{pass}/{id}.{ext}`, or the same without `live/` as `get.php` playlists hand it out. The id must be
 * a number.
 */
fun xtreamAccessFromLiveUrl(liveUrl: String): XtreamAccess? {
    val url = runCatching { Url(liveUrl) }.getOrNull() ?: return null
    if (url.host.isEmpty() || !(liveUrl.startsWith("http://") || liveUrl.startsWith("https://"))) return null
    val segments = url.rawSegments.filter { it.isNotEmpty() }
    if (segments.size < 3) return null
    val user = segments[segments.size - 3]
    val password = segments[segments.size - 2]
    val id = segments.last().substringBefore('.')
    if (id.toLongOrNull() == null || user.isEmpty() || password.isEmpty()) return null
    var prefix = segments.dropLast(3)
    if (prefix.lastOrNull() == "live") prefix = prefix.dropLast(1)
    val root = URLBuilder(url).apply {
        pathSegments = prefix
        parameters.clear()
        fragment = ""
    }.buildString().trimEnd('/')
    return XtreamAccess(root, user, password)
}

/** Flussonic's archive form: the window on the last path segment; no segment to rewrite, no URL. */
private fun flussonicUrl(liveUrl: String, start: Instant, durationSeconds: Long): String? {
    val query = liveUrl.indexOf('?').takeIf { it >= 0 }
    val path = if (query == null) liveUrl else liveUrl.substring(0, query)
    val slash = path.lastIndexOf('/')
    if (slash < 0 || slash == path.length - 1 || path.indexOf("://").let { it >= 0 && slash < it + 3 }) return null
    val last = path.substring(slash + 1)
    val dot = last.lastIndexOf('.')
    val name = if (dot < 0) last else last.substring(0, dot)
    val extension = if (dot < 0) "" else last.substring(dot)
    val rewritten = path.substring(0, slash + 1) + "$name-${start.epochSeconds}-$durationSeconds$extension"
    return if (query == null) rewritten else rewritten + liveUrl.substring(query)
}

/**
 * A `catchup-source` template filled in. Both spellings are in the wild (`${start}` and `{start}`), mixed within one
 * string; an unknown placeholder is left standing, as a provider's own token is likelier to work verbatim than blank.
 */
private fun expand(template: String, start: Instant, durationSeconds: Long, now: Instant, utcOffset: (Long) -> Int): String {
    val startEpoch = start.epochSeconds
    val nowEpoch = now.epochSeconds
    val local = WallClock.of(start, utcOffset)
    val values = mapOf(
        "start" to "$startEpoch",
        "utc" to "$startEpoch",
        "utcstart" to "$startEpoch",
        "timestamp" to "$startEpoch",
        "lutc" to "$nowEpoch",
        "now" to "$nowEpoch",
        "end" to "${startEpoch + durationSeconds}",
        "utcend" to "${startEpoch + durationSeconds}",
        "offset" to "${nowEpoch - startEpoch}",
        "duration" to "$durationSeconds",
        "dur" to "$durationSeconds",
        "durmin" to "${ceil(durationSeconds / 60.0).toLong()}",
        "Y" to pad(local.year, 4),
        "m" to pad(local.month),
        "d" to pad(local.day),
        "H" to pad(local.hour),
        "M" to pad(local.minute),
        "S" to pad(local.second),
    )
    return PLACEHOLDER.replace(template) { match ->
        val key = match.groupValues[1]
        values[key] ?: values[key.lowercase()] ?: match.value
    }
}

private val PLACEHOLDER = Regex("""\$?\{([A-Za-z_]+)\}""")

/** The last path segment of [url] (before any query), split into name and extension (with its dot). */
private fun lastSegment(url: String): Pair<String, String>? {
    val path = url.substringBefore('?').substringBefore('#')
    val last = path.substringAfterLast('/', "")
    if (last.isEmpty() || path.indexOf("://").let { it >= 0 && path.lastIndexOf('/') < it + 3 }) return null
    val dot = last.lastIndexOf('.')
    return if (dot < 0) last to "" else last.substring(0, dot) to last.substring(dot)
}

private fun pad(value: Int, width: Int = 2): String = value.toString().padStart(width, '0')

/** A moment as wall-clock time at its UTC offset (the civil calendar from epoch days, Howard Hinnant's algorithm). */
private class WallClock(val year: Int, val month: Int, val day: Int, val hour: Int, val minute: Int, val second: Int) {
    companion object {
        fun of(instant: Instant, utcOffset: (Long) -> Int): WallClock {
            val local = instant.epochSeconds + utcOffset(instant.toEpochMilliseconds())
            val days = local.floorDiv(86_400L)
            val secondOfDay = local.mod(86_400L).toInt()
            val z = days + 719_468
            val era = z.floorDiv(146_097L)
            val dayOfEra = z - era * 146_097
            val yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
            val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
            val mp = (5 * dayOfYear + 2) / 153
            val day = (dayOfYear - (153 * mp + 2) / 5 + 1).toInt()
            val month = (if (mp < 10) mp + 3 else mp - 9).toInt()
            val year = (yearOfEra + era * 400 + if (month <= 2) 1 else 0).toInt()
            return WallClock(year, month, day, secondOfDay / 3_600, secondOfDay / 60 % 60, secondOfDay % 60)
        }
    }
}
