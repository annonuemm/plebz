package com.edde746.plezy.playback.mpv

import com.edde746.plezy.data.settings.DeviceSettings
import dev.edde746.mpv.engine.MpvState
import dev.edde746.mpv.engine.MpvUserConfig

/**
 * What a video engine's mpv takes from this device's settings as it starts, one table for every engine. The engine
 * sets [properties] and the stored audio output ([preferredAudioDevice]) once mpv runs, before the user's mpv.conf
 * ([userConfig]), so a line there wins; then [volumeMax] and the opening [volume], which the app keeps.
 */
object MpvStartup {
    /**
     * The user's mpv.conf ([DeviceSettings.mpvConfigText]) for an engine: mpv reads it after the engine's own options,
     * and its lines win over the app's later writes ([MpvUserConfig]). `hdr-enabled` and `hdr-tone-mapping` lines are
     * left out, with a warning: they are the player's HDR settings, not mpv options.
     */
    fun userConfig(settings: DeviceSettings): MpvUserConfig = MpvUserConfig.of(settings.mpvConfigText, APP_SETTINGS, MpvLog.engine)

    /**
     * Plebz: [userConfig] for a Live TV playback engine, prepending the Live-Puffer (`cache-pause-initial` and
     * `cache-pause-wait`) so live channels open immediately when Live-Puffer is Off (instead of upstream's 6-second
     * initial buffer pause) and honour 2s/4s/8s when configured. Any line in the user's own `mpv.conf` follows and
     * still wins.
     */
    fun liveUserConfig(settings: DeviceSettings, dolbyDigital: Boolean = false, tv: Boolean = false, mediatek: Boolean = false): MpvUserConfig {
        val text = buildString {
            if (tv) append(TV_PCM_OUTPUT).append('\n').append(TV_SUBTITLE_SIZE).append('\n')
            if (tv && mediatek) append(MEDIATEK_SUBTITLES).append('\n')
            if (dolbyDigital) append(DOLBY_DIGITAL_FILTER).append('\n')
            // Plebz: a live stream is studied 1.5 s at most before it plays (Plebz 2.x, 719): FFmpeg otherwise reads a
            // transport stream up to 7 s for streams it announces but that send little (raw playlist channels).
            append("demuxer-lavf-analyzeduration=").append(com.edde746.plezy.iptv.IPTV_ANALYZE_DURATION_SECONDS).append('\n')
            for ((key, value) in settings.liveTvBuffer.mpvProperties) {
                append(key).append('=').append(value).append('\n')
            }
            if (settings.mpvConfigText.isNotEmpty()) append(settings.mpvConfigText)
        }
        return MpvUserConfig.of(text, APP_SETTINGS, MpvLog.engine)
    }

    /**
     * Plebz: [userConfig] for a film and series engine, prepending `network-timeout` [VOD_NETWORK_TIMEOUT_SECONDS] (Plebz
     * 2.x 1.47.2): the library holds a network read 60 s for direct play, and a remote 10 Mbps file's cache (64 MiB, about
     * 55 s) ran dry while a connection hung without closing, before FFmpeg reconnected. A false trip is only a reconnect
     * that resumes at the same byte. The library's per-file value yields to a config line, so transcodes take it too
     * (2.x: 20 s; the library has no per-load hook). A `network-timeout` line in the user's own mpv.conf follows and wins.
     */
    fun vodUserConfig(settings: DeviceSettings, dolbyDigital: Boolean = false, tv: Boolean = false, mediatek: Boolean = false): MpvUserConfig {
        val text = buildString {
            if (tv) append(TV_PCM_OUTPUT).append('\n').append(TV_SUBTITLE_SIZE).append('\n')
            if (tv && mediatek) append(MEDIATEK_SUBTITLES).append('\n')
            if (dolbyDigital) append(DOLBY_DIGITAL_FILTER).append('\n')
            append("network-timeout=").append(VOD_NETWORK_TIMEOUT_SECONDS).append('\n')
            if (settings.mpvConfigText.isNotEmpty()) append(settings.mpvConfigText)
        }
        return MpvUserConfig.of(text, APP_SETTINGS, MpvLog.engine)
    }

    /**
     * Plebz: the sound as Dolby Digital ([com.edde746.plezy.settings.AppSettings.dolbyDigitalOutput]): mpv's AC3 encoder at
     * 640 kbit/s, wrapped for passthrough, from one channel up (its default leaves stereo alone). Compressed sound already
     * passed through bypasses it. A line in the user's mpv.conf that sets `af` follows and wins; while it holds `af`, the
     * player's normalization filter yields, as it does to any of the user's filters.
     */
    const val DOLBY_DIGITAL_FILTER = "af=lavcac3enc=tospdif=yes:minch=1:bitrate=640"

    /**
     * Plebz: on a TV decoded sound goes out as 16-bit PCM, not float: some boxes' audio drivers take 5.1 in float and
     * play silence, one until its restart in every app (Plezy #3331, a Mi Box S; Plezy 3.0 beta 13 keeps float for mono
     * and stereo only, in its newer player library). Sound passed through is not touched. An `audiotrack-pcm-float`
     * line in the user's mpv.conf follows and wins.
     */
    const val TV_PCM_OUTPUT = "audiotrack-pcm-float=no"

    /**
     * Plebz: on a TV text subtitles are sized by the screen, so the size set is the same in every film (as in Plebz 1.x).
     * The library sizes them by the picture, for upright phones, which drew them a quarter smaller in a 2.39:1 film than in
     * a 16:9 one. A `sub-scale-with-window` line in the user's mpv.conf follows and wins.
     */
    const val TV_SUBTITLE_SIZE = "sub-scale-with-window=yes"

    /**
     * Plebz: on a MediaTek TV the subtitles' plane is presented only when it changes, not with every frame of the video:
     * that is the likely cause of a Hisense TV losing frames while subtitles are on (Plezy #3431). Amlogic boxes need the
     * repeats. The option is our player library's since 0.1.4-plebz.3; Plezy's engine sets it itself from 0.2.x on.
     */
    const val MEDIATEK_SUBTITLES = "vo-mediacodec-osd-repeat=no"

    /**
     * Plebz: whether Android's names say MediaTek: the chip's maker ([socManufacturer], from Android 12 on), before that the
     * [hardware], which is its part number there (`mt8696`), as the engine tells it for the subtitles' delay.
     */
    fun isMediatek(socManufacturer: String?, hardware: String): Boolean =
        socManufacturer?.equals("mediatek", ignoreCase = true) ?: MEDIATEK_HARDWARE.matches(hardware.lowercase())

    private val MEDIATEK_HARDWARE = Regex("mt\\d{4}[a-z]?")

    /** Plebz: how long a film or series stream may hang before FFmpeg reconnects ([vodUserConfig]). */
    const val VOD_NETWORK_TIMEOUT_SECONDS = 15

    /** The names of the user's mpv.conf that are the player's own settings, each with why its line is skipped. */
    val APP_SETTINGS: Map<String, String> = listOf("hdr-enabled", "hdr-tone-mapping").associateWith {
        "it is the player's HDR setting, not an mpv option: set it in the player's HDR settings"
    }

    /**
     * The settings' properties, in their order: `msg-level` ([msgLevel]) and, on a [desktop], `screenshot-directory`,
     * the user's Pictures.
     */
    fun properties(settings: DeviceSettings, desktop: Boolean): List<Pair<String, String>> = buildList {
        add("msg-level" to msgLevel(settings.debugLogging))
        if (desktop) add("screenshot-directory" to SCREENSHOT_DIRECTORY)
    }

    /** `msg-level`: everything at debug with debug logging on (FFmpeg's video decoders only from warnings), else errors. */
    fun msgLevel(debugLogging: Boolean): String = if (debugLogging) "all=debug,ffmpeg/video=warn" else "all=error"

    /** The level the engine asks mpv's log messages at (`mpv_request_log_messages`): verbose with debug logging on. */
    fun logLevel(debugLogging: Boolean): String = if (debugLogging) "v" else "warn"

    /** Where mpv's `screenshot` command saves on the desktops: the user's Pictures. */
    const val SCREENSHOT_DIRECTORY = "~/Pictures"

    /**
     * The stored audio output ([DeviceSettings.audioOutputDevice]) when mpv's `audio-device-list` ([deviceList], its
     * JSON) has an entry of that name; null for `auto` and for a device not there now (unplugged: the system's choice
     * plays).
     */
    fun preferredAudioDevice(settings: DeviceSettings, deviceList: String?): String? =
        storedAudioDevice(settings)?.takeIf { stored -> MpvState.audioDevices(deviceList).any { it.name == stored } }

    /** The stored audio output ([DeviceSettings.audioOutputDevice]); null for `auto`, the system's choice. */
    fun storedAudioDevice(settings: DeviceSettings): String? = settings.audioOutputDevice.takeIf { it.isNotEmpty() && it != AUTO }

    /** mpv's `volume-max`: the `max_volume` setting. */
    fun volumeMax(settings: DeviceSettings): Double = settings.maxVolume.toDouble()

    /** The volume the player opens at: the last one the viewer chose, within [volumeMax]. */
    fun volume(settings: DeviceSettings): Double = settings.volume.coerceIn(0.0, volumeMax(settings))

    private const val AUTO = "auto"
}
