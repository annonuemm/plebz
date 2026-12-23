package com.edde746.plezy.ui.explore

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.edde746.plezy.app.AppSession
import com.edde746.plezy.presentation.explore.PlebzFriendsPageBody
import com.edde746.plezy.presentation.explore.PlebzFriendsPageState
import com.edde746.plezy.presentation.explore.plebzFriendCards
import com.edde746.plezy.presentation.layout.CardShape
import com.edde746.plezy.presentation.navigation.Route
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.catalog.CatalogMenuHost
import com.edde746.plezy.ui.catalog.CatalogMenuState
import com.edde746.plezy.ui.catalog.catalogItemOf
import com.edde746.plezy.ui.catalog.rememberCatalogCardActions
import com.edde746.plezy.ui.components.EmptyState
import com.edde746.plezy.ui.components.ErrorState
import com.edde746.plezy.ui.components.FilterChip
import com.edde746.plezy.ui.components.LoadingState
import com.edde746.plezy.ui.components.MediaGrid
import com.edde746.plezy.ui.components.MenuChip
import com.edde746.plezy.ui.components.MenuChoice
import com.edde746.plezy.ui.components.PlezySurface
import com.edde746.plezy.ui.components.ScreenHeader
import com.edde746.plezy.ui.components.TimedToast
import com.edde746.plezy.ui.components.gridTop
import com.edde746.plezy.ui.detail.PlebzFriendAvatar
import com.edde746.plezy.ui.icons.PlebzGlyphs
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.navigation.PlebzHidePlace
import com.edde746.plezy.ui.navigation.statusBarOverlap
import com.edde746.plezy.ui.probe.layoutProbe
import com.edde746.plezy.ui.theme.LocalAppearance
import com.edde746.plezy.ui.theme.LocalPlezyColors
import com.edde746.plezy.ui.theme.LocalPlezyDimens
import dev.edde746.focus.FocusMemory
import dev.edde746.focus.RestoreFocus
import dev.edde746.focus.rememberFocus
import dev.edde746.focus.rememberFocusMemory

/**
 * Plebz: Explore's Friends page (Plebz 2.x's `FriendsActivityScreen`): everything the Plex account's friends watched
 * lately, newest first, each poster wearing who and when; one chip narrows it to a friend (a strip of names would not
 * fit a large circle of friends). A card opens its title as Explore opens one, a long press its menu. Harness names
 * `plebzFriends.*`.
 */
@Composable
fun PlebzFriendsScreen(app: AppSession, modifier: Modifier = Modifier) {
    val store = remember(app) { app.plebzFriendsPage(Route.PlebzFriends) } ?: return
    val state by store.state.collectAsState()
    val appearance = LocalAppearance.current
    val dimens = LocalPlezyDimens.current
    val actions = rememberCatalogCardActions(app)
    val menu = remember { CatalogMenuState() }
    var message by remember { mutableStateOf<String?>(null) }
    val posterPx = with(LocalDensity.current) { POSTER_WIDTH.roundToPx() }
    val memory = rememberFocusMemory()
    val touch = LocalInputModeManager.current.inputMode == InputMode.Touch
    val grid = rememberLazyGridState()

    PlebzHidePlace(true)
    CatalogMenuHost(
        menu,
        actions,
        onMessage = { message = it },
        modifier.fillMaxSize().testTag("plebz.friends").layoutProbe("plebzFriends", reportsFocus = false),
    ) {
        Column(Modifier.fillMaxSize().padding(top = statusBarOverlap)) {
            if (appearance.tv) {
                Row(
                    Modifier.padding(start = dimens.screenPadding, end = dimens.screenPadding, top = 14.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BackCapsule(T.plebzHome.friendsPage) { app.navigator.back() }
                    FriendPicker(state, store::pick, memory)
                }
            } else {
                ScreenHeader(T.plebzHome.friendsPage, onBack = { app.navigator.back() }, contentTitle = true, scrolled = { grid.canScrollBackward }) {
                    FriendPicker(state, store::pick, memory)
                }
            }
            Box(Modifier.fillMaxSize()) {
                when (val body = state.body) {
                    PlebzFriendsPageBody.Loading -> LoadingState()
                    is PlebzFriendsPageBody.Failed -> ErrorState(body.text, onRetry = store::retry)
                    PlebzFriendsPageBody.Empty -> EmptyState(T.plebzHome.friendsEmpty, icon = PlezyIcons.Explore)
                    is PlebzFriendsPageBody.Titles -> {
                        val items = remember(body) { body.titles.map { it.item.toMediaItem() } }
                        val cards = remember(body, posterPx) { plebzFriendCards(body.titles, posterPx) }
                        MediaGrid(
                            cards.size,
                            cards::getOrNull,
                            CardShape.POSTER,
                            PaddingValues(start = dimens.screenPadding, end = dimens.screenPadding, top = dimens.gridTop, bottom = dimens.sectionSpacing),
                            state = grid,
                            onClick = { card -> items.catalogItemOf(card.id)?.let(actions.open) },
                            cardModifier = { _, card -> Modifier.rememberFocus(memory, card.id).then(menu.cardModifier(card.id)) },
                            onLongClick = { card -> items.catalogItemOf(card.id)?.let { menu.open(it, card.id) } },
                        )
                        RestoreFocus(memory, ready = cards.isNotEmpty(), fallback = cards.firstOrNull()?.id?.takeIf { appearance.tv || !touch })
                    }
                }
            }
        }
        message?.let { text ->
            TimedToast(text, "plebzFriends.message", onShown = { message = null }, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
        }
    }
}

/** "Alle ⌄" or the friend picked: every friend the titles name, with their picture, by their latest watch. */
@Composable
private fun FriendPicker(state: PlebzFriendsPageState, pick: (String?) -> Unit, memory: FocusMemory) {
    if (state.friends.isEmpty()) return
    val choices = listOf(MenuChoice(T.plebzHome.friendsAll, state.friend == null, icon = PlezyIcons.Group)) +
        state.friends.map { friend -> MenuChoice(friend.name, friend.id == state.friend, leading = { PlebzFriendAvatar(friend, 22.dp) }) }
    MenuChip(
        FilterChip(name = T.plebzHome.friendsPage, text = state.friendLabel, narrowed = state.friend != null),
        choices = choices,
        onPick = { index -> pick(state.friends.getOrNull(index - 1)?.id) },
        probe = "plebzFriends.pick",
        modifier = Modifier.rememberFocus(memory, "plebzFriends:pick"),
    )
}

/** The TV page's way back, named for the page: a chevron and its title on a capsule. */
@Composable
private fun BackCapsule(title: String, onBack: () -> Unit) {
    val colors = LocalPlezyColors.current
    var focused by remember { mutableStateOf(false) }
    PlezySurface(
        onClick = onBack,
        modifier = Modifier.onFocusChanged { focused = it.isFocused }.layoutProbe("plebzFriends.back"),
        shape = CircleShape,
        color = colors.surface.copy(alpha = 0.90f),
        contentColor = colors.text,
        contentAlignment = Alignment.Center,
        grows = false,
    ) {
        val ink = LocalContentColor.current
        Row(
            Modifier
                .then(if (!focused) Modifier.border(BorderStroke(1.dp, colors.outline), CircleShape) else Modifier)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(PlebzGlyphs.ChevronLeft, contentDescription = null, Modifier.size(14.dp), tint = ink)
            Text(title, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium), color = ink, maxLines = 1)
        }
    }
}
