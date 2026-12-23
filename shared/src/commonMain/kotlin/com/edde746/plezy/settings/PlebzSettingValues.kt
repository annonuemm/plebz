package com.edde746.plezy.settings

import com.edde746.plezy.model.EpisodePosterMode

/** Plebz: Continue Watching's episode picture ([AppSettings.continueWatchingPosterMode]). */
enum class ContinueWatchingPosterMode {
    /** As every other episode card ([AppSettings.episodePosterMode]). */
    SAME_AS_EVERYWHERE,
    SERIES_POSTER,
    SEASON_POSTER,
    EPISODE_THUMBNAIL,
    ;

    /** The mode the row draws with, given the app-wide one. */
    fun resolve(everywhere: EpisodePosterMode): EpisodePosterMode = when (this) {
        SAME_AS_EVERYWHERE -> everywhere
        SERIES_POSTER -> EpisodePosterMode.SERIES_POSTER
        SEASON_POSTER -> EpisodePosterMode.SEASON_POSTER
        EPISODE_THUMBNAIL -> EpisodePosterMode.EPISODE_THUMBNAIL
    }
}

/** Plebz: which servers the home screen's recommendation row draws on ([AppSettings.recommendationsSource], Plebz 2.x's). */
enum class RecommendationsSource { ALL, PLEX, JELLYFIN, EMBY }

/** Plebz: where the brand rows stand on the home screen, as one block ([AppSettings.brandRowsPosition]). New ones go at the end. */
enum class BrandRowsPosition {
    /** Right under Continue Watching, ahead of the recommendation row. */
    TOP,

    /** Under the recommendation row, ahead of the servers' own rows. */
    AFTER_RECOMMENDATIONS,

    /** After every row the servers send. */
    BOTTOM,
}

/** Plebz: what the Merkliste place shows of its list ([AppSettings.watchlistTypeFilter], Plebz 2.x's). */
enum class WatchlistTypeFilter { ALL, MOVIES, SHOWS }

/**
 * Plebz: which library copy an Explore detail page puts first and opens from its button (Plebz 2.x's
 * `BestCopyPreference`).
 */
enum class BestCopyPreference {
    /** Picture, then sound, then bitrate; episodes only on a tie. */
    BEST,

    /** For a series the copy with the most episodes, the best of those; a film ranks as with [BEST]. */
    COMPLETE,

    /** Copies up to 1080p first, the best of those; 4K only where nothing smaller exists. */
    FULL_HD,
}
