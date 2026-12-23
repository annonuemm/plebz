package com.edde746.plezy.servers

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.model.ServerId
import kotlinx.coroutines.flow.StateFlow

/**
 * Plebz: Live TV sources beside the servers (IPTV playlists). Their [entries] join [MultiServerState.liveTvServers]
 * after the servers' own, and [client] answers for their ids where no server does, so Live TV's screens and player take
 * them as they take a server's.
 */
interface ExtraLiveTvSources {
    val entries: StateFlow<List<LiveTvServerEntry>>

    fun client(serverId: ServerId): MediaBackend?
}
