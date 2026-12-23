package com.edde746.plezy.downloads

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.log.Log
import com.edde746.plezy.model.ServerId
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Plebz: which servers let the signed-in account download media, ported from Plebz 2.x's DownloadPermissionService.
 *
 * The app fetches a download from the same address playback uses, which serves the file either way: Plex and Jellyfin
 * enforce "Allow Downloads" in their own clients, so a client that never asks never notices. This is the asking.
 *
 * A silent server is neither a refusal nor a permission: only an explicit answer changes anything. A failed probe, an
 * older server or a backend without the notion leave downloads as they were.
 */
class DownloadPermissions(private val clock: Clock = Clock.System) {
    private val mutableBlocked = MutableStateFlow<Set<String>>(emptySet())
    private val confirmedAt = HashMap<String, Instant>()

    /** The servers that said no (their [ServerId.value]s); empty while none has. */
    val blocked: StateFlow<Set<String>> = mutableBlocked.asStateFlow()

    /** Whether media may be downloaded from [serverId]. */
    fun allows(serverId: String): Boolean = serverId !in mutableBlocked.value

    /** Whether an item on [serverId] may be downloaded; an item without a server (a file read offline) always may. */
    fun allowsItem(serverId: String?): Boolean = serverId == null || allows(ServerId.tryParse(serverId)?.value ?: serverId)

    /** Asks [client] and keeps the answer. */
    suspend fun refreshFor(client: MediaBackend) {
        val allowed = try {
            client.fetchDownloadsAllowed()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, e) { "Download permission probe failed for ${client.serverId.value}" }
            return
        }
        apply(client.serverId.value, allowed)
    }

    /**
     * Whether [client]'s server permits downloads now, for the moment one is about to start: the answer on hand dates
     * from the last connect, and an admin can withdraw downloads while the app stays open. Asks at most every
     * [CONFIRMED_FOR].
     */
    suspend fun confirm(client: MediaBackend): Boolean {
        val id = client.serverId.value
        val now = clock.now()
        val asked = confirmedAt[id]
        if (asked == null || now - asked >= CONFIRMED_FOR) {
            confirmedAt[id] = now
            refreshFor(client)
        }
        return allows(id)
    }

    /** Asks every server in [clients] and forgets a server no longer among them (a reconnect may permit it again). */
    suspend fun refreshAll(clients: Collection<MediaBackend>) {
        val present = clients.mapTo(HashSet()) { it.serverId.value }
        mutableBlocked.update { blocked -> blocked.filterTo(HashSet()) { it in present } }
        coroutineScope { clients.map { async { refreshFor(it) } }.awaitAll() }
    }

    internal fun apply(serverId: String, allowed: Boolean?) {
        if (allowed == null) return
        mutableBlocked.update { if (allowed) it - serverId else it + serverId }
        Log.i(TAG) { "Downloads ${if (allowed) "permitted" else "blocked"} on server $serverId" }
    }

    companion object {
        /** How long an answer from [confirm] holds: a Retry all asks once. */
        val CONFIRMED_FOR = 30.seconds
        private const val TAG = "DownloadPermissions"
    }
}

/** Thrown when a server does not let this account download ([DownloadPermissions]). */
class DownloadsNotPermittedException : IllegalStateException("The server does not permit downloads")
