package com.edde746.plezy.iptv

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Plebz: IPTV (M3U playlists and Xtream Codes panels) as a Live TV source of its own, beside the servers' Live TV.
// Ported from Plebz 2.x (lib/services/iptv/).

@Serializable
enum class IptvSourceKind {
    @SerialName("m3u")
    M3U,

    @SerialName("xtream")
    XTREAM,
}

/** The container an Xtream panel is asked for; M3U entries play the URL they list. */
@Serializable
enum class IptvStreamFormat(val extension: String) {
    @SerialName("ts")
    MPEG_TS("ts"),

    @SerialName("m3u8")
    HLS("m3u8"),
}

/**
 * One configured IPTV source. Stored whole in the [com.edde746.plezy.secrets.SecretStore] (the playlist URL and the
 * guide URLs often carry the account's credentials, as the password does).
 *
 * @param playlistUrl the M3U playlist ([IptvSourceKind.M3U]).
 * @param baseUrl the Xtream panel, e.g. `http://host:8080` ([IptvSourceKind.XTREAM]), with [username] and [password].
 * @param epgUrls XMLTV guides, in order: the first guide to describe a channel owns its timeline, a later one only
 *   fills its holes. An Xtream source reads its panel's own guide (`xmltv.php`) before these.
 * @param groups the playlist groups (M3U `group-title`, Xtream categories) to load; null loads every group.
 * @param catchupMode how the provider's archive is addressed ([IptvCatchupMode.AUTOMATIC]: as the source declares).
 * @param catchupDays the archive's depth for a provider that never states it (else [DEFAULT_IPTV_CATCHUP_DAYS]).
 */
@Serializable
data class IptvSource(
    val id: String,
    val name: String,
    val kind: IptvSourceKind,
    val playlistUrl: String? = null,
    val baseUrl: String? = null,
    val username: String? = null,
    val password: String? = null,
    val epgUrls: List<String> = emptyList(),
    val streamFormat: IptvStreamFormat = IptvStreamFormat.MPEG_TS,
    val groups: List<String>? = null,
    val catchupMode: IptvCatchupMode = IptvCatchupMode.AUTOMATIC,
    val catchupDays: Int? = null,
)

/**
 * A channel of a source. [key] is stable across reloads (derived from the entry, not its URL, so favourites survive a
 * provider's token rotation) and unique within the source.
 *
 * @param headers what the stream demands (`#EXTVLCOPT:http-user-agent`/`http-referrer`, or `|User-Agent=…` after the
 *   URL), sent with the stream's requests.
 * @param catchup what the playlist entry says about its archive; [archiveDays] what the Xtream panel says (its
 *   `tv_archive` flag and `tv_archive_duration`).
 */
@Serializable
data class IptvChannel(
    val key: String,
    val name: String,
    val streamUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val logo: String? = null,
    val group: String? = null,
    val tvgId: String? = null,
    val tvgName: String? = null,
    val number: String? = null,
    val catchup: M3uCatchup? = null,
    val archiveDays: Int? = null,
)

/** One airing from a guide, on the channel [channelKey] (an [IptvChannel.key]). Times are epoch seconds. */
@Serializable
data class IptvProgramme(
    val channelKey: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val subTitle: String? = null,
    val description: String? = null,
    val category: String? = null,
    val icon: String? = null,
    /** `S1 E3`-style episode text, from `<episode-num>`. */
    val episode: String? = null,
)

/**
 * What a source's guides say about its channels: each channel's airings sorted by start (one timeline per channel, an
 * overrunning entry ending where the next begins, a same-start duplicate dropped), and a logo for channels whose
 * playlist entry has none.
 *
 * @param fallbackLogos the guide's logo for channels whose playlist entry names a different one: the one to try when
 *   the playlist's does not load (a dead logo is no logo to the viewer either).
 */
@Serializable
data class IptvGuide(
    val programmes: Map<String, List<IptvProgramme>> = emptyMap(),
    val logos: Map<String, String> = emptyMap(),
    val fallbackLogos: Map<String, String> = emptyMap(),
)
