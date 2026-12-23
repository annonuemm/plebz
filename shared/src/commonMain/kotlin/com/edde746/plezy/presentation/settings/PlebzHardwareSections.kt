package com.edde746.plezy.presentation.settings

import com.edde746.plezy.format.formatByteSize
import com.edde746.plezy.hardware.PlebzHardwareReport
import com.edde746.plezy.hardware.PlebzHardwareReport.Output
import com.edde746.plezy.strings.T
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One line of the hardware report: a [name] and what the device answered. [supported] is true or false where the line
 * is a capability (a tick or a stroke beside it), null where it is a plain reading ([icon] then names its subject).
 */
internal data class HardwareFact(
    val id: String,
    val name: String,
    val value: String,
    val supported: Boolean? = null,
    val icon: SettingIcon = SettingIcon.INFO,
) {
    /** The icon the row leads with: a capability's answer, else its subject. */
    val rowIcon: SettingIcon
        get() = when (supported) {
            true -> SettingIcon.CHECK_CIRCLE
            false -> SettingIcon.UNSUPPORTED
            null -> icon
        }
}

internal data class HardwareSection(val id: String, val title: String, val facts: List<HardwareFact>)

/**
 * Plebz: the hardware report ([PlebzHardwareReport]) as sections to show and to copy (Plebz 2.x's
 * `HardwareReportService.sectionsFrom`), with an overview first: the questions a viewer comes with ("does my box do 4K,
 * HDR, films at 24p, surround sound?") answered before the detail. Display modes come grouped by resolution, every
 * rate named, since that is the list the frame-rate matching picks from.
 */
internal object PlebzHardwareSections {
    fun of(report: PlebzHardwareReport): List<HardwareSection> = listOf(
        HardwareSection(OVERVIEW, T.plebzHardware.overview, overview(report)),
        HardwareSection(DEVICE, T.plebzHardware.device, device(report.device)),
        HardwareSection(DISPLAY, T.plebzHardware.display, display(report.display)),
        HardwareSection(COLOUR, T.plebzHardware.colour, hdr(report.hdr)),
        HardwareSection(AUDIO, T.plebzHardware.audio, audio(report.audio)),
        HardwareSection(VIDEO, T.plebzHardware.video, video(report.video)),
    ).filter { it.facts.isNotEmpty() }

    /** The whole report as text, for the clipboard: [header], then each section's lines. */
    fun asText(sections: List<HardwareSection>, header: String): String = buildString {
        appendLine(header)
        sections.forEach { section ->
            appendLine()
            appendLine("== ${section.title} ==")
            section.facts.forEach { appendLine("${it.name}: ${it.value}") }
        }
    }.trimEnd()

    private fun overview(report: PlebzHardwareReport): List<HardwareFact> {
        val display = report.display
        val largest = display?.modes?.maxByOrNull { it.width.toLong() * it.height }
        val cinema = display?.modes?.any { it.refreshRate in CINEMA_RATES }
        val hdr = report.hdr?.types.orEmpty()
        val passthrough = report.audio?.passthrough.orEmpty().map(::passthroughName).distinct()
        val hardware = report.video.filter { it.hardware }.map { it.name }
        return listOfNotNull(
            largest?.let { HardwareFact("$OVERVIEW.resolution", T.plebzHardware.highestResolution, resolutionName(it.width, it.height) ?: size(it.width, it.height), icon = SettingIcon.HD) },
            report.hdr?.let { HardwareFact("$OVERVIEW.hdr", T.plebzHardware.hdrFormats, hdr.joinToString().ifEmpty { T.plebzHardware.none }, hdr.isNotEmpty()) },
            cinema?.let { HardwareFact("$OVERVIEW.cinema", T.plebzHardware.cinema, yesNo(it), it) },
            report.audio?.let {
                HardwareFact("$OVERVIEW.passthrough", T.plebzHardware.passthrough, passthrough.joinToString().ifEmpty { T.plebzHardware.no }, passthrough.isNotEmpty())
            },
            report.video.takeIf { it.isNotEmpty() }?.let {
                HardwareFact("$OVERVIEW.decoders", T.plebzHardware.decoders, hardware.joinToString().ifEmpty { T.plebzHardware.none }, hardware.isNotEmpty())
            },
        )
    }

    private fun device(device: PlebzHardwareReport.Device?): List<HardwareFact> {
        device ?: return emptyList()
        val maker = device.manufacturer?.trim().orEmpty()
        val model = device.model?.trim().orEmpty()
        // "Google Pixel 8" over "Google Google Pixel 8": many makers repeat their name in the model.
        val name = if (maker.isEmpty() || model.startsWith(maker, ignoreCase = true)) model else "$maker $model".trim()
        return listOfNotNull(
            name.takeIf { it.isNotEmpty() }?.let {
                HardwareFact("$DEVICE.model", T.plebzHardware.model, it, icon = if (device.television == true) SettingIcon.TV else SettingIcon.PHONE_ANDROID)
            },
            device.androidRelease?.let { release ->
                HardwareFact("$DEVICE.system", T.plebzHardware.system, "Android $release" + (device.sdkInt?.let { " (API $it)" } ?: ""), icon = SettingIcon.INFO)
            },
            device.abis.takeIf { it.isNotEmpty() }?.let { HardwareFact("$DEVICE.abis", T.plebzHardware.architecture, it.joinToString(), icon = SettingIcon.MEMORY) },
            device.app64Bit?.let { HardwareFact("$DEVICE.app", T.plebzHardware.appArchitecture, T.plebzHardware.bits(if (it) "64" else "32"), icon = SettingIcon.MEMORY) },
            device.memoryBytes?.takeIf { it > 0 }?.let { bytes ->
                val size = formatByteSize(bytes)
                HardwareFact("$DEVICE.memory", T.plebzHardware.memory, if (device.lowMemory) T.plebzHardware.memoryLow(size) else size, icon = SettingIcon.MEMORY)
            },
            device.television?.let { HardwareFact("$DEVICE.tv", T.plebzHardware.television, yesNo(it), it) },
        )
    }

    private fun display(display: PlebzHardwareReport.Display?): List<HardwareFact> {
        display ?: return listOf(HardwareFact("$DISPLAY.unavailable", T.plebzHardware.displayModes, T.plebzHardware.notAvailable, icon = SettingIcon.DISPLAY))
        // One mode means the system decides and an app cannot: a phone, or a stick whose maker locked the output.
        val canSwitch = display.modes.size > 1
        val byResolution = display.modes
            .groupBy { it.width to it.height }
            .entries
            .sortedWith(compareByDescending<Map.Entry<Pair<Int, Int>, List<PlebzHardwareReport.Mode>>> { it.key.first.toLong() * it.key.second }.thenByDescending { it.key.first })
        return listOfNotNull(
            display.current?.let { HardwareFact("$DISPLAY.current", T.plebzHardware.currentMode, mode(it), icon = SettingIcon.DISPLAY) },
            HardwareFact("$DISPLAY.switching", T.plebzHardware.modeSwitching, if (canSwitch) T.plebzHardware.possible else T.plebzHardware.notPossible, canSwitch),
        ) + byResolution.map { (resolution, modes) ->
            val (width, height) = resolution
            val rates = modes.map { it.refreshRate }.sorted().map(::rate).distinct()
            HardwareFact("$DISPLAY.mode.${width}x$height", size(width, height), rates.joinToString(" · ") + " Hz", icon = SettingIcon.HD)
        }
    }

    private fun hdr(hdr: PlebzHardwareReport.Hdr?): List<HardwareFact> {
        hdr ?: return emptyList()
        return listOfNotNull(
            HardwareFact("$COLOUR.hdr", T.plebzHardware.hdrFormats, hdr.types.joinToString().ifEmpty { T.plebzHardware.none }, hdr.types.isNotEmpty()),
            hdr.wideColorGamut?.let { HardwareFact("$COLOUR.wide", T.plebzHardware.wideColour, yesNo(it), it) },
            hdr.maxLuminance?.takeIf { it > 0f }?.let {
                HardwareFact("$COLOUR.peak", T.plebzHardware.peakBrightness, T.plebzHardware.nits(it.roundToInt().toString()), icon = SettingIcon.BRIGHTNESS)
            },
        )
    }

    private fun audio(audio: PlebzHardwareReport.Audio?): List<HardwareFact> {
        audio ?: return emptyList()
        return listOfNotNull(
            audio.outputs.takeIf { it.isNotEmpty() }?.let { outputs ->
                HardwareFact("$AUDIO.output", T.plebzHardware.output, outputs.map(::outputName).distinct().joinToString(), icon = SettingIcon.SPEAKER)
            },
            audio.maxChannels?.takeIf { it > 0 }?.let { HardwareFact("$AUDIO.channels", T.plebzHardware.channels, channels(it), icon = SettingIcon.SURROUND) },
        ) + audio.formats.mapIndexed { index, format ->
            HardwareFact("$AUDIO.format.$index", format.name, yesNo(format.supported), format.supported)
        }
    }

    private fun video(decoders: List<PlebzHardwareReport.Decoder>): List<HardwareFact> = decoders.mapIndexed { index, decoder ->
        val value = if (decoder.hardware) {
            listOfNotNull(
                T.plebzHardware.hardware,
                if (decoder.maxWidth != null && decoder.maxHeight != null) T.plebzHardware.upTo(size(decoder.maxWidth, decoder.maxHeight)) else null,
                T.plebzHardware.tunneling.takeIf { decoder.tunneling },
            ).joinToString(" · ")
        } else if (decoder.softwareDecodes) {
            T.plebzHardware.softwareOnly
        } else {
            // Dolby Vision without the chip's decoder: "software only" would promise a picture there is none of.
            T.plebzHardware.no
        }
        HardwareFact("$VIDEO.$index", decoder.name, value, decoder.hardware)
    }

    private fun yesNo(value: Boolean) = if (value) T.plebzHardware.yes else T.plebzHardware.no

    /** "3840 × 2160". */
    fun size(width: Int, height: Int) = "$width × $height"

    private fun mode(mode: PlebzHardwareReport.Mode) = "${size(mode.width, mode.height)} · ${rate(mode.refreshRate)} Hz"

    /** The common name of a resolution ("4K", "Full HD"), or null for one without. */
    fun resolutionName(width: Int, height: Int): String? = when {
        width >= 7680 && height >= 4320 -> "8K"
        width >= 3840 && height >= 2160 -> "4K"
        width >= 2560 && height >= 1440 -> "QHD"
        width >= 1920 && height >= 1080 -> "Full HD"
        width >= 1280 && height >= 720 -> "HD"
        else -> null
    }

    /**
     * A refresh rate as viewers know it: whole rates plain ("24"), the NTSC ones to three places without trailing
     * zeros ("23,976", "59,94"). Android reports 23.976025 and the like.
     */
    fun rate(hz: Float): String {
        val whole = hz.roundToInt()
        if (abs(hz - whole) < 0.005f) return whole.toString()
        val thousandths = (hz * 1000).roundToInt()
        val fraction = (thousandths % 1000).toString().padStart(3, '0').trimEnd('0')
        return "${thousandths / 1000}${T.format.size.decimalSeparator}$fraction"
    }

    /** "7.1 (8 channels)", "5.1 (6 channels)", "Stereo". */
    private fun channels(count: Int): String = when (count) {
        8 -> T.plebzHardware.channelLayout("7.1", "8")
        6 -> T.plebzHardware.channelLayout("5.1", "6")
        2 -> T.plebzHardware.stereo
        else -> count.toString()
    }

    private fun outputName(output: Output): String = when (output) {
        Output.HDMI -> "HDMI"
        Output.HDMI_ARC -> "HDMI ARC"
        Output.HDMI_EARC -> "HDMI eARC"
        Output.SPEAKER -> T.plebzHardware.speaker
        Output.BLUETOOTH -> T.plebzHardware.bluetooth
        Output.HEADPHONES -> T.plebzHardware.headphones
        Output.USB -> "USB"
        Output.OTHER -> T.plebzHardware.otherOutput
    }

    /** mpv's `audio-spdif` name as viewers know the format. */
    private fun passthroughName(codec: String): String = when (codec.lowercase()) {
        "ac3" -> "Dolby Digital"
        "eac3" -> "Dolby Digital Plus"
        "truehd" -> "Dolby TrueHD"
        "dts" -> "DTS"
        "dts-hd" -> "DTS-HD"
        else -> codec
    }

    /** The rates a film plays at without judder: 24 and 23.976 frames a second. */
    private val CINEMA_RATES = 23.9f..24.1f

    const val OVERVIEW = "overview"
    const val DEVICE = "device"
    const val DISPLAY = "display"
    const val COLOUR = "colour"
    const val AUDIO = "audio"
    const val VIDEO = "video"
}
