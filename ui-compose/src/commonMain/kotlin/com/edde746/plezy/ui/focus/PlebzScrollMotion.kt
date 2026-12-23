package com.edde746.plezy.ui.focus

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.edde746.plezy.ui.image.LocalArtworkDisplay

/**
 * Plebz: how lists and rows glide to the focus, or null for the platform's own spring. A TV on the reduced effects tier
 * (a 32-bit box) takes Plebz 2.x's [PLEBZ_BOX_SCROLL_MS] ease-out-cubic (`FocusTheme.navigationScrollDuration`): the
 * spring's long tail, drawn at the box's frame rate, made every step feel late.
 */
val LocalPlebzScrollSpec = staticCompositionLocalOf<AnimationSpec<Float>?> { null }

/** Plebz 2.x's scroll on a TV on the reduced tier. */
internal const val PLEBZ_BOX_SCROLL_MS = 150

/** Ease-out cubic, as Flutter's `Curves.easeOutCubic`. */
internal val PlebzEaseOutCubic = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)

/** The scroll [ProvidePlebzScrolling] gives a TV on the reduced tier. */
internal fun plebzBoxScrollSpec(): AnimationSpec<Float> = tween(PLEBZ_BOX_SCROLL_MS, easing = PlebzEaseOutCubic)

/**
 * [content] with [LocalPlebzScrollSpec] and the focus's bring-into-view scrolling timed by it on a [tv] on the reduced
 * effects tier; elsewhere as the platform has them.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProvidePlebzScrolling(tv: Boolean, content: @Composable () -> Unit) {
    if (!tv || !LocalArtworkDisplay.current.reduced) return content()
    val platform = LocalBringIntoViewSpec.current
    val spec = remember { plebzBoxScrollSpec() }
    val timed = remember(platform, spec) { TimedBringIntoViewSpec(platform, spec) }
    CompositionLocalProvider(LocalPlebzScrollSpec provides spec, LocalBringIntoViewSpec provides timed, content = content)
}

/** [platform]'s distances, glided with [spec]. */
internal class TimedBringIntoViewSpec(private val platform: BringIntoViewSpec, private val spec: AnimationSpec<Float>) : BringIntoViewSpec {
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override val scrollAnimationSpec: AnimationSpec<Float>
        get() = spec

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        platform.calculateScrollDistance(offset, size, containerSize)
}

/**
 * [animateScrollToItem] timed by [spec] where one is given and item [index] is laid out (a list's next row always is);
 * otherwise the list's own animated scroll, which also jumps most of a long way.
 */
suspend fun LazyListState.plebzScrollToItem(index: Int, scrollOffset: Int = 0, spec: AnimationSpec<Float>?) {
    val item = if (spec == null) null else layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (item == null || spec == null) return animateScrollToItem(index, scrollOffset)
    val distance = (item.offset + scrollOffset).toFloat()
    if (distance != 0f) animateScrollBy(distance, spec)
}
