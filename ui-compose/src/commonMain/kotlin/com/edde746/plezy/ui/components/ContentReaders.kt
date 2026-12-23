package com.edde746.plezy.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.edde746.plezy.ui.theme.LocalAppearance

/**
 * Whether an accessibility service that reads the screen's content is on ([readsContent]), live: it changes as
 * services come and go. True wherever the platform can't tell.
 */
@Composable
internal expect fun contentReaderOn(): Boolean

/**
 * An enabled accessibility service as [readsContent] weighs it: whether it gives spoken, braille or audible feedback
 * ([speaks]), whether it subscribes to scrolling or content changes ([followsContent]). Plebz: and whether it hears this
 * app at all, not only others it names ([hearsApp]), and may read a window's content ([mayRead]).
 */
internal class EnabledService(val speaks: Boolean, val followsContent: Boolean, val hearsApp: Boolean = true, val mayRead: Boolean = true)

/**
 * Whether the enabled accessibility services read the screen's content: accessibility is [enabled], and touch
 * exploration is on, or a service speaks or follows the content, or none is listed (one the list leaves out, as a UI
 * test's automation, which reads everything). A service that only reacts to focus, as a TV launcher's haptic feedback,
 * doesn't. Plebz: nor does one that follows other apps' content alone or may not read any (a home-button helper).
 */
internal fun readsContent(enabled: Boolean, touchExploration: Boolean, services: List<EnabledService>): Boolean =
    enabled && (touchExploration || services.isEmpty() || services.any { it.speaks || it.followsContent && it.hearsApp && it.mayRead })

/**
 * The semantics of long lists stay whatever services are on ([keepsListSemantics]): test builds provide true, as
 * their UI automation isn't among the services the platform lists.
 */
val LocalKeepsSemantics = staticCompositionLocalOf { false }

/** Whether a long list's semantics are kept. */
@Composable
internal fun keepsListSemantics(): Boolean = !LocalAppearance.current.tv || LocalKeepsSemantics.current || contentReaderOn()
