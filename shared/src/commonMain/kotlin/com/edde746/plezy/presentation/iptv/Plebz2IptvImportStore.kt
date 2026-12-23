package com.edde746.plezy.presentation.iptv

import com.edde746.plezy.iptv.IptvSources
import com.edde746.plezy.iptv.Plebz2IptvImport
import com.edde746.plezy.iptv.Plebz2IptvRead
import com.edde746.plezy.log.Log
import com.edde746.plezy.presentation.settings.SettingsEvent
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Plebz: the 2.x import's dialog: closed, asking for the backup's password (with the last [error]), or [busy] opening it. */
data class Plebz2IptvImportUiState(val asking: Boolean = false, val busy: Boolean = false, val error: String? = null)

/**
 * Plebz: takes the IPTV sources over from a Plebz 2.x backup ([Plebz2IptvImport]): the picked file ([opened]), its
 * password ([submit]), then the sources this device hasn't got yet added after its own; [messages] says how it went.
 */
class Plebz2IptvImportStore(private val sources: IptvSources, private val scope: CoroutineScope) {
    private val mutableState = MutableStateFlow(Plebz2IptvImportUiState())
    private val mutableMessages = Channel<SettingsEvent.Message>(Channel.BUFFERED)
    private var file: ByteArray? = null

    val state: StateFlow<Plebz2IptvImportUiState> = mutableState.asStateFlow()
    val messages: Flow<SettingsEvent.Message> = mutableMessages.receiveAsFlow()

    /** The picked file's bytes (null: it couldn't be read); a backup asks for its password, anything else is refused. */
    fun opened(bytes: ByteArray?) {
        if (bytes == null || !Plebz2IptvImport.isBackup(bytes)) {
            message(T.plebzIptv.importNotBackup, error = true)
            return
        }
        file = bytes
        mutableState.value = Plebz2IptvImportUiState(asking = true)
    }

    fun submit(password: String) {
        val bytes = file ?: return
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, error = null) }
        scope.launch {
            val read = try {
                Plebz2IptvImport.read(bytes, password)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, e) { "reading the 2.x backup failed" }
                Plebz2IptvRead.NotABackup
            }
            when (read) {
                Plebz2IptvRead.WrongPassword -> mutableState.value = Plebz2IptvImportUiState(asking = true, error = T.plebzIptv.importWrongPassword)
                Plebz2IptvRead.NotABackup -> {
                    close()
                    message(T.plebzIptv.importNotBackup, error = true)
                }
                is Plebz2IptvRead.Sources -> {
                    val added = try {
                        sources.addNew(read.sources)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, e) { "storing the imported sources failed" }
                        close()
                        message(T.settings.saveFailed, error = true)
                        return@launch
                    }
                    close()
                    message(
                        when {
                            read.sources.isEmpty() -> T.plebzIptv.importNone
                            added.isEmpty() -> T.plebzIptv.importNothingNew
                            else -> T.plebzIptv.importDone(count = added.size.toString())
                        },
                    )
                }
            }
        }
    }

    fun cancel() {
        if (!mutableState.value.busy) close()
    }

    private fun close() {
        file = null
        mutableState.value = Plebz2IptvImportUiState()
    }

    private fun message(text: String, error: Boolean = false) {
        mutableMessages.trySend(SettingsEvent.Message(text, error))
    }

    private companion object {
        const val TAG = "Plebz2IptvImport"
    }
}
