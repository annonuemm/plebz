package com.edde746.plezy

import android.content.Context
import android.os.Build
import com.edde746.plezy.data.settings.DeviceSettings
import com.edde746.plezy.log.Log
import com.edde746.plezy.net.trustedRootsFile
import com.edde746.plezy.output.DeviceOutput
import com.edde746.plezy.playback.mpv.MpvLog
import com.edde746.plezy.playback.mpv.MpvStartup
import dev.edde746.mpv.engine.AudioChannels
import dev.edde746.mpv.engine.AudioState
import dev.edde746.mpv.engine.PlayerEngine
import dev.edde746.mpv.engine.PlayerEngineListener
import dev.edde746.mpv.engine.android.AndroidEngineOptions
import dev.edde746.mpv.engine.android.AndroidSubtitleFonts
import dev.edde746.mpv.engine.android.HdrToSdr
import dev.edde746.mpv.engine.android.MpvEngineEvents
import dev.edde746.mpv.engine.android.MpvPlayerEngine
import java.io.File

/**
 * The library's mpv engine ([mpv]) as Plezy plays with it: built from the playback's [settings], and recording what
 * plays in [PlaybackDiagnostics] for the next launch's exit report: the playback from its load's start, so a crash
 * while mpv opens the file names it, the audio state it applied and its state as it changes. [extraOptions] and
 * [events] are a debug launch's.
 */
class PlezyMpvEngine private constructor(
    val mpv: MpvPlayerEngine,
    private val diagnostics: PlaybackDiagnostics,
    private val audioRelease: AudioOutputRelease,
) : PlayerEngine by mpv {
    constructor(
        context: Context,
        settings: DeviceSettings,
        tv: Boolean,
        subtitleFonts: AndroidSubtitleFonts?,
        extraOptions: Map<String, String>,
        events: MpvEngineEvents,
        // Plebz: true for Live TV playback engines so Live-Puffer mpv config applies instead of upstream's 6s pause.
        live: Boolean = false,
    ) : this(context, PlaybackDiagnostics(context, PlaybackDiagnostics.PLAYER_MPV), AudioOutputRelease(), settings, tv, subtitleFonts, extraOptions, events, live)

    private constructor(
        context: Context,
        diagnostics: PlaybackDiagnostics,
        audioRelease: AudioOutputRelease,
        settings: DeviceSettings,
        tv: Boolean,
        subtitleFonts: AndroidSubtitleFonts?,
        extraOptions: Map<String, String>,
        events: MpvEngineEvents,
        live: Boolean,
    ) : this(
        MpvPlayerEngine(
            context,
            // Plebz: all sound as Dolby Digital where the box needs it (DeviceOutput.dolbyDigital).
            engineOptions(
                settings,
                tv,
                subtitleFonts,
                if (live) extraOptions else verifiedTls(context) + extraOptions,
                audioRelease.following(diagnosed(events, diagnostics)),
                live,
                DeviceOutput.dolbyDigital(context, settings, tv),
            ),
        ),
        diagnostics,
        audioRelease,
    )

    override fun setListener(listener: PlayerEngineListener?) {
        mpv.setListener(
            listener?.let {
                PlayerEngineListener { state ->
                    diagnostics.update(state)
                    audioRelease.passthrough = state.audioPassthrough
                    it.onState(state)
                }
            },
        )
    }

    override fun release() {
        audioRelease.released()
        mpv.release()
        diagnostics.released()
    }

    internal companion object {
        /**
         * [events], and into [diagnostics] the playback as its load starts ([MpvEngineEvents.onLoad], before mpv opens
         * the file) and the audio state the engine applied.
         */
        internal fun diagnosed(events: MpvEngineEvents, diagnostics: PlaybackDiagnostics): MpvEngineEvents = object : MpvEngineEvents by events {
            override fun onLoad() {
                diagnostics.opened()
                events.onLoad()
            }

            override fun onAudioState(state: AudioState) {
                diagnostics.audio(normalization = state.normalization, downmix = state.channels == AudioChannels.STEREO)
                events.onAudioState(state)
            }
        }

        /**
         * Plebz: mpv checks the certificates of HTTPS media streams: films and series carry
         * the server's token in their address. The CA file holds the roots the app's HTTP client trusts (the
         * system's and the user's, [trustedRootsFile]), so a server the app can browse also plays. A live
         * engine gets the player library's own defaults, which check certificates too, against its own CA file: an
         * IPTV provider with a broken certificate probably doesn't play. Should one have to, exempt IPTV sources only,
         * never a media server's Live TV, whose address carries the token.
         */
        internal fun verifiedTls(context: Context): Map<String, String> = runCatching {
            mapOf("tls-verify" to "yes", "tls-ca-file" to trustedRootsFile(File(context.filesDir, "mpv")).absolutePath)
        }.getOrElse {
            Log.w("PlezyMpvEngine", it) { "no CA file for mpv" }
            emptyMap()
        }

        private fun engineOptions(
            settings: DeviceSettings,
            tv: Boolean,
            subtitleFonts: AndroidSubtitleFonts?,
            extraOptions: Map<String, String>,
            events: MpvEngineEvents,
            live: Boolean,
            dolbyDigital: Boolean,
        ): AndroidEngineOptions = AndroidEngineOptions {
            this.extraOptions = extraOptions
            this.tv = tv
            this.subtitleFonts = subtitleFonts
            osdRenderScale = settings.subtitleRenderResolution.androidRenderScale
            hdrOutput = settings.hdr
            dolbyVisionOutput = !settings.disableDolbyVision
            dolbyVisionConversion = settings.dvConversionMode.engine
            hdrToSdr = HdrToSdr.entries.first { it.mpv == settings.hdrSdrConversion.wire }
            volumeMax = MpvStartup.volumeMax(settings)
            logLevel = MpvStartup.logLevel(settings.debugLogging)
            // Plebz: apply Live-Puffer startup properties for Live TV engines; VOD engines reconnect a hung stream after
            // 15 s (MpvStartup.vodUserConfig). On a TV both send decoded sound as 16-bit PCM (MpvStartup.TV_PCM_OUTPUT) and size
            // subtitles by the screen (MpvStartup.TV_SUBTITLE_SIZE); a MediaTek one draws them only as they change
            // (MpvStartup.MEDIATEK_SUBTITLES).
            val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MANUFACTURER.takeUnless { it == Build.UNKNOWN } else null
            val mediatek = MpvStartup.isMediatek(soc, Build.HARDWARE)
            userConfig = if (live) MpvStartup.liveUserConfig(settings, dolbyDigital, tv, mediatek) else MpvStartup.vodUserConfig(settings, dolbyDigital, tv, mediatek)
            log = MpvLog.engine
            this.events = events
        }
    }
}
