package com.edde746.plezy.ui.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.RootScreen
import com.edde746.plezy.ui.components.PlebzLoader
import com.edde746.plezy.ui.components.appArea
import com.edde746.plezy.ui.components.beyond
import com.edde746.plezy.ui.probe.layoutProbe
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/**
 * Plebz: a title opened from outside (a launcher's tile, the screensaver) with the picture that stood behind it there:
 * the app opens on that very picture and gives way to the title's page, so nothing goes dark in between.
 */
@Stable
class PlebzArrival {
    internal var picture by mutableStateOf<ImageBitmap?>(null)
        private set
    internal var hurried by mutableStateOf(false)
        private set

    /** [picture] is what the viewer sees right now; the link it came with is already handed over. */
    fun show(picture: ImageBitmap) {
        hurried = false
        this.picture = picture
    }

    /** A key: the viewer wants to see what is there. The key itself goes nowhere. */
    internal fun onKey(down: Boolean): Boolean {
        if (picture == null) return false
        if (down) hurried = true
        return true
    }

    internal fun end(shown: ImageBitmap) {
        if (picture === shown) picture = null
    }
}

/** Plebz: [arrival]'s picture over the whole window until the app on [screen] has acted on the link, at most [LONGEST]. */
@Composable
internal fun PlebzArrivalCover(arrival: PlebzArrival, screen: RootScreen) {
    val picture = arrival.picture ?: return
    key(picture) {
        val level = remember { Animatable(1f) }
        var waiting by remember { mutableStateOf(false) }
        var overdue by remember { mutableStateOf(false) }
        val links = (screen as? RootScreen.Main)?.app?.links
        val busy = links?.busy?.collectAsState()?.value ?: false
        val leaving = overdue || screen != RootScreen.Starting && !busy
        LaunchedEffect(Unit) {
            delay(LOADER_AFTER)
            waiting = true
            delay(LONGEST - LOADER_AFTER)
            overdue = true
        }
        LaunchedEffect(leaving) {
            if (!leaving) return@LaunchedEffect
            // The page's own picture comes a moment after the page.
            delay(PAGE_SETTLES)
            level.animateTo(0f, tween(FADE_MILLIS, easing = FastOutSlowInEasing))
            arrival.end(picture)
        }
        LaunchedEffect(arrival.hurried) {
            if (arrival.hurried) arrival.end(picture)
        }
        Box(Modifier.fillMaxSize().beyond(WindowInsets.appArea).graphicsLayer { alpha = level.value }.layoutProbe("arrival", reportsFocus = false), contentAlignment = Alignment.Center) {
            Image(picture, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (waiting && !leaving) PlebzLoader(Modifier.size(56.dp))
        }
    }
}

private val LOADER_AFTER = 1200.milliseconds
private val PAGE_SETTLES = 250.milliseconds
private val LONGEST = 8.seconds
private const val FADE_MILLIS = 320
