package com.edde746.plezy.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.model.FormFactor
import com.edde746.plezy.ui.adaptive.LocalWindowLayout
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.settings.ThemeMode
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.GroupHeader
import com.edde746.plezy.ui.components.GroupRow
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.components.RowGroup
import com.edde746.plezy.ui.components.ScreenHeader
import com.edde746.plezy.ui.components.groupShape
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.settings.SettingsSplit
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import com.edde746.plezy.ui.theme.PlezyColors
import dev.edde746.focus.FocusInto

/**
 * Plebz: Plebz 2.x's setup assistant ([com.edde746.plezy.presentation.onboarding.PlebzSetup]) by [route]: the welcome
 * and the look as account pages (the sign-in's shape, before the app is entered), "Fast fertig" as a settings page.
 * Harness names `setup.*`.
 */
@Composable
fun PlebzSetupRoute(app: AppSession, route: Route) {
    when (route) {
        Route.PlebzSetupWelcome -> PlebzSetupWelcome(app)
        is Route.PlebzSetupLook -> PlebzSetupLook(app, route.firstRun)
        Route.PlebzSetupExtras -> SettingsSplit(app, route) { PlebzSetupExtras(app) }
        else -> Unit
    }
}

/** The welcome: the logo, what the setup does, "Los geht's" (focused). */
@Composable
private fun PlebzSetupWelcome(app: AppSession) {
    val start = remember { FocusRequester() }
    AccountPage(T.plebzSetup.welcomeTitle, Modifier.layoutProbe("setup.welcome", reportsFocus = false), centred = true, header = { PlezyLogo(72.dp) }) {
        Text(T.plebzSetup.welcomeBody, style = MaterialTheme.typography.bodyLarge, color = PlezyColors.TextMuted, textAlign = TextAlign.Center)
        PlezyButton(
            T.plebzSetup.getStarted,
            app.plebzSetup::begin,
            Modifier.focusRequester(start).layoutProbe("setup.start"),
            style = ButtonStyle.PRIMARY,
            fill = true,
        )
    }
    FocusInto(start, key = Unit)
}

/** The look: Monochrom's four modes, applied as they are picked; "Weiter" to the sign-in, or on to "Fast fertig". */
@Composable
private fun PlebzSetupLook(app: AppSession, firstRun: Boolean) {
    val setup = app.plebzSetup
    val stored by setup.themeMode.collectAsState()
    val current = stored ?: ThemeMode.MONO_DARK
    val modes = listOf(
        ThemeMode.MONO_AUTO to T.plebzTheme.monoAuto,
        ThemeMode.MONO_LIGHT to T.plebzTheme.monoLight,
        ThemeMode.MONO_DARK to T.plebzTheme.monoDark,
        ThemeMode.MONO_OLED to T.plebzTheme.monoOled,
    )
    val first = remember { FocusRequester() }
    AccountPage(
        T.plebzSetup.lookTitle,
        Modifier.layoutProbe("setup.look", reportsFocus = false),
        onBack = { app.navigator.back() },
    ) {
        Text(T.plebzSetup.lookBody, style = MaterialTheme.typography.bodyLarge, color = PlezyColors.TextMuted)
        RowGroup(Modifier.fillMaxWidth()) {
            modes.forEachIndexed { index, (mode, label) ->
                GroupRow(
                    label,
                    onClick = { setup.pickTheme(mode) },
                    modifier = Modifier.then(if (mode == current) Modifier.focusRequester(first) else Modifier).layoutProbe("setup.look.${mode.name.lowercase()}"),
                    shape = groupShape(index, modes.size),
                    icon = if (mode == current) PlezyIcons.Check else null,
                )
            }
        }
        PlezyButton(
            T.plebzSetup.next,
            { setup.lookDone(firstRun) },
            Modifier.layoutProbe("setup.next"),
            style = ButtonStyle.PRIMARY,
            fill = true,
        )
    }
    FocusInto(first, key = Unit)
}

/**
 * "Fast fertig": the sources (IPTV, another connection), the extras (services, profiles), and "Fertig", which needs a
 * source; without one it says so. Back with a source counts as done.
 */
@Composable
private fun PlebzSetupExtras(app: AppSession) {
    val setup = app.plebzSetup
    val hasSource by setup.hasSource.collectAsState()
    val iptv by app.servers.iptvSources.sources.collectAsState()
    val tv = LocalWindowLayout.current.formFactor == FormFactor.TV
    val first = remember { FocusRequester() }
    DisposableEffect(Unit) { onDispose { setup.left() } }
    Column(Modifier.fillMaxSize().layoutProbe("setup.extras", reportsFocus = false)) {
        val scroll = rememberScrollState()
        ScreenHeader(T.plebzSetup.extrasTitle, onBack = if (tv) null else ({ app.navigator.back() }), scrolled = { scroll.canScrollBackward })
        Column(
            Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = LocalPlezyDimens.current.screenPadding, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = if (tv) 600.dp else 480.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(T.plebzSetup.extrasBody, style = MaterialTheme.typography.bodyLarge, color = PlezyColors.TextMuted)
                GroupHeader(T.plebzSetup.sourcesGroup)
                RowGroup(Modifier.fillMaxWidth()) {
                    GroupRow(
                        T.plebzSetup.iptvSources,
                        onClick = { app.navigator.navigate(Route.IptvSources) },
                        modifier = Modifier.focusRequester(first).layoutProbe("setup.iptv"),
                        shape = groupShape(0, 2),
                        subtitle = if (iptv.isEmpty()) T.plebzSetup.iptvNone else T.plebzSetup.iptvCount(n = iptv.size.toString()),
                        icon = PlezyIcons.LiveTv,
                    )
                    GroupRow(
                        T.plebzSetup.addConnection,
                        onClick = app.onboarding::addConnection,
                        modifier = Modifier.layoutProbe("setup.connection"),
                        shape = groupShape(1, 2),
                        subtitle = T.plebzSetup.addConnectionDescription,
                        icon = PlezyIcons.Link,
                    )
                }
                GroupHeader(T.plebzSetup.extrasGroup)
                RowGroup(Modifier.fillMaxWidth()) {
                    GroupRow(
                        T.plebzSetup.services,
                        onClick = { app.navigator.navigate(Route.Services) },
                        modifier = Modifier.layoutProbe("setup.services"),
                        shape = groupShape(0, 2),
                        subtitle = T.plebzSetup.servicesDescription,
                        icon = PlezyIcons.Apps,
                    )
                    GroupRow(
                        T.plebzSetup.profiles,
                        onClick = { app.navigator.navigate(Route.ProfilePicker(required = false, manage = true)) },
                        modifier = Modifier.layoutProbe("setup.profiles"),
                        shape = groupShape(1, 2),
                        subtitle = T.plebzSetup.profilesHint,
                        icon = PlezyIcons.Group,
                    )
                }
                if (!hasSource) {
                    Text(T.plebzSetup.finishNeedsSource, Modifier.layoutProbe("setup.needsSource"), style = MaterialTheme.typography.bodyMedium, color = PlezyColors.TextMuted)
                }
                PlezyButton(
                    T.plebzSetup.finish,
                    setup::finish,
                    Modifier.layoutProbe("setup.finish"),
                    style = ButtonStyle.PRIMARY,
                    enabled = hasSource,
                    fill = true,
                )
            }
        }
    }
    FocusInto(first, key = Unit)
}
