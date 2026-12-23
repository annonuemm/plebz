package com.edde746.plezy.model

import com.edde746.plezy.settings.BestCopyPreference

/**
 * Plebz: how good one library copy of a title is to watch, as far as its file says (Plebz 2.x's `LibraryCopyQuality`):
 * read off a film's own file, or off one sample episode for a series, which has no file of its own. [episodes] is the
 * series copy's episode count.
 *
 * @property resolution a class: 4320, 2160, 1080, 720, 480, 0 unknown. A class, not the height: a 4K film in scope is
 *   3840×1600, and its height alone would class it with 1080p.
 * @property dynamicRange 0 SDR or unknown, 1 HDR, 3 Dolby Vision (2 is HDR10+, which the servers' streams don't name).
 * @property audio 0 unknown, 1 stereo or less, 2 lossy surround (AC3, E-AC-3 and DTS core alike), 3 lossless or DTS-HD,
 *   4 Atmos. Classes, not codecs: ranking E-AC-3 above AC3 once put a 7 Mbit/s copy ahead of a 26 Mbit/s one.
 * @property bitrate kbit/s, 0 unknown.
 * @property cinema a [PlebzCinemaRelease]: whatever its picture measures, any other copy is better.
 */
data class PlebzCopyQuality(
    val resolution: Int,
    val dynamicRange: Int,
    val audio: Int,
    val bitrate: Int,
    val episodes: Int? = null,
    val cinema: Boolean = false,
) {
    /** Anything at all known about the file. */
    val isKnown: Boolean get() = resolution > 0 || dynamicRange > 0 || audio > 0 || bitrate > 0

    companion object {
        /**
         * [item]'s best version. With [dolbyVisionDisabled] (the playback switch) a profile 8 file plays its HDR10 base
         * layer and counts as HDR; profile 5 has no base layer and stays Dolby Vision.
         */
        fun of(item: MediaItem, episodes: Int? = null, dolbyVisionDisabled: Boolean = false): PlebzCopyQuality =
            item.mediaVersions.orEmpty()
                .map { ofVersion(it, episodes, dolbyVisionDisabled) }
                .minWithOrNull(::comparePicture)
                ?: PlebzCopyQuality(0, 0, 0, 0, episodes)

        private fun ofVersion(version: MediaVersion, episodes: Int?, dolbyVisionDisabled: Boolean): PlebzCopyQuality {
            val streams = version.parts.flatMap { it.streams }
            return PlebzCopyQuality(
                resolution = resolutionClass(version),
                dynamicRange = dynamicRangeRank(streams.firstOrNull { it.kind == MediaStreamKind.VIDEO }, dolbyVisionDisabled),
                audio = audioRank(playedAudio(streams)),
                bitrate = version.bitrate ?: 0,
                episodes = episodes,
                cinema = version.cinemaRelease != null,
            )
        }

        private fun resolutionClass(version: MediaVersion): Int {
            val height = version.resolutionHeight ?: 0
            val width = version.width ?: 0
            val byHeight = when {
                height >= 4000 -> 4320
                height >= 2000 -> 2160
                height >= 1000 -> 1080
                height >= 700 -> 720
                height > 0 -> 480
                else -> 0
            }
            val byWidth = when {
                width >= 7000 -> 4320
                width >= 3500 -> 2160
                width >= 1800 -> 1080
                width >= 1200 -> 720
                width > 0 -> 480
                else -> 0
            }
            return maxOf(byHeight, byWidth)
        }

        private fun dynamicRangeRank(video: MediaStream?, dolbyVisionDisabled: Boolean): Int = when {
            video == null -> 0
            video.dolbyVision && !(dolbyVisionDisabled && video.dolbyVisionProfile != 5) -> 3
            video.hdr || video.dolbyVision -> 1
            else -> 0
        }

        /** The sound as it plays: the selected track, else the default, else the first. */
        private fun playedAudio(streams: List<MediaStream>): MediaStream? {
            val audio = streams.filter { it.kind == MediaStreamKind.AUDIO }
            return audio.firstOrNull { it.selected } ?: audio.firstOrNull { it.isDefault } ?: audio.firstOrNull()
        }

        private fun audioRank(stream: MediaStream?): Int {
            if (stream == null) return 0
            val named = listOfNotNull(stream.codec, stream.title, stream.displayTitle).map { it.lowercase() }
            if (named.any { "atmos" in it }) return 4
            val codec = stream.codec.orEmpty().lowercase()
            if (codec == "truehd" || codec == "mlp" || codec == "flac" || codec.startsWith("pcm")) return 3
            // DTS-HD MA and DTS:X arrive as codec `dts`; only the track's name tells them from the core.
            if (codec.startsWith("dts") && named.any { "dts-hd" in it || "dts:x" in it || "dts-x" in it }) return 3
            val channels = stream.channels
            return if (channels != null && channels <= 2) 1 else 2
        }

        /** Better first: not from the cinema, resolution, dynamic range, audio, bitrate. */
        internal fun comparePicture(a: PlebzCopyQuality, b: PlebzCopyQuality): Int {
            if (a.cinema != b.cinema) return a.cinema.compareTo(b.cinema)
            for ((x, y) in listOf(a.resolution to b.resolution, a.dynamicRange to b.dynamicRange, a.audio to b.audio, a.bitrate to b.bitrate)) {
                if (x != y) return y.compareTo(x)
            }
            return 0
        }

        /**
         * Two copies' qualities, better first, by [preference]: an unmeasured copy goes last, before it a cinema release; [BestCopyPreference.COMPLETE]
         * puts the most episodes first, [BestCopyPreference.FULL_HD] the copies up to 1080p; then the picture, and the
         * episodes only on a tie.
         */
        fun compare(a: PlebzCopyQuality?, b: PlebzCopyQuality?, preference: BestCopyPreference): Int {
            val aKnown = a != null && a.isKnown
            val bKnown = b != null && b.isKnown
            if (aKnown != bKnown) return if (aKnown) -1 else 1
            if (a == null || b == null || !aKnown) return 0
            if (a.cinema != b.cinema) return a.cinema.compareTo(b.cinema)
            val byEpisodes = (b.episodes ?: 0).compareTo(a.episodes ?: 0)
            if (preference == BestCopyPreference.COMPLETE && byEpisodes != 0) return byEpisodes
            if (preference == BestCopyPreference.FULL_HD) {
                val byFit = aboveFullHd(a).compareTo(aboveFullHd(b))
                if (byFit != 0) return byFit
            }
            val byPicture = comparePicture(a, b)
            return if (byPicture != 0) byPicture else byEpisodes
        }

        private fun aboveFullHd(quality: PlebzCopyQuality): Int = if (quality.resolution > 1080) 1 else 0
    }
}
