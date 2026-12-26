package com.edde746.plezy.trackers

import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.settings.AppSettings
import dev.edde746.trackers.TrackerService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Plebz: who still has to be told to connect Simkl again, since Plebz signs in with its own registration
 * ([TrackerAccounts.legacy]): each profile with such a connection once, whatever it answers. The settings keep offering
 * the reconnect.
 */
class PlebzSimklReconnect internal constructor(private val accounts: TrackerAccounts, private val settings: DeviceSettingsRepository) {
    /** [profile] (an id; null while it shouldn't be asked) while it has to be told, else null. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun due(profile: Flow<String?>): Flow<String?> =
        combine(profile, settings.observe(AppSettings.plebzSimklReconnectTold)) { id, told -> id?.takeIf { it !in told } }
            .distinctUntilChanged()
            .flatMapLatest { id ->
                if (id == null) flowOf(null) else accounts.legacy(id).map { legacy -> id.takeIf { TrackerService.SIMKL in legacy } }
            }
            .distinctUntilChanged()

    /** [profileId] answered: it isn't told again on this device. */
    suspend fun told(profileId: String) {
        settings.update(AppSettings.plebzSimklReconnectTold) { (it + profileId).distinct() }
    }
}
