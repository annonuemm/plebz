package com.edde746.plezy.presentation.settings

import com.edde746.plezy.app.PlebzFork
import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.strings.T
import com.edde746.plezy.updates.PlebzCheckResult
import com.edde746.plezy.updates.PlebzSelfUpdate
import com.edde746.plezy.updates.PlebzUpdateOffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Settings → About: "Version {version}" and the description above the groups ([SettingsPageUiState.header]:
 * the version line, then the description, then where the secrets lie unencrypted when [unprotectedSecrets] names a
 * file), then Open Source Licenses and the privacy policy. The policy's row shows its address too, for a device with no
 * browser to open it in (a TV).
 */
internal class AboutPage(
    settings: DeviceSettingsRepository,
    private val version: String,
    private val unprotectedSecrets: String?,
    parentScope: CoroutineScope,
    // Plebz: Plezy's privacy page is not this app's.
    private val privacyLink: Boolean = true,
    // Plebz: "Was ist neu", and Plebz's own updates where this install updates itself (Plebz 2.x's "Über und Updates").
    private val whatsNew: Boolean = false,
    private val plebzUpdates: PlebzSelfUpdate? = null,
) : RowPageStore(settings, parentScope, { T.about.title }) {
    private var checking = false

    init {
        start(if (plebzUpdates != null) listOf(AppSettings.autoCheckUpdatesOnStartup, AppSettings.plebzUpdateOffer) else emptyList())
    }

    override fun header(): String = listOfNotNull(
        T.about.versionLabel(version),
        // Plebz: which Plezy it stands on, as Plebz 2.x's About says.
        T.about.basedOnUpstream(version = PlebzFork.UPSTREAM_VERSION),
        T.about.appDescription,
        unprotectedSecrets?.let { T.about.secretsInFile(it) },
        // Plebz: TMDB's terms ask every app that shows its data for this sentence (Plebz 2.x's About shows it too).
        TMDB_NOTICE,
    ).joinToString("\n")

    override fun build(rows: Rows): List<SettingsGroup> = listOfNotNull(
        SettingsGroup("plebz_updates", null, plebzUpdateRows(rows)),
        SettingsGroup(
            "licenses",
            null,
            listOfNotNull(
                rows.page(LICENSES, T.about.openSourceLicenses, T.about.viewLicensesDescription, SettingIcon.ARTICLE, SettingsPageId.LICENSES),
                if (!privacyLink) {
                    null
                } else {
                    rows.link(PRIVACY_POLICY, T.about.privacyPolicy, PRIVACY_POLICY_URL.removePrefix("https://"), SettingIcon.LOCK, LinkTrailing.EXTERNAL) {
                        emit(SettingsEvent.OpenUrl(PRIVACY_POLICY_URL))
                    }
                },
            ),
        ),
    )

    /**
     * Plebz 2.x's update rows: "Was ist neu" wherever it ships, then, where this install updates itself, the check by
     * hand, the start-up check and, only while that is on, "Updates anbieten".
     */
    private fun plebzUpdateRows(rows: Rows): List<SettingRow> {
        val updates = plebzUpdates
        return listOfNotNull(
            if (whatsNew) rows.link(WHATS_NEW, T.plebzUpdates.whatsNew, null, SettingIcon.ARTICLE) { emit(SettingsEvent.PlebzWhatsNew) } else null,
            // Plebz 2.x keeps "Einrichtung erneut starten" here, under the updates.
            rows.link(SETUP_AGAIN, T.plebzSetup.setupAgain, T.plebzSetup.setupAgainDescription, SettingIcon.TUNE) { emit(SettingsEvent.PlebzSetupAgain) },
            updates?.let { rows.link(CHECK_FOR_UPDATES, T.plebzUpdates.checkForUpdates, null, SettingIcon.SYSTEM_UPDATE, busy = checking) { check(it) } },
            updates?.let {
                rows.toggle(
                    CHECK_ON_STARTUP, AppSettings.autoCheckUpdatesOnStartup, T.plebzUpdates.checkOnStartup,
                    T.plebzUpdates.checkOnStartupDescription, SettingIcon.REFRESH,
                )
            },
            if (updates != null && value(AppSettings.autoCheckUpdatesOnStartup)) {
                rows.choice(
                    UPDATE_OFFER, AppSettings.plebzUpdateOffer, T.plebzUpdates.updateOffer,
                    choices(PlebzUpdateOffer.entries, ::offerLabel), SettingIcon.SCHEDULE,
                    caption = T.plebzUpdates.updateOfferDescription,
                )
            } else {
                null
            },
        )
    }

    /** The check by hand: always shows what it found, and says "up to date" and failures too. */
    private fun check(updates: PlebzSelfUpdate) {
        if (checking) return
        checking = true
        publish()
        scope.launch {
            val result = try {
                updates.checkNow()
            } finally {
                checking = false
                publish()
            }
            when (result) {
                PlebzCheckResult.UpToDate -> message(T.plebzUpdates.upToDate)
                PlebzCheckResult.Failed -> message(T.plebzUpdates.checkFailed, error = true)
                PlebzCheckResult.NoDownload -> message(T.plebzUpdates.noMatchingDownload, error = true)
                is PlebzCheckResult.Found -> emit(SettingsEvent.PlebzUpdateFound(result.update))
            }
        }
    }

    companion object {
        const val WHATS_NEW = "plebz_whats_new"
        const val SETUP_AGAIN = "plebz_setup_again"
        const val CHECK_FOR_UPDATES = "plebz_check_for_updates"
        const val CHECK_ON_STARTUP = "plebz_check_on_startup"
        const val UPDATE_OFFER = "plebz_update_offer"

        /** "Updates anbieten"'s label for [offer]. */
        fun offerLabel(offer: PlebzUpdateOffer): String = when (offer) {
            PlebzUpdateOffer.WHEN_AVAILABLE -> T.plebzUpdates.updateOfferWhenAvailable
            PlebzUpdateOffer.WEEKLY -> T.plebzUpdates.updateOfferWeekly
            PlebzUpdateOffer.BIWEEKLY -> T.plebzUpdates.updateOfferBiweekly
            PlebzUpdateOffer.MONTHLY -> T.plebzUpdates.updateOfferMonthly
        }

        const val LICENSES = "licenses"
        const val PRIVACY_POLICY = "privacy_policy"
        const val PRIVACY_POLICY_URL = "https://plezy.app/privacy"

        /** TMDB's required attribution, in its own words (Plebz 2.x's `tmdbAttributionNotice`). */
        const val TMDB_NOTICE = "This product uses the TMDB API but is not endorsed or certified by TMDB."
    }
}
