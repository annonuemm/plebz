package com.edde746.plezy.presentation.settings

import com.edde746.plezy.settings.ThemeMode
import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.settings.ContinueWatchingPosterMode
import com.edde746.plezy.settings.BestCopyPreference
import com.edde746.plezy.settings.BrandRowsPosition
import com.edde746.plezy.settings.RecommendationsSource
import com.edde746.plezy.presentation.home.PlebzBrandLayout
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Plebz: the rows of Plebz 2.x's own settings, which Plezy's pages don't have; the topics' pages place them
 * ([PlebzTopicLayouts]). One group, each row shown where it does something.
 */
internal class PlebzRowsPage(
    settings: DeviceSettingsRepository,
    private val facts: StateFlow<SettingsFacts>,
    parentScope: CoroutineScope,
    private val hasSeerr: StateFlow<Boolean> = MutableStateFlow(false),
    private val resetRecommendations: suspend () -> Unit = {},
) : RowPageStore(settings, parentScope, { "" }) {
    init {
        follow(facts) {}
        follow(hasSeerr) {}
        start(listOf(AppSettings.continueWatchingPosterMode, AppSettings.backToRowStart, AppSettings.ultraBlur, AppSettings.showLiveNowRow, AppSettings.themeMode, AppSettings.darkGround,
            AppSettings.showRecommendationsRow, AppSettings.recommendationsSource, AppSettings.showFriendsActivity, AppSettings.showFriendsPage,
            AppSettings.showSeasonRow, AppSettings.showPlexCuratedRows, AppSettings.showBrandRows, AppSettings.brandRowsLayout, AppSettings.brandRowsPosition, AppSettings.mirrorWatchedAcrossServers,
            AppSettings.bestCopyPreference, AppSettings.seerrCardEpisodeFacts))
    }

    override fun build(rows: Rows): List<SettingsGroup> {
        val tv = facts.value.tv
        return listOf(
            SettingsGroup(
                "plebz",
                null,
                listOfNotNull(
                    rows.choice(
                        CONTINUE_WATCHING_POSTER_MODE, AppSettings.continueWatchingPosterMode, T.plebzSettings.continueWatchingPosterMode,
                        choices(ContinueWatchingPosterMode.entries, ::continueWatchingPosterLabel), SettingIcon.IMAGE_ASPECT,
                    ),
                    rows.toggle(
                        LIVE_NOW_ROW, AppSettings.showLiveNowRow, T.plebzSettings.showLiveNowRow,
                        T.plebzSettings.showLiveNowRowDescription, SettingIcon.LIVE_TV,
                    ),
                    rows.toggle(
                        RECOMMENDATIONS_ROW, AppSettings.showRecommendationsRow, T.plebzSettings.showRecommendationsRow,
                        T.plebzSettings.showRecommendationsRowDescription, SettingIcon.EXPLORE,
                    ),
                    // Only asked while the row is on: a detail of a thing otherwise not there.
                    if (value(AppSettings.showRecommendationsRow)) {
                        rows.choice(
                            RECOMMENDATIONS_SOURCE, AppSettings.recommendationsSource, T.plebzSettings.recommendationsSource,
                            choices(RecommendationsSource.entries, ::sourceLabel), SettingIcon.DNS,
                        )
                    } else {
                        null
                    },
                    // Plebz 2.x's: forgets the menu's "Mehr davon" and "Weniger davon", asked first.
                    if (value(AppSettings.showRecommendationsRow)) {
                        rows.link(
                            RESET_RECOMMENDATIONS, T.plebzHome.resetRecommendations, T.plebzHome.resetRecommendationsDescription,
                            SettingIcon.RESTORE, LinkTrailing.NONE,
                        ) {
                            confirmFirst(
                                RESET_RECOMMENDATIONS, T.plebzHome.resetRecommendations, T.plebzHome.resetRecommendationsDescription,
                                T.plebzHome.resetRecommendationsConfirm, destructive = true,
                            ) {
                                scope.launch {
                                    if (guarded("resetting the recommendations") { resetRecommendations() }) message(T.plebzHome.resetRecommendationsDone)
                                }
                            }
                        }
                    } else {
                        null
                    },
                    rows.toggle(
                        FRIENDS_ROW, AppSettings.showFriendsActivity, T.plebzSettings.showFriendsActivity,
                        T.plebzSettings.showFriendsActivityDescription, SettingIcon.GROUP,
                    ),
                    // The Friends page under Explore, for whoever wants the row without the page.
                    if (value(AppSettings.showFriendsActivity)) {
                        rows.toggle(
                            FRIENDS_PAGE, AppSettings.showFriendsPage, T.plebzSettings.showFriendsPage,
                            T.plebzSettings.showFriendsPageDescription, SettingIcon.EXPLORE,
                        )
                    } else {
                        null
                    },
                    rows.choice(
                        BEST_COPY, AppSettings.bestCopyPreference, T.plebzSettings.bestCopy,
                        choices(BestCopyPreference.entries, ::bestCopyLabel, ::bestCopySubtitle), SettingIcon.HD,
                        caption = T.plebzSettings.bestCopyDescription,
                    ),
                    rows.toggle(
                        MIRROR_WATCHED, AppSettings.mirrorWatchedAcrossServers, T.plebzSettings.mirrorWatched,
                        T.plebzSettings.mirrorWatchedDescription, SettingIcon.SYNC,
                    ),
                    rows.toggle(
                        SEASON_ROW, AppSettings.showSeasonRow, T.plebzSettings.showSeasonRow,
                        T.plebzSettings.showSeasonRowDescription, SettingIcon.SCHEDULE,
                    ),
                    rows.toggle(
                        PLEX_CURATED, AppSettings.showPlexCuratedRows, T.plebzSettings.showPlexCuratedRows,
                        T.plebzSettings.showPlexCuratedRowsDescription, SettingIcon.PLAYLIST_PLAY,
                    ),
                    // Nothing to fill in without Seerr.
                    if (hasSeerr.value) {
                        rows.toggle(
                            SEERR_EPISODE_FACTS, AppSettings.seerrCardEpisodeFacts, T.plebzSettings.seerrCardEpisodeFacts,
                            T.plebzSettings.seerrCardEpisodeFactsDescription, SettingIcon.NUMBERS,
                        )
                    } else {
                        null
                    },
                    rows.toggle(BRAND_ROWS, AppSettings.showBrandRows, T.plebzSettings.showBrandRows, T.plebzSettings.showBrandRowsDescription, SettingIcon.LAYERS),
                    if (value(AppSettings.showBrandRows)) brandPick(rows) else null,
                    if (value(AppSettings.showBrandRows)) {
                        rows.choice(
                            BRAND_ROWS_POSITION, AppSettings.brandRowsPosition, T.plebzSettings.brandRowsPosition,
                            choices(BrandRowsPosition.entries, ::positionLabel), SettingIcon.POSITION,
                        )
                    } else {
                        null
                    },
                    if (tv) {
                        rows.toggle(
                            BACK_TO_ROW_START, AppSettings.backToRowStart, T.plebzSettings.backToRowStart,
                            T.plebzSettings.backToRowStartDescription, SettingIcon.TEXT_SELECT_START,
                        )
                    } else {
                        null
                    },
                    // Plebz: the poster colours wash only a dark ground; under Monochrom's Hell (without its dark
                    // ground) the switch would do nothing.
                    if (tv && (value(AppSettings.themeMode) != ThemeMode.MONO_LIGHT || value(AppSettings.darkGround))) {
                        rows.toggle(ULTRA_BLUR, AppSettings.ultraBlur, T.plebzSettings.ultraBlur, T.plebzSettings.ultraBlurDescription, SettingIcon.BLUR)
                    } else {
                        null
                    },
                ),
            ),
        )
    }

    /** Plebz: which streaming services get a row; the order stays as stored, the last one on show cannot go. */
    private fun brandPick(rows: Rows): SettingRow {
        val layout = PlebzBrandLayout.decode(value(AppSettings.brandRowsLayout))
        val options = layout.order.map { SettingCheckOption(it.shortcut, it.displayName, checked = !layout.isHidden(it)) }
        return rows.checklist(BRAND_ROWS_PICK, T.plebzSettings.brandRowsPick, layout.visible.joinToString(", ") { it.displayName }, null, options, SettingIcon.CHECK_CIRCLE) { checked ->
            if (checked.isEmpty()) return@checklist
            write(AppSettings.brandRowsLayout, layout.copy(hidden = layout.order.filter { it.shortcut !in checked }.toSet()).encode())
        }
    }

    companion object {
        const val RECOMMENDATIONS_ROW = "show_recommendations_row"
        const val RECOMMENDATIONS_SOURCE = "recommendations_source"
        const val RESET_RECOMMENDATIONS = "reset_recommendations"
        const val FRIENDS_ROW = "show_friends_activity"
        const val FRIENDS_PAGE = "show_friends_page"
        const val BRAND_ROWS = "show_brand_rows"
        const val SEASON_ROW = "show_season_row"
        const val PLEX_CURATED = "show_plex_curated_rows"
        const val SEERR_EPISODE_FACTS = "seerr_card_episode_facts"
        const val MIRROR_WATCHED = "mirror_watched_across_servers"
        const val BEST_COPY = "best_copy_preference"

        private fun bestCopyLabel(preference: BestCopyPreference): String = when (preference) {
            BestCopyPreference.BEST -> T.plebzSettings.bestCopyBest
            BestCopyPreference.COMPLETE -> T.plebzSettings.bestCopyComplete
            BestCopyPreference.FULL_HD -> T.plebzSettings.bestCopyFullHd
        }

        private fun bestCopySubtitle(preference: BestCopyPreference): String = when (preference) {
            BestCopyPreference.BEST -> T.plebzSettings.bestCopyBestDescription
            BestCopyPreference.COMPLETE -> T.plebzSettings.bestCopyCompleteDescription
            BestCopyPreference.FULL_HD -> T.plebzSettings.bestCopyFullHdDescription
        }
        const val BRAND_ROWS_PICK = "brand_rows_pick"
        const val BRAND_ROWS_POSITION = "brand_rows_position"

        private fun sourceLabel(source: RecommendationsSource) = when (source) {
            RecommendationsSource.ALL -> T.plebzSettings.recommendationsSourceAll
            RecommendationsSource.PLEX -> T.plebzSettings.recommendationsSourcePlex
            RecommendationsSource.JELLYFIN -> T.plebzSettings.recommendationsSourceJellyfin
            RecommendationsSource.EMBY -> T.plebzSettings.recommendationsSourceEmby
        }

        private fun positionLabel(position: BrandRowsPosition) = when (position) {
            BrandRowsPosition.TOP -> T.plebzSettings.brandRowsPositionTop
            BrandRowsPosition.AFTER_RECOMMENDATIONS -> T.plebzSettings.brandRowsPositionAfterRecommendations
            BrandRowsPosition.BOTTOM -> T.plebzSettings.brandRowsPositionBottom
        }

        const val CONTINUE_WATCHING_POSTER_MODE = "continue_watching_poster_mode"
        const val BACK_TO_ROW_START = "back_to_row_start"
        const val ULTRA_BLUR = "ultra_blur"
        const val LIVE_NOW_ROW = "show_live_now_row"

        private fun continueWatchingPosterLabel(mode: ContinueWatchingPosterMode) = when (mode) {
            ContinueWatchingPosterMode.SAME_AS_EVERYWHERE -> T.plebzSettings.continueWatchingPosterSameAsEverywhere
            ContinueWatchingPosterMode.SERIES_POSTER -> T.settings.seriesPoster
            ContinueWatchingPosterMode.SEASON_POSTER -> T.settings.seasonPoster
            ContinueWatchingPosterMode.EPISODE_THUMBNAIL -> T.settings.episodeThumbnail
        }
    }
}
