package com.edde746.plezy.trackerprogress

import com.edde746.plezy.log.Log
import com.edde746.plezy.model.ExternalIds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * When a server's id index was last read, at all and whole, and when its newest title was added (Unix seconds, the
 * server's clock): a start within the index's lifetime asks the server nothing, a later one only for what was added since.
 */
@Serializable
data class IndexReadMarks(val readAtMs: Long, val wholeAtMs: Long, val newest: Long? = null)

/**
 * A tracker-led profile's watch state, own changes and server id indexes on disk (Plebz, port of Plebz 2.x's
 * `tracker_watch_files.dart`), so the app starts with what it knew while the tracker is asked again. One folder per
 * profile. A file that can't be read counts as missing: it is only a head start, and the next sync writes it anew.
 * Writes run one after another and land through a temporary file, so a crash leaves the old file, never half a new one.
 */
class TrackerWatchFiles(private val directory: String, private val dispatcher: CoroutineDispatcher = Dispatchers.Default) {
    private val writes = Mutex()

    suspend fun readState(): TrackerWatchState = read("state.json", TrackerWatchState.serializer()) ?: TrackerWatchState.EMPTY

    suspend fun writeState(state: TrackerWatchState) = write("state.json", TrackerWatchState.serializer(), state)

    suspend fun readPatches(): Map<String, LocalWatchPatch> = read("patches.json", PATCHES).orEmpty()

    suspend fun writePatches(patches: Map<String, LocalWatchPatch>) = write("patches.json", PATCHES, patches)

    suspend fun readIndex(serverId: String): Map<String, ExternalIds> = read("ids_${safe(serverId)}.json", INDEX).orEmpty()

    suspend fun writeIndex(serverId: String, index: Map<String, ExternalIds>) = write("ids_${safe(serverId)}.json", INDEX, index)

    suspend fun readIndexMarks(serverId: String): IndexReadMarks? = read("ids_${safe(serverId)}_read.json", IndexReadMarks.serializer())

    suspend fun writeIndexMarks(serverId: String, marks: IndexReadMarks) =
        write("ids_${safe(serverId)}_read.json", IndexReadMarks.serializer(), marks)

    /** Done once every write asked for so far is on disk. */
    suspend fun idle() = writes.withLock { }

    private suspend fun <T> read(name: String, serializer: KSerializer<T>): T? = withContext(dispatcher) {
        val file = Path(directory, name)
        try {
            if (!SystemFileSystem.exists(file)) return@withContext null
            JSON.decodeFromString(serializer, SystemFileSystem.source(file).buffered().use { it.readString() })
        } catch (e: Exception) {
            Log.w(TAG, e) { "$name unreadable, starting without it" }
            null
        }
    }

    private suspend fun <T> write(name: String, serializer: KSerializer<T>, value: T) = writes.withLock {
        withContext(dispatcher) {
            val target = Path(directory, name)
            val temporary = Path(directory, "$name.tmp")
            try {
                SystemFileSystem.createDirectories(Path(directory))
                SystemFileSystem.sink(temporary).buffered().use { it.writeString(JSON.encodeToString(serializer, value)) }
                SystemFileSystem.atomicMove(temporary, target)
            } catch (e: Exception) {
                Log.w(TAG, e) { "could not write $name" }
            }
        }
    }

    companion object {
        private const val TAG = "TrackerWatchFiles"
        private val JSON = Json { ignoreUnknownKeys = true }
        private val PATCHES = MapSerializer(String.serializer(), LocalWatchPatch.serializer())
        private val INDEX = MapSerializer(String.serializer(), ExternalIds.serializer())

        fun safe(name: String): String = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
    }
}
