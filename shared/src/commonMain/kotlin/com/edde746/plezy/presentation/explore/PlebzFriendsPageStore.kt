package com.edde746.plezy.presentation.explore

import com.edde746.plezy.backend.localizedLoadErrorMessage
import com.edde746.plezy.catalog.CatalogItem
import com.edde746.plezy.log.Log
import com.edde746.plezy.plex.tv.PlexFriend
import com.edde746.plezy.presentation.browse.MediaCardUi
import com.edde746.plezy.presentation.browse.PlebzFriendBadge
import com.edde746.plezy.presentation.home.PlebzFriendTitle
import com.edde746.plezy.presentation.home.PlebzFriendWatch
import com.edde746.plezy.presentation.home.PlebzFriendsFeed
import com.edde746.plezy.strings.T
import com.edde746.plezy.servers.childScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Instant

/** Plebz: a title on the Friends page with the watch its poster names (the friend picked, else the latest). */
data class PlebzFriendsPageTitle(val item: CatalogItem, val watch: PlebzFriendWatch)

/** Plebz: what the Friends page shows in place of its grid. */
sealed interface PlebzFriendsPageBody {
    data object Loading : PlebzFriendsPageBody

    data class Failed(val text: String) : PlebzFriendsPageBody

    /** Nothing to show: no friends, or nothing they shared (or none of it by the friend picked). */
    data object Empty : PlebzFriendsPageBody

    data class Titles(val titles: List<PlebzFriendsPageTitle>) : PlebzFriendsPageBody
}

/**
 * Plebz: the Friends page under Explore (Plebz 2.x's `FriendsActivityScreen`): what the Plex account's friends watched
 * lately, newest first, narrowed to one [friend] where picked. [friends] are the ones the titles name, by their latest
 * watch.
 */
data class PlebzFriendsPageState(
    val body: PlebzFriendsPageBody = PlebzFriendsPageBody.Loading,
    val friends: List<PlexFriend> = emptyList(),
    val friend: String? = null,
) {
    /** The picker's word: the friend picked, else "Alle". */
    val friendLabel: String get() = friends.firstOrNull { it.id == friend }?.name ?: T.plebzHome.friendsAll
}

/**
 * Plebz: the Friends page's store. Reads [feed]'s titles once it is there (again on [retry]); a [pick] narrows them
 * without reading again. [release] when the page goes.
 */
class PlebzFriendsPageStore(
    private val feed: Flow<PlebzFriendsFeed?>,
    parentScope: CoroutineScope,
) {
    private val scope = parentScope.childScope()
    private val mutableState = MutableStateFlow(PlebzFriendsPageState())
    val state: StateFlow<PlebzFriendsPageState> = mutableState.asStateFlow()
    private var titles: List<PlebzFriendTitle>? = null
    private var loadJob: Job? = null

    init {
        load()
    }

    /** Narrows the page to the friend [friendId]; null for everyone. */
    fun pick(friendId: String?) {
        mutableState.update { it.copy(friend = friendId) }
        publish()
    }

    fun retry() {
        if (loadJob?.isActive == true) return
        load()
    }

    fun release() = scope.cancel()

    private fun load() {
        mutableState.update { it.copy(body = PlebzFriendsPageBody.Loading) }
        loadJob = scope.launch {
            val feed = feed.first { it != null }!!
            titles = try {
                feed.titles()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, e) { "Friends page could not be read" }
                mutableState.update { it.copy(body = PlebzFriendsPageBody.Failed(localizedLoadErrorMessage(e, T.plebzHome.friendsPage))) }
                return@launch
            }
            publish()
        }
    }

    private fun publish() {
        val titles = titles ?: return
        val friends = titles.flatMap { title -> title.watches }.sortedByDescending { it.at }.map { it.friend }.distinctBy { it.id }
        val picked = mutableState.value.friend?.takeIf { id -> friends.any { it.id == id } }
        val shown = titles.mapNotNull { title ->
            val watch = if (picked == null) title.latest else title.watches.firstOrNull { it.friend.id == picked } ?: return@mapNotNull null
            PlebzFriendsPageTitle(title.item, watch)
        }
        mutableState.update {
            it.copy(
                body = if (shown.isEmpty()) PlebzFriendsPageBody.Empty else PlebzFriendsPageBody.Titles(shown),
                friends = friends,
                friend = picked,
            )
        }
    }

    companion object {
        private const val TAG = "Friends"
    }
}

/** Plebz: [titles] as poster cards wearing who watched them and when ([PlebzFriendBadge]). */
fun plebzFriendCards(titles: List<PlebzFriendsPageTitle>, posterPx: Int, now: Instant = Clock.System.now()): List<MediaCardUi> = titles.mapNotNull { title ->
    title.item.toMediaItem().toCatalogCard(now, posterPx, 0)?.copy(
        plebzFriend = PlebzFriendBadge(title.watch.friend, "${title.watch.friend.name} · ${PlebzFriendsFeed.whenLabel(title.watch.at, now)}"),
    )
}
