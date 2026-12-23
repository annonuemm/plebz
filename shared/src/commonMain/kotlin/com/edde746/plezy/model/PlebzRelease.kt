package com.edde746.plezy.model

/**
 * Plebz: a film's copy taken from the cinema or from a review copy rather than from a disc or a stream, as its file
 * says: the one thing about a copy that neither resolution nor bitrate gives away. [label] is the scene's own short
 * name, the same in every language.
 */
enum class PlebzCinemaRelease(val label: String) {
    /** Filmed off the screen. */
    CAM("CAM"),

    /** Telesync: filmed off the screen, the sound straight from the cinema's system. */
    TELESYNC("TS"),

    /** Telecine: scanned from the film reel. */
    TELECINE("TC"),
    SCREENER("Screener"),
    WORKPRINT("Workprint"),
    ;

    companion object {
        /** What [version] is; null for a disc, a stream, a series' episode, or where its server names no file. */
        fun of(version: MediaVersion): PlebzCinemaRelease? {
            val file = version.parts.firstNotNullOfOrNull { it.file?.takeIf(String::isNotBlank) }
            val folders = file?.split('/', '\\').orEmpty().filter { it.isNotBlank() }
            // The file first, then its own folder: a file renamed by hand often still lies in the release's folder.
            val names = listOfNotNull(
                folders.lastOrNull()?.replace(CONTAINER, ""),
                folders.getOrNull(folders.size - 2),
                version.name,
            )
            for (name in names) {
                val found = read(name) ?: continue
                return found.release
            }
            return null
        }

        /** What a name says; [release] null: a disc or a stream, so nothing further is to be asked. */
        private class Said(val release: PlebzCinemaRelease?)

        /**
         * Null where [name] says nothing. The short words ("TS", "CAM") count only behind the year, where a release
         * name keeps its facts, and only without a word for a disc or a stream: before the year they belong to the
         * title, and at the end "-TS" may be the group. An episode's title stands in that place, so episodes are out.
         */
        private fun read(name: String): Said? {
            if (EPISODE.containsMatchIn(name)) return Said(null)
            val words = name.lowercase().split(NO_WORD).filter { it.isNotEmpty() }
            words.firstNotNullOfOrNull(CLEAR::get)?.let { return Said(it) }
            val facts = words.drop(words.indexOfLast { YEAR.matches(it) }.takeIf { it > 0 }?.plus(1) ?: return null)
            if (facts.any { it in CLEAN }) return Said(null)
            return facts.firstNotNullOfOrNull(SHORT::get)?.let(::Said)
        }

        /** Words no title and no group has. */
        private val CLEAR = buildMap {
            for (word in listOf("hdcam", "camrip", "hqcam", "hdcamrip")) put(word, CAM)
            for (word in listOf("telesync", "hdts", "hqts", "tsrip", "hdtsrip", "pdvd", "predvd", "predvdrip")) put(word, TELESYNC)
            for (word in listOf("telecine", "hdtc")) put(word, TELECINE)
            for (word in listOf("dvdscr", "webscr", "bdscr", "dvdscreener")) put(word, SCREENER)
        }
        private val SHORT = mapOf("cam" to CAM, "ts" to TELESYNC, "tc" to TELECINE, "scr" to SCREENER, "screener" to SCREENER, "workprint" to WORKPRINT)
        private val CLEAN = setOf(
            "web", "webdl", "webrip", "webhd", "bluray", "bdrip", "brrip", "bdremux", "bd", "bdmv", "remux", "dvd", "dvdrip", "dvdr", "dvd5", "dvd9",
            "hdrip", "hdtv", "uhdtv", "hddvd", "vodrip", "tvrip",
        )
        private val YEAR = Regex("(19|20)\\d\\d")
        private val EPISODE = Regex("(?i)(?<![a-z0-9])(s\\d{1,3}[ ._-]?e\\d{1,4}|\\d{1,2}x\\d{2,3})(?![0-9])")
        private val NO_WORD = Regex("[^\\p{L}\\p{N}]+")

        /** The container's ending: ".ts" is one too, and says nothing about the film. */
        private val CONTAINER = Regex("(?i)\\.(mkv|mp4|m4v|avi|mov|wmv|ts|m2ts|mts|mpg|mpeg|webm|iso|strm|flv|divx|ogm)$")
    }
}

/** Plebz: what [PlebzCinemaRelease] this version is, if any. */
val MediaVersion.cinemaRelease: PlebzCinemaRelease? get() = PlebzCinemaRelease.of(this)
