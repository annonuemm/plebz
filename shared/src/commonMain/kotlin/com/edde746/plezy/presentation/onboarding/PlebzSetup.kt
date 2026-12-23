package com.edde746.plezy.presentation.onboarding

import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.presentation.navigation.PlezyNavigator
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.settings.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Plebz: Plebz 2.x's setup assistant, in two halves split by what exists when.
 *
 * 1. Before any source: [Route.PlebzSetupWelcome], then [Route.PlebzSetupLook] (first run), then the sign-in, which also
 *    offers "Nur IPTV" (a local profile without a server, see `AppSession.startIptvOnly`).
 * 2. Inside the app, once there is a profile to hang things on: [Route.PlebzSetupExtras] ("Fast fertig": more sources,
 *    services), opened by "Nur IPTV" and by running the setup again from Settings. Finishing needs a source: a server,
 *    or at least one IPTV playlist.
 *
 * A device that already has an account never sees the welcome: it shows only while the device has none and the setup
 * was never walked ([AppSettings.plebzSetupSeen]).
 */
class PlebzSetup(
    private val settings: DeviceSettingsRepository,
    private val navigator: PlezyNavigator,
    private val scope: CoroutineScope,
    /** Whether the active profile has a source: a server connection or an IPTV playlist. */
    val hasSource: StateFlow<Boolean>,
) {
    /** The theme mode stored now; null: the device's default. */
    // Lazy: an observer reads the settings again on every write, and only the look's page needs it.
    val themeMode: StateFlow<ThemeMode?> by lazy { settings.observe(AppSettings.themeMode).stateIn(scope, SharingStarted.Eagerly, null) }

    /** Welcome's "Los geht's": the look. */
    fun begin() = navigator.navigate(Route.PlebzSetupLook(firstRun = true))

    /** Picks [mode], applied at once. */
    fun pickTheme(mode: ThemeMode) {
        scope.launch { settings.set(AppSettings.themeMode, mode) }
    }

    /** The look's "Weiter": the sign-in on a first run (the setup seen), else on to "Fast fertig". */
    fun lookDone(firstRun: Boolean) {
        if (firstRun) {
            scope.launch { settings.set(AppSettings.plebzSetupSeen, true) }
            navigator.replaceStack(listOf(Route.SignIn))
        } else {
            navigator.replace(Route.PlebzSetupExtras)
        }
    }

    /** Settings' "Einrichtung erneut starten": the look, then "Fast fertig". */
    fun runAgain() {
        scope.launch { settings.set(AppSettings.plebzSetupPending, true) }
        navigator.navigate(Route.PlebzSetupLook(firstRun = false))
    }

    /** "Fertig" (only with a source): the setup is done, the page closes. */
    fun finish() {
        scope.launch { settings.set(AppSettings.plebzSetupPending, false) }
        navigator.pop(Route.PlebzSetupExtras)
    }

    /** Leaving "Fast fertig" by Back: with a source in place that counts as done, so the page doesn't come back. */
    fun left() {
        if (hasSource.value) scope.launch { settings.set(AppSettings.plebzSetupPending, false) }
    }
}
