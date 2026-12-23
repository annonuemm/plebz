package com.edde746.plezy.output

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Process
import android.view.Display
import com.edde746.plezy.hardware.PlebzHardwareReport
import com.edde746.plezy.hardware.PlebzHardwareReport.Output

/**
 * Plebz: what this device can actually do, gathered in one pass (Plebz 2.x's `HardwareReport.kt`): the display's
 * modes, the HDR kinds the panel admits to, the audio formats the route takes untouched and the decoders the chip
 * carries. Nothing here changes anything, and every query is wrapped: a maker's missing implementation costs its own
 * line, never the report. Slow (the codec list), so off the main thread.
 */
internal object AndroidHardwareReport {
    private val videoCodecs = listOf(
        "H.264" to MediaFormat.MIMETYPE_VIDEO_AVC,
        "HEVC" to MediaFormat.MIMETYPE_VIDEO_HEVC,
        "AV1" to "video/av01",
        "VP9" to MediaFormat.MIMETYPE_VIDEO_VP9,
        "Dolby Vision" to MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION,
        "MPEG-2" to MediaFormat.MIMETYPE_VIDEO_MPEG2,
    )

    /** Encodings worth asking about, in the order a viewer would recognise them. */
    private val audioEncodings: List<Pair<String, Int>> = buildList {
        add("Dolby Digital (AC-3)" to AudioFormat.ENCODING_AC3)
        add("Dolby Digital Plus (E-AC-3)" to AudioFormat.ENCODING_E_AC3)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            add("Dolby Atmos (E-AC-3 JOC)" to AudioFormat.ENCODING_E_AC3_JOC)
            add("Dolby TrueHD" to AudioFormat.ENCODING_DOLBY_TRUEHD)
        }
        add("DTS" to AudioFormat.ENCODING_DTS)
        add("DTS-HD" to AudioFormat.ENCODING_DTS_HD)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add("DTS:X" to AudioFormat.ENCODING_DTS_UHD_P2)
    }

    fun read(context: Context, activity: Activity?, television: Boolean): PlebzHardwareReport {
        val display = currentDisplay(context, activity)
        return PlebzHardwareReport(
            device = device(context, television),
            display = display?.let(::displayOf),
            hdr = display?.let(::hdrOf),
            audio = audio(context),
            video = video(),
        )
    }

    private fun device(context: Context, television: Boolean): PlebzHardwareReport.Device {
        val memory = runCatching {
            val manager = context.getSystemService(ActivityManager::class.java)
            val info = ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
            info.totalMem to manager.isLowRamDevice
        }.getOrNull()
        return PlebzHardwareReport.Device(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            androidRelease = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            abis = Build.SUPPORTED_ABIS.toList(),
            app64Bit = runCatching { Process.is64Bit() }.getOrNull(),
            memoryBytes = memory?.first,
            lowMemory = memory?.second == true,
            television = television,
        )
    }

    private fun currentDisplay(context: Context, activity: Activity?): Display? = runCatching {
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity?.display else null)
            ?: context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    }.getOrNull()

    private fun displayOf(display: Display): PlebzHardwareReport.Display? = runCatching {
        val modes = display.supportedModes.map(::modeOf)
        PlebzHardwareReport.Display(current = runCatching { modeOf(display.mode) }.getOrNull(), modes = modes)
    }.getOrNull()

    private fun modeOf(mode: Display.Mode) = PlebzHardwareReport.Mode(mode.physicalWidth, mode.physicalHeight, mode.refreshRate)

    private fun hdrOf(display: Display): PlebzHardwareReport.Hdr {
        @Suppress("DEPRECATION")
        val capabilities = runCatching { display.hdrCapabilities }.getOrNull()
        val types = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                display.mode.supportedHdrTypes
            } else {
                @Suppress("DEPRECATION")
                capabilities?.supportedHdrTypes ?: IntArray(0)
            }
        }.getOrDefault(IntArray(0))
        return PlebzHardwareReport.Hdr(
            // Viewers know Dolby Vision first, then the HDR10 family, then HLG.
            types = types.distinct().sortedBy { HDR_ORDER.indexOf(it).let { index -> if (index < 0) Int.MAX_VALUE else index } }.map(::hdrName),
            maxLuminance = capabilities?.desiredMaxLuminance?.takeIf { it > 0f },
            wideColorGamut = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) runCatching { display.isWideColorGamut }.getOrNull() else null,
        )
    }

    private val HDR_ORDER = listOf(
        Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION,
        Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS,
        Display.HdrCapabilities.HDR_TYPE_HDR10,
        Display.HdrCapabilities.HDR_TYPE_HLG,
    )

    private fun hdrName(type: Int): String = when (type) {
        Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
        Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
        Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
        Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
        else -> "HDR ($type)"
    }

    private fun audio(context: Context): PlebzHardwareReport.Audio {
        val manager = context.getSystemService(AudioManager::class.java)
        // Asking a format of the route needs Android 10; before it the answer would be a guess, so the formats stay out.
        val formats = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            audioEncodings.map { (name, encoding) -> PlebzHardwareReport.AudioFormat(name, directPlaybackSupported(encoding)) }
        } else {
            emptyList()
        }
        return PlebzHardwareReport.Audio(
            outputs = manager?.let(::outputs).orEmpty(),
            maxChannels = maxChannelCount(),
            formats = formats,
            passthrough = DeviceOutput.passthroughCodecs(context),
        )
    }

    /** Whether the route takes [encoding] untouched, which is what "passthrough" means in practice. */
    private fun directPlaybackSupported(encoding: Int): Boolean = runCatching {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && AudioTrack.isDirectPlaybackSupported(
            AudioFormat.Builder().setEncoding(encoding).setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_OUT_5POINT1).build(),
            mediaAttributes(),
        )
    }.getOrDefault(false)

    private fun mediaAttributes() = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
        .build()

    /** The outputs the sound can go to; the phone's earpiece and the like are left out. */
    private fun outputs(manager: AudioManager): List<Output> = runCatching {
        manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).mapNotNull { outputOf(it.type) }.distinct()
    }.getOrDefault(emptyList())

    private fun outputOf(type: Int): Output? = when {
        type == AudioDeviceInfo.TYPE_HDMI -> Output.HDMI
        type == AudioDeviceInfo.TYPE_HDMI_ARC -> Output.HDMI_ARC
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && type == AudioDeviceInfo.TYPE_HDMI_EARC -> Output.HDMI_EARC
        type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> Output.SPEAKER
        type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> Output.BLUETOOTH
        type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || type == AudioDeviceInfo.TYPE_WIRED_HEADSET -> Output.HEADPHONES
        type == AudioDeviceInfo.TYPE_USB_DEVICE || type == AudioDeviceInfo.TYPE_USB_HEADSET -> Output.USB
        // The earpiece, telephony, the FM tuner, buses: not where a film's sound goes.
        type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE || type == AudioDeviceInfo.TYPE_TELEPHONY || type == AudioDeviceInfo.TYPE_FM ||
            type == AudioDeviceInfo.TYPE_BUS || type == AudioDeviceInfo.TYPE_IP || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> null
        else -> Output.OTHER
    }

    /** The most PCM channels the route takes untouched: 8, 6 or 2; null before Android 10, which can't be asked. */
    private fun maxChannelCount(): Int? = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        listOf(
            8 to AudioFormat.CHANNEL_OUT_7POINT1_SURROUND,
            6 to AudioFormat.CHANNEL_OUT_5POINT1,
            2 to AudioFormat.CHANNEL_OUT_STEREO,
        ).firstOrNull { (_, mask) ->
            AudioTrack.isDirectPlaybackSupported(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(48000).setChannelMask(mask).build(),
                mediaAttributes(),
            )
        }?.first
    }.getOrNull()

    private fun video(): List<PlebzHardwareReport.Decoder> {
        val codecs = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.toList() }.getOrDefault(emptyList())
        return videoCodecs.map { (name, mime) ->
            val info = codecs.firstOrNull { candidate ->
                !candidate.isEncoder && candidate.supportedTypes.any { it.equals(mime, ignoreCase = true) } && hardware(candidate)
            }
            val capabilities = info?.let { runCatching { it.getCapabilitiesForType(mime) }.getOrNull() }
            val video = capabilities?.videoCapabilities
            PlebzHardwareReport.Decoder(
                name = name,
                hardware = info != null,
                maxWidth = video?.supportedWidths?.upper,
                maxHeight = video?.supportedHeights?.upper,
                tunneling = capabilities?.let {
                    runCatching { it.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_TunneledPlayback) }.getOrNull()
                } == true,
                softwareDecodes = mime != MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION,
            )
        }
    }

    /** A hardware decoder: `isHardwareAccelerated` from Android 10; before it, one that isn't Android's own software one. */
    private fun hardware(info: MediaCodecInfo): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        info.isHardwareAccelerated
    } else {
        !info.name.startsWith("OMX.google.") && !info.name.startsWith("c2.android.")
    }
}
