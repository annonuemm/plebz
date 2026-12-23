package com.edde746.plezy.hardware

/**
 * Plebz: what this device says it can do, read at the moment it is asked for (Plebz 2.x's hardware test): its display
 * modes, the HDR kinds the panel admits to, the audio formats its route takes untouched and the decoders its chip
 * carries. A part the platform could not read is null (or empty) and shows as such, never as a capability the device
 * lacks.
 */
data class PlebzHardwareReport(
    val device: Device? = null,
    /** Null: the system would not describe its display. */
    val display: Display? = null,
    val hdr: Hdr? = null,
    val audio: Audio? = null,
    val video: List<Decoder> = emptyList(),
) {
    data class Device(
        val manufacturer: String? = null,
        val model: String? = null,
        val androidRelease: String? = null,
        val sdkInt: Int? = null,
        /** The processor's instruction sets, the preferred first. */
        val abis: List<String> = emptyList(),
        /** Whether the app itself runs as 64-bit code (a 32-bit APK on a 64-bit box runs as 32-bit). */
        val app64Bit: Boolean? = null,
        val memoryBytes: Long? = null,
        /** The system counts the device as short of memory. */
        val lowMemory: Boolean = false,
        val television: Boolean? = null,
    )

    /** One display mode: its physical size and refresh rate. */
    data class Mode(val width: Int, val height: Int, val refreshRate: Float)

    data class Display(val current: Mode?, val modes: List<Mode>)

    /** [types] by their common names ("HDR10", "Dolby Vision"). */
    data class Hdr(val types: List<String>, val maxLuminance: Float? = null, val wideColorGamut: Boolean? = null)

    /** Where the sound goes. */
    enum class Output { HDMI, HDMI_ARC, HDMI_EARC, SPEAKER, BLUETOOTH, HEADPHONES, USB, OTHER }

    /** A compressed format by its common name, and whether the route takes it untouched. */
    data class AudioFormat(val name: String, val supported: Boolean)

    data class Audio(
        val outputs: List<Output> = emptyList(),
        /** The most PCM channels the route takes (2, 6 or 8). */
        val maxChannels: Int? = null,
        val formats: List<AudioFormat> = emptyList(),
        /** What the player passes through as mpv's `audio-spdif` names them ("ac3", "eac3", "dts", "dts-hd", "truehd"). */
        val passthrough: List<String> = emptyList(),
    )

    /**
     * A video codec by its common name; [hardware] when a hardware decoder takes it, then its largest picture.
     * [softwareDecodes]: without hardware the player still decodes it itself (not Dolby Vision, whose picture needs the
     * chip's decoder).
     */
    data class Decoder(
        val name: String,
        val hardware: Boolean,
        val maxWidth: Int? = null,
        val maxHeight: Int? = null,
        val tunneling: Boolean = false,
        val softwareDecodes: Boolean = true,
    )
}

/** Plebz: reads a [PlebzHardwareReport] afresh; slow (it asks the codec list), so never on the main thread. */
fun interface PlebzHardwareProbe {
    fun read(): PlebzHardwareReport
}
