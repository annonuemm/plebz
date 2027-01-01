package com.edde746.plezy.image

import com.edde746.plezy.log.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString

/**
 * Plebz: one small text file [name] in the app's own [directory], for what may as well be lost: one that cannot be read is
 * null, one that cannot be written is logged. Written beside and moved into place, so it is never half there.
 */
class PlebzTextFile(private val directory: String, private val name: String, private val dispatcher: CoroutineDispatcher = Dispatchers.Default) {
    private val file = Path(directory, name)

    suspend fun read(): String? = withContext(dispatcher) {
        try {
            if (SystemFileSystem.exists(file)) SystemFileSystem.source(file).buffered().use { it.readString() } else null
        } catch (e: Exception) {
            Log.w(TAG, e) { "could not read $name" }
            null
        }
    }

    suspend fun write(text: String): Unit = withContext(dispatcher) {
        val temp = Path(directory, "$name.tmp")
        try {
            SystemFileSystem.createDirectories(Path(directory))
            SystemFileSystem.sink(temp).buffered().use { it.writeString(text) }
            SystemFileSystem.atomicMove(temp, file)
        } catch (e: Exception) {
            Log.w(TAG, e) { "could not write $name" }
        }
    }

    private companion object {
        const val TAG = "PlebzTextFile"
    }
}
