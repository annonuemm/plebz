package com.edde746.plezy.presentation.detail

import com.edde746.plezy.format.formatAudioDescription
import com.edde746.plezy.format.formatBitrate
import com.edde746.plezy.format.formatByteSize
import com.edde746.plezy.format.formatVideoCodec
import com.edde746.plezy.format.versionResolutionLabel
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaStream
import com.edde746.plezy.model.MediaStreamKind
import com.edde746.plezy.model.MediaVersion
import com.edde746.plezy.model.cinemaRelease

/**
 * The quality badges of [item]'s version [versionIndex] (the first when out of range): the resolution ("4K", "1080p"),
 * the dynamic range ("DV", "DV P8" or "HDR") and the audio ("TrueHD · Atmos", "E-AC3 · 5.1"). Empty without versions.
 * Plebz: a cinema release says so first ("TS", [cinemaRelease]), here and in the two below; and the range is the one
 * that plays, so with [dolbyVisionDisabled] (the playback switch) "HDR" or "HDR10+".
 */
fun mediaQualityLabels(item: MediaItem, versionIndex: Int = 0, dolbyVisionDisabled: Boolean = false): List<String> {
    val version = selectedVersion(item.mediaVersions, versionIndex) ?: return emptyList()
    return buildList {
        version.cinemaRelease?.let { add(it.label) }
        resolution(version)?.let(::add)
        dynamicRange(firstStream(version, MediaStreamKind.VIDEO), dolbyVisionDisabled)?.let(::add)
        audioLabel(selectedAudio(version))?.let(::add)
    }
}

/** The picture half of [mediaQualityLabels] with the video codec: "4K", "HEVC", "DV". */
fun mediaVideoLabels(item: MediaItem, versionIndex: Int = 0, dolbyVisionDisabled: Boolean = false): List<String> {
    val version = selectedVersion(item.mediaVersions, versionIndex) ?: return emptyList()
    val video = firstStream(version, MediaStreamKind.VIDEO)
    return buildList {
        version.cinemaRelease?.let { add(it.label) }
        resolution(version)?.let(::add)
        (video?.codec ?: version.videoCodec)?.trim()?.takeIf { it.isNotEmpty() }?.let { add(formatVideoCodec(it)) }
        dynamicRange(video, dolbyVisionDisabled)?.let(::add)
    }
}

/** The version's files' total size ("4.2 GB"); null when any part's size is unknown. */
fun mediaSizeLabel(item: MediaItem, versionIndex: Int = 0): String? =
    selectedVersion(item.mediaVersions, versionIndex)?.sizeBytes?.let(::formatByteSize)

/**
 * Plebz: the TV detail page's quality row ("1080p", "6.2 Mbps", "HDR", "EAC3 5.1"): resolution, bitrate, dynamic range
 * and audio format (no video codec, per Plebz 2.x). [audioOverride] replaces the static audio label once tracks are probed.
 */
fun plebzQualityParts(
    item: MediaItem,
    versionIndex: Int = 0,
    audioOverride: String? = null,
    dolbyVisionDisabled: Boolean = false,
): List<String> {
    val version = selectedVersion(item.mediaVersions, versionIndex)
    if (version == null) return listOfNotNull(audioOverride?.takeIf { it.isNotBlank() })
    return buildList {
        version.cinemaRelease?.let { add(it.label) }
        resolution(version)?.let(::add)
        version.bitrate?.takeIf { it > 0 }?.let { add(formatBitrate(it)) }
        dynamicRange(firstStream(version, MediaStreamKind.VIDEO), dolbyVisionDisabled)?.let(::add)
        (audioOverride?.takeIf { it.isNotBlank() } ?: audioLabel(selectedAudio(version)))?.let(::add)
    }
}

private fun selectedVersion(versions: List<MediaVersion>?, index: Int): MediaVersion? =
    versions?.getOrNull(index) ?: versions?.firstOrNull()

private fun resolution(version: MediaVersion): String? =
    versionResolutionLabel(version.videoResolution, version.width, version.height)

private fun dynamicRange(video: MediaStream?, dolbyVisionDisabled: Boolean): String? = when {
    video == null -> null
    video.playsDolbyVision(dolbyVisionDisabled) -> video.dolbyVisionProfile?.takeIf { it > 0 }?.let { "DV P$it" } ?: "DV"
    video.hdr10Plus -> "HDR10+"
    video.hdr || video.dolbyVision -> "HDR"
    else -> null
}

private fun firstStream(version: MediaVersion, kind: MediaStreamKind): MediaStream? =
    version.parts.firstNotNullOfOrNull { part -> part.streams.firstOrNull { it.kind == kind } }

/** The selected audio track, else the container's default, else the first. */
private fun selectedAudio(version: MediaVersion): MediaStream? {
    val audio = version.parts.flatMap { part -> part.streams.filter { it.kind == MediaStreamKind.AUDIO } }
    return audio.firstOrNull { it.selected } ?: audio.firstOrNull { it.isDefault } ?: audio.firstOrNull()
}

private fun audioLabel(stream: MediaStream?): String? {
    if (stream == null) return null
    val atmos = listOfNotNull(stream.codec, stream.title, stream.displayTitle).any { it.contains("atmos", ignoreCase = true) }
    return formatAudioDescription(stream.codec, stream.channels, atmos = atmos)
}
