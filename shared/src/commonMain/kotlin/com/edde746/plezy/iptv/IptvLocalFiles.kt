package com.edde746.plezy.iptv

import com.edde746.plezy.log.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

/**
 * Plebz: playlists taken from a local file (Plebz 2.x's `IptvLocalFiles`). The chosen file is copied into the app's own
 * storage and the source points at the copy with a `file:` address: the original may sit on a USB stick that is pulled,
 * or in a picker's cache that is cleared, and a source must keep working either way. Changing the original means
 * choosing it again. The copy is named `<source id>__<original name>`, so the form can say which file it was.
 * Copies are sealed ([IptvFileSeal]); those of up to 2.1.1 were not and are at the next start ([sealEarlier]).
 */
class IptvLocalFiles(filesDirectory: String, private val seal: IptvFileSeal, private val dispatcher: CoroutineDispatcher = Dispatchers.Default) {
    private val directory = Path(filesDirectory, "iptv_files")

    /** Copies [text] in as [sourceId]'s playlist named [name], replacing an earlier copy; the address the source stores. */
    suspend fun importPlaylist(sourceId: String, name: String, text: String): String = withContext(dispatcher) {
        SystemFileSystem.createDirectories(directory)
        val safe = name.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "playlist.m3u" }
        val target = Path(directory, "${sourceId}__$safe")
        val temporary = Path(directory, "${sourceId}__$safe.tmp")
        seal.sink(temporary).use { it.writeString(text) }
        deleteCopies(sourceId)
        SystemFileSystem.atomicMove(temporary, target)
        "$SCHEME${target}"
    }

    /** Seals the copies that are not yet; one that fails stays as it is, readable, until the next start. */
    suspend fun sealEarlier() = withContext(dispatcher) {
        if (!SystemFileSystem.exists(directory)) return@withContext
        for (file in SystemFileSystem.list(directory)) {
            try {
                if (file.name.endsWith(".tmp")) {
                    // Left by an app that ended while it copied.
                    if (!seal.isSealed(file)) SystemFileSystem.delete(file, mustExist = false)
                    continue
                }
                if (seal.isSealed(file)) continue
                val temporary = Path(directory, "${file.name}.sealing.tmp")
                SystemFileSystem.source(file).buffered().use { plain -> seal.sink(temporary).use { plain.transferTo(it) } }
                SystemFileSystem.atomicMove(temporary, file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, e) { "a local playlist could not be sealed" }
            }
        }
    }

    /** Forgets [sourceId]'s copy, for a source that is removed. */
    suspend fun deleteFor(sourceId: String) = withContext(dispatcher) {
        try {
            if (SystemFileSystem.exists(directory)) deleteCopies(sourceId)
        } catch (e: Exception) {
            Log.d(TAG) { "local playlist of $sourceId not removed: ${e.message}" }
        }
    }

    /** Streams the copy at [url] to [chunk] (which answers whether to go on). */
    suspend fun read(url: String, chunk: (ByteArray, Int, Int) -> Boolean) = withContext(dispatcher) {
        val path = Path(url.removePrefix(SCHEME))
        // Only the app's own copies: an address naming any other file is not read.
        if (path.parent?.toString() != directory.toString()) throw IptvLoadException("the playlist file is not the app's copy")
        if (!SystemFileSystem.exists(path)) throw IptvLoadException("the playlist file is gone; choose it again")
        (if (seal.isSealed(path)) seal.source(path) else SystemFileSystem.source(path).buffered()).use { source ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = source.readAtMostTo(buffer, 0, buffer.size)
                if (read <= 0 || !chunk(buffer, 0, read)) break
            }
        }
    }

    private fun deleteCopies(sourceId: String) {
        for (entry in SystemFileSystem.list(directory)) {
            if (entry.name.startsWith("${sourceId}__") && !entry.name.endsWith(".tmp")) SystemFileSystem.delete(entry, mustExist = false)
        }
    }

    companion object {
        private const val TAG = "IptvLocalFiles"
        const val SCHEME = "file://"

        fun isLocal(url: String?): Boolean = url?.trim()?.startsWith(SCHEME) == true

        /** The name the file had when it was chosen, for a local address; null for any other. */
        fun originalName(url: String?): String? {
            if (!isLocal(url)) return null
            val name = url!!.trim().substringAfterLast('/')
            val split = name.indexOf("__")
            return if (split < 0) name else name.substring(split + 2)
        }
    }
}
