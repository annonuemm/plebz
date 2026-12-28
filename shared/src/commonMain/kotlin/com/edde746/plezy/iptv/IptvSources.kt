package com.edde746.plezy.iptv

import com.edde746.plezy.log.Log
import com.edde746.plezy.log.LogRedaction
import com.edde746.plezy.secrets.SecretStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.random.Random

/**
 * The IPTV sources of the active profile (Plebz: per profile, as Plebz 2.x, the user's call 2026-12-20), in the user's
 * order, kept whole in the [SecretStore] (their URLs and passwords are the account's credentials). [sources] is empty
 * until [load] has read them; every change is written before it shows. [useProfile] moves to another profile's list.
 * A profile that has none of its own yet starts from the device's list of before (Plebz kept one per device).
 */
class IptvSources(private val secrets: SecretStore) {
    private val mutableSources = MutableStateFlow<List<IptvSource>>(emptyList())

    /** Plebz: a list and where it is kept: another [key] is another profile's list, not a change of this one. */
    internal data class Listed(val key: String, val sources: List<IptvSource>)

    private val mutableListed = MutableStateFlow(Listed(KEY, emptyList()))
    internal val listed: StateFlow<Listed> = mutableListed.asStateFlow()
    private val writes = Mutex()
    private var loaded = false
    private var profileId: String? = null

    /** Where the active profile's list is kept: its own key, or the device's while no profile is active. */
    private val key: String get() = profileId?.let { keyOf(it) } ?: KEY

    /**
     * Plebz: shows [id]'s sources from now on (null: no profile); read at once when the list was read before. A
     * profile's first read takes the device's list of before as its start.
     */
    suspend fun useProfile(id: String?) {
        val next = id?.trim()?.takeIf { it.isNotEmpty() }
        val reload = writes.withLock {
            if (next == profileId) return
            profileId = next
            val wasLoaded = loaded
            loaded = false
            wasLoaded
        }
        if (reload) load()
    }

    val sources: StateFlow<List<IptvSource>> = mutableSources.asStateFlow()

    /** Reads the stored sources once; an unreadable store is logged and read as none. */
    suspend fun load() {
        writes.withLock {
            if (loaded) return
            show(read(key))
            loaded = true
            redact(mutableSources.value)
        }
    }

    private fun show(list: List<IptvSource>) {
        mutableSources.value = list
        mutableListed.value = Listed(key, list)
    }

    /** Adds [source], or replaces the stored one with its id in place. */
    suspend fun save(source: IptvSource) = change { list ->
        if (list.any { it.id == source.id }) list.map { if (it.id == source.id) source else it } else list + source
    }

    suspend fun remove(id: String) = change { list -> list.filterNot { it.id == id } }

    /**
     * Plebz: adds those of [incoming] this device hasn't got yet ([Plebz2IptvImport.newSources]: not the same id, not
     * the same account), after the stored ones; the ones added.
     */
    suspend fun addNew(incoming: List<IptvSource>): List<IptvSource> {
        var added = emptyList<IptvSource>()
        change { list ->
            added = Plebz2IptvImport.newSources(list, incoming)
            list + added
        }
        return added
    }

    /** Plebz: [profileId]'s sources as stored (the full backup carries every profile's), the device's list of before for a profile without its own. */
    suspend fun storedFor(profileId: String): List<IptvSource> = writes.withLock { read(keyOf(profileId)) }

    /** Plebz: adds those of [incoming] [profileId] hasn't got yet (a restored backup), shown at once when it is the active profile. */
    suspend fun addNewFor(profileId: String, incoming: List<IptvSource>): List<IptvSource> {
        if (profileId == this.profileId) return addNew(incoming)
        return writes.withLock {
            val key = keyOf(profileId)
            val list = read(key)
            val added = Plebz2IptvImport.newSources(list, incoming)
            if (added.isNotEmpty()) secrets.put(key, encode(list + added))
            redact(added)
            added
        }
    }

    private suspend fun read(key: String): List<IptvSource> = try {
        val stored = secrets.get(key) ?: secrets.get(KEY).takeIf { key != KEY }
        stored?.decodeToString()?.let { JSON.decodeFromString(LIST, it) } ?: emptyList()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, e) { "IPTV sources could not be read" }
        emptyList()
    }

    private suspend fun change(edit: (List<IptvSource>) -> List<IptvSource>) {
        load()
        writes.withLock {
            val next = edit(mutableSources.value)
            secrets.put(key, encode(next))
            show(next)
            redact(next)
        }
    }

    /**
     * Plebz: the sources' addresses, user names and passwords are kept out of the logs (as Plebz 2.x): a provider's
     * host and an Xtream login can stand in an error's text even where URLs are cut to their origin.
     */
    private fun redact(sources: List<IptvSource>) {
        for (source in sources) {
            LogRedaction.registerServerUrl(source.playlistUrl)
            LogRedaction.registerServerUrl(source.baseUrl)
            source.epgUrls.forEach(LogRedaction::registerServerUrl)
            LogRedaction.registerCustomValue(source.username)
            LogRedaction.registerCustomValue(source.password)
        }
    }

    companion object {
        private const val TAG = "IptvSources"
        internal const val KEY = "plebz.iptv.sources"

        /** Where [profileId]'s list is kept in the secret store. */
        internal fun keyOf(profileId: String): String = "$KEY.profile.$profileId"

        /** [sources] as the secret store keeps them. */
        internal fun encode(sources: List<IptvSource>): ByteArray = JSON.encodeToString(LIST, sources).encodeToByteArray()

        private val LIST = ListSerializer(IptvSource.serializer())
        private val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        /** A new source's id: 12 hex digits, unique enough for one device's handful of sources. */
        fun newId(random: Random = Random.Default): String = (1..12).joinToString("") { random.nextInt(16).toString(16) }
    }
}
