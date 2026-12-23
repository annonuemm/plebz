package com.edde746.plezy.tmdb

import com.edde746.plezy.secrets.SecretStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Plebz: the user's own TMDB key (a v3 API key or a v4 read access token), kept in the [SecretStore] like every other
 * credential and held in memory once [load]ed, so a lookup never waits for it. Left out of the settings backup, as in
 * Plebz 2.x: a key is per person and quickly made again.
 */
class TmdbKey(private val secrets: SecretStore) {
    private val mutable = MutableStateFlow<String?>(null)

    /** The stored key, trimmed; null when none is stored. */
    val value: StateFlow<String?> = mutable.asStateFlow()

    suspend fun load() {
        mutable.value = secrets.get(SECRET_KEY)?.decodeToString()?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** Stores [key] (trimmed); empty or null removes it. */
    suspend fun set(key: String?) {
        val trimmed = key?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmed == null) secrets.delete(SECRET_KEY) else secrets.put(SECRET_KEY, trimmed.encodeToByteArray())
        mutable.value = trimmed
    }

    companion object {
        const val SECRET_KEY = "plebz.tmdb.apiKey"
    }
}
