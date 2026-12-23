package com.edde746.plezy.output

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.provider.Settings
import android.view.Display
import dev.edde746.mpv.engine.android.DisplayHdr
import dev.edde746.mpv.engine.android.supportedPassthroughCodecs
import com.edde746.plezy.playback.output.DisplayInfo
import com.edde746.plezy.playback.output.DisplayMode
import com.edde746.plezy.playback.output.VideoCapabilities
import com.edde746.plezy.playback.output.VideoCodec
import com.edde746.plezy.presentation.settings.DeviceFeatures

/**
 * What this device's display and audio route can do (detected here and reported to
 * shared code): the display's modes and HDR for the output plan, the compressed formats the route takes undecoded for
 * passthrough, and from both, which device settings apply here ([features]).
 */
internal object DeviceOutput {
    /** The default display: its modes (physical size), the current one, and its HDR support (always on where present). */
    fun display(context: Context): DisplayInfo? {
        val display = defaultDisplay(context) ?: return null
        val modes = display.supportedModes.map { DisplayMode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate.toDouble()) }
        val hdr = DisplayHdr.hdrTypes(context).isNotEmpty()
        return DisplayInfo(modes, modes.firstOrNull { it.id == display.mode.modeId }, hdrSupported = hdr, hdrEnabled = hdr)
    }

    /**
     * The device settings that do something here:
     * - HDR: the display shows HDR and the app can keep a video from it (`SurfaceView.setDesiredHdrHeadroom`, API 35)
     *   on phones and tablets. A TV's HDMI output follows the content by the system's own setting, which an app
     *   can't switch.
     * - Matching the frame rate: every Android device, whose window's preferred mode switches the display (TVs, and
     *   phones and tablets whose panels have several rates).
     * - Passthrough: the current audio route takes a compressed surround format undecoded.
     * - Its total memory, which a large Buffer Size is warned against.
     */
    fun features(context: Context, television: Boolean): DeviceFeatures {
        val display = display(context)
        val memory = ActivityManager.MemoryInfo().also(context.getSystemService(ActivityManager::class.java)::getMemoryInfo)
        return DeviceFeatures(
            hardwareDecoding = true,
            hdr = !television && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && display?.hdrSupported == true,
            matchFrameRate = true,
            audioPassthrough = passthroughCodecs(context).isNotEmpty(),
            memoryBytes = memory.totalMem,
            // Plebz: all sound as Dolby Digital, automatic while the box passes through always.
            dolbyDigital = true,
            surroundAlways = surroundAlways(context),
        )
    }

    /**
     * Plebz: the system's surround sound is "Always" (`Settings.Global` `encoded_surround_output` = 2, AOSP's since
     * Android 9 and public as `AudioManager.getEncodedSurroundMode` from 12): every app's sound reaches HDMI as a box set
     * to pass through sends it. A vendor's own passthrough switch isn't seen; the setting's On covers it.
     */
    fun surroundAlways(context: Context): Boolean =
        runCatching { Settings.Global.getInt(context.contentResolver, ENCODED_SURROUND_OUTPUT, 0) == ENCODED_SURROUND_ALWAYS }.getOrDefault(false)

    /** Plebz: whether a video engine sends all sound as Dolby Digital ([com.edde746.plezy.data.settings.DeviceSettings.dolbyDigitalOn]). */
    fun dolbyDigital(context: Context, settings: com.edde746.plezy.data.settings.DeviceSettings, tv: Boolean): Boolean =
        settings.dolbyDigitalOn(tv, takesAc3 = AC3 in passthroughCodecs(context), surroundAlways = surroundAlways(context))

    private const val ENCODED_SURROUND_OUTPUT = "encoded_surround_output"
    private const val ENCODED_SURROUND_ALWAYS = 2
    private const val AC3 = "ac3"

    /**
     * What the display and the decoders take ([com.edde746.plezy.app.AppPlatform.videoCapabilities]): its HDR types,
     * and the video codecs a hardware decoder takes (`MediaCodecInfo.isHardwareAccelerated` from API 29; before it, a
     * decoder that isn't Android's own software one).
     */
    fun videoCapabilities(context: Context): VideoCapabilities {
        val hdrTypes = DisplayHdr.hdrTypes(context)
        val hardware = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
            !info.isEncoder && if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.isHardwareAccelerated
            } else {
                !info.name.startsWith("OMX.google.") && !info.name.startsWith("c2.android.")
            }
        }
        val types = hardware.flatMap { it.supportedTypes.asList() }.mapTo(mutableSetOf()) { it.lowercase() }
        return VideoCapabilities(
            hdr = hdrTypes.isNotEmpty(),
            dolbyVision = Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION in hdrTypes,
            hardwareCodecs = HARDWARE_TYPES.filterKeys { it in types }.values.toSet(),
        )
    }

    private val HARDWARE_TYPES = mapOf(
        MediaFormat.MIMETYPE_VIDEO_AVC to VideoCodec.AVC,
        MediaFormat.MIMETYPE_VIDEO_HEVC to VideoCodec.HEVC,
        "video/av01" to VideoCodec.AV1,
        MediaFormat.MIMETYPE_VIDEO_VP9 to VideoCodec.VP9,
    )

    /**
     * The compressed formats the current audio route carries undecoded, as mpv's `audio-spdif` names them
     * ([supportedPassthroughCodecs]: a codec the platform encodes, on a track shape mpv's audiotrack output opens, and
     * for DTS an HDMI sink that lists it). Empty decodes everything, as does a route the probe can't read.
     */
    fun passthroughCodecs(context: Context): List<String> = runCatching { supportedPassthroughCodecs(context) }.getOrDefault(emptyList())

    private fun defaultDisplay(context: Context): Display? =
        context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
}
