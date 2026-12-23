package com.edde746.plezy.importer

import com.edde746.plezy.data.db.Live_tv_favorite
import com.edde746.plezy.data.livetv.parseFavoriteChannelList
import com.edde746.plezy.importer.EarlierReleasePrefValue.BoolValue
import com.edde746.plezy.importer.EarlierReleasePrefValue.StringValue
import com.edde746.plezy.iptv.IptvBackend
import com.edde746.plezy.iptv.IptvSources
import com.edde746.plezy.iptv.Plebz2IptvImport
import com.edde746.plezy.livetv.LiveTvChannelLayout
import com.edde746.plezy.log.Log
import com.edde746.plezy.profiles.profileUserScope
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.settings.ProfileSettings
import com.edde746.plezy.tmdb.TmdbKey
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Plebz: what Plebz 2.x (Flutter) kept beyond Plezy, brought into this app's shape. Most of its settings kept their keys
// and need nothing; here are the ones that were renamed or are stored another way.

/** Plebz: whether these are Plebz 2.x's preferences: it notes the build it last started as, and its look. */
internal val EarlierReleasePrefs.isPlebz: Boolean
    get() = PLEBZ_KEYS.any { it in values }

/**
 * Plebz: 2.x's preferences under this app's keys and values. Its look isn't taken (Monochrom replaced Glas and Flach),
 * only the black ground; nor its screensaver and playlists switches, which this app decides anew. A device that comes from
 * 2.x never sees the first-run setup.
 */
internal fun EarlierReleasePrefs.translatedFromPlebz(): EarlierReleasePrefs {
    val next = LinkedHashMap(values)
    fun rename(from: String, to: String) {
        next.remove(from)?.let { if (to !in next) next[to] = it }
    }
    rename("layout_mode", AppSettings.layoutMode.key)
    rename("match_display_resolution", AppSettings.matchContentResolution.key)
    rename(if (string("app_theme_variant") == "flach") "flach_ultra_blur" else "glas_ultra_blur", AppSettings.ultraBlur.key)

    val black = next.remove(AppSettings.themeMode.key) == StringValue("oled")
    if (black) next[AppSettings.themeMode.key] = StringValue("monoOled")

    // 2.x's names are this enum's in camel case.
    string(AppSettings.plebzUpdateOffer.key)?.let { offer ->
        next[AppSettings.plebzUpdateOffer.key] = StringValue(offer.replace(CAPITAL) { "_${it.value}" }.uppercase())
    }
    // The switch the choice of three replaced: off meant Plezy's button.
    if (bool("show_up_next_panel") == false && AppSettings.endOfEpisodeStyle.key !in next) {
        next[AppSettings.endOfEpisodeStyle.key] = StringValue("plezyPrompt")
    }
    string(AppSettings.programReminders.key)?.let { next[AppSettings.programReminders.key] = StringValue(translatedReminders(it)) }
    for ((key, value) in values) {
        if (value is StringValue && key.startsWith("user_") && key.endsWith(CHANNEL_LAYOUT)) {
            next.remove(key)
            next[key.removeSuffix(CHANNEL_LAYOUT) + "_" + ProfileSettings.liveTvChannelLayout.baseKey] = StringValue(translatedLayout(value.value))
        }
    }
    next[AppSettings.plebzSetupSeen.key] = BoolValue(true)
    return EarlierReleasePrefs(next, legacyStore)
}

/**
 * Plebz: a channel's scope key (`<server>\u0000<dvr>\u0000<key>`) as this app builds it: an IPTV source is its bare id
 * in 2.x, without a DVR, and here a server id of its own with [IptvBackend.DVR_KEY]. A server's channel keeps its key.
 */
internal fun translatedChannelKey(key: String): String {
    val server = key.substringBefore('\u0000', "")
    val channel = key.substringAfterLast('\u0000')
    if (server.isEmpty() || !channel.startsWith("iptv:$server:")) return key
    return "${IptvBackend.serverIdOf(server).value}\u0000${IptvBackend.DVR_KEY}\u0000$channel"
}

private fun translatedLayout(stored: String): String {
    val layout = LiveTvChannelLayout.decode(stored)
    return layout.copy(
        channelOrder = layout.channelOrder.mapValues { (_, keys) -> keys.map(::translatedChannelKey) },
        hiddenChannels = layout.hiddenChannels.mapTo(LinkedHashSet(), ::translatedChannelKey),
        channelNames = layout.channelNames.mapKeys { translatedChannelKey(it.key) },
    ).encode()
}

private fun translatedReminders(stored: String): String {
    val list = jsonTree(stored) as? JsonArray ?: return stored
    return JsonArray(
        list.map { entry ->
            val channel = ((entry as? JsonObject)?.get("channel") as? JsonPrimitive)?.takeIf { it.isString } ?: return@map entry
            JsonObject((entry as JsonObject) + ("channel" to JsonPrimitive(translatedChannelKey(channel.content))))
        },
    ).toString()
}

/** Plebz: what 2.x kept that isn't a setting here: [secrets] for the secret store and the IPTV sources' favourites. */
internal class PlebzExtras(val secrets: Map<String, ByteArray>, val favorites: List<Live_tv_favorite>, val iptvSources: Int)

/**
 * Plebz: the IPTV sources of every profile, their favourite channels and the TMDB key in 2.x's [prefs]. 2.x kept a
 * profile's under its scope ([profileUserScope]), the sources here go by the profile's full id: [profileIds] are all this
 * install knows.
 */
internal fun plebzExtras(prefs: EarlierReleasePrefs, profileIds: Set<String>): PlebzExtras {
    val secrets = LinkedHashMap<String, ByteArray>()
    val favorites = ArrayList<Live_tv_favorite>()
    val idsByScope = profileIds.groupBy(::profileUserScope)
    var sourceCount = 0
    for ((key, value) in prefs.values) {
        if (value !is StringValue) continue
        if (key.startsWith("user_") && key.endsWith(IPTV_SOURCES)) {
            val sources = Plebz2IptvImport.sourcesOf(value.value)
            if (sources.isEmpty()) continue
            val scope = key.removePrefix("user_").removeSuffix(IPTV_SOURCES)
            val ids = idsByScope[profileUserScope(scope)]
            if (ids == null) {
                Log.w(TAG) { "no profile has the scope of ${sources.size} IPTV sources: they aren't imported" }
                continue
            }
            sourceCount += sources.size
            for (id in ids) secrets[IptvSources.keyOf(id)] = IptvSources.encode(sources)
        } else if (key.startsWith(IPTV_FAVORITES)) {
            val sourceId = key.removePrefix(IPTV_FAVORITES)
            val channels = try {
                parseFavoriteChannelList(value.value)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG) { "an IPTV source's favourite channels don't read (${e::class.simpleName}): they aren't imported" }
                continue
            }
            channels.distinctBy { it.id }.forEachIndexed { position, channel ->
                favorites += Live_tv_favorite(
                    key, position.toLong(), IptvBackend.favoriteSourceOf(sourceId), channel.id, channel.title, channel.thumb, channel.vcn,
                )
            }
        }
    }
    prefs.string(TMDB_KEY)?.trim()?.takeIf { it.isNotEmpty() }?.let { secrets[TmdbKey.SECRET_KEY] = it.encodeToByteArray() }
    return PlebzExtras(secrets, favorites, sourceCount)
}

private const val TAG = "import"
private const val CHANNEL_LAYOUT = "_live_tv_channel_layout"
private const val IPTV_SOURCES = "_iptv_sources"
private const val IPTV_FAVORITES = "iptv:"
private const val TMDB_KEY = "tmdb_api_key"
private val CAPITAL = Regex("[A-Z]")
private val PLEBZ_KEYS = listOf("plebz_last_seen_build", "app_theme_variant", "plebz_fixed_choices_dropped")
