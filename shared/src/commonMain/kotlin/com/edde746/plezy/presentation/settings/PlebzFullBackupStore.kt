package com.edde746.plezy.presentation.settings

import com.edde746.plezy.iptv.Plebz2IptvImport
import com.edde746.plezy.log.Log
import com.edde746.plezy.profiles.PinCheck
import com.edde746.plezy.settings.export.PlebzBackupRestore
import com.edde746.plezy.settings.export.PlebzFullBackup
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** Plebz: what the full backup's dialog asks for: a new password (twice) to seal one, or the password of one to restore. */
enum class PlebzBackupAsk { CREATE, RESTORE }

/** Plebz: the full backup's dialog: closed, [asking] (with the last [error]), or [busy] with its label. */
data class PlebzBackupUiState(val asking: PlebzBackupAsk? = null, val error: String? = null, val busy: String? = null)

/** Plebz: what the full backup hands the UI: a file to save, or a message. */
sealed interface PlebzBackupEvent {
    data class Save(val fileName: String, val bytes: ByteArray) : PlebzBackupEvent {
        override fun equals(other: Any?): Boolean = other is Save && other.fileName == fileName && other.bytes.contentEquals(bytes)
        override fun hashCode(): Int = 31 * fileName.hashCode() + bytes.contentHashCode()
    }

    data class Message(val text: String, val error: Boolean = false) : PlebzBackupEvent
}

/**
 * Plebz: the full backup's steps (Plebz 2.x's): [create] has a profile's PIN checked where one is set ([unlock]: the file
 * holds every profile's access), asks a password twice, seals the backup and hands it over to
 * be saved ([PlebzBackupEvent.Save], then [saved]); [opened] takes a picked file that is a full backup (the settings
 * import passes it here) and asks its password, then [submit] restores it and has the libraries read again
 * ([afterRestore]). The key is stretched off the main thread while a busy overlay shows.
 */
class PlebzFullBackupStore(
    private val backup: PlebzFullBackup,
    private val activeProfileId: () -> String?,
    private val profileScope: () -> String?,
    private val appVersion: String,
    private val afterRestore: suspend () -> Unit,
    private val scope: CoroutineScope,
    private val unlock: suspend () -> PinCheck = { PinCheck.RIGHT },
    private val clock: Clock = Clock.System,
    private val localDate: (Long) -> Triple<Int, Int, Int>,
) {
    private val mutableState = MutableStateFlow(PlebzBackupUiState())
    private val mutableEvents = Channel<PlebzBackupEvent>(Channel.BUFFERED)
    private var file: ByteArray? = null
    private var platform: String = ""
    private var unlocking: Job? = null

    val state: StateFlow<PlebzBackupUiState> = mutableState.asStateFlow()
    val events: Flow<PlebzBackupEvent> = mutableEvents.receiveAsFlow()

    /** Starts a backup: the PIN where one is set, then the password dialog; [platform] goes into the file as the settings file's does. */
    fun create(platform: String) {
        if (mutableState.value.busy != null) return
        this.platform = platform
        file = null
        mutableState.value = PlebzBackupUiState()
        unlocking?.cancel()
        // At once where no PIN is set: the password dialog comes with the press.
        unlocking = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val check = try {
                unlock()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, e) { "checking the PIN failed" }
                PinCheck.FAILED
            }
            when (check) {
                PinCheck.RIGHT -> if (mutableState.value == PlebzBackupUiState()) mutableState.value = PlebzBackupUiState(asking = PlebzBackupAsk.CREATE)
                PinCheck.CANCELLED -> Unit
                PinCheck.FAILED -> send(PlebzBackupEvent.Message(T.profiles.pinNotChecked, error = true))
            }
        }
    }

    /** Whether [bytes] are a full backup, which this store then asks the password of; false leaves them to the caller. */
    fun opened(bytes: ByteArray): Boolean {
        if (!PlebzFullBackup.isBackup(bytes)) return false
        if (mutableState.value.busy != null) return true
        file = bytes
        mutableState.value = PlebzBackupUiState(asking = PlebzBackupAsk.RESTORE)
        return true
    }

    /** The dialog's password ([repeat] only when creating). */
    fun submit(password: String, repeat: String = password) {
        val asking = mutableState.value.asking ?: return
        if (mutableState.value.busy != null) return
        when (asking) {
            PlebzBackupAsk.CREATE -> {
                val error = when {
                    password.length < MIN_PASSWORD -> T.plebzBackup.passwordTooShort
                    password != repeat -> T.plebzBackup.passwordMismatch
                    else -> null
                }
                if (error != null) {
                    mutableState.value = PlebzBackupUiState(asking = asking, error = error)
                    return
                }
                seal(password)
            }
            PlebzBackupAsk.RESTORE -> restore(password)
        }
    }

    fun cancel() {
        if (mutableState.value.busy != null) return
        file = null
        mutableState.value = PlebzBackupUiState()
    }

    /** How saving the file went: [saved], or the [error] to show (null: the user cancelled). */
    fun saved(saved: Boolean, error: String? = null) {
        when {
            saved -> send(PlebzBackupEvent.Message(T.plebzBackup.saved))
            error != null -> send(PlebzBackupEvent.Message(error, error = true))
        }
    }

    private fun seal(password: String) {
        mutableState.value = PlebzBackupUiState(busy = T.plebzBackup.creating)
        scope.launch {
            val now = clock.now()
            val bytes = try {
                backup.create(password, activeProfileId(), profileScope(), appVersion, platform, now)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, e) { "creating the backup failed" }
                mutableState.value = PlebzBackupUiState()
                send(PlebzBackupEvent.Message(T.settings.saveFailed, error = true))
                return@launch
            }
            mutableState.value = PlebzBackupUiState()
            val (year, month, day) = localDate(now.toEpochMilliseconds())
            send(PlebzBackupEvent.Save(PlebzFullBackup.defaultFileName(year, month, day), bytes))
        }
    }

    private fun restore(password: String) {
        val bytes = file ?: return
        mutableState.value = PlebzBackupUiState(busy = T.plebzBackup.restoring)
        scope.launch {
            val result = try {
                backup.restore(bytes, password, profileScope())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, e) { "restoring the backup failed" }
                null
            }
            when (result) {
                PlebzBackupRestore.WrongPassword -> mutableState.value = PlebzBackupUiState(asking = PlebzBackupAsk.RESTORE, error = T.plebzBackup.wrongPassword)
                PlebzBackupRestore.NotABackup, null -> {
                    file = null
                    mutableState.value = PlebzBackupUiState()
                    send(PlebzBackupEvent.Message(if (result == null) T.settings.saveFailed else T.settings.importSettingsInvalidFile, error = true))
                }
                is PlebzBackupRestore.Restored -> {
                    file = null
                    try {
                        afterRestore()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, e) { "reading the libraries again after the restore failed" }
                    }
                    mutableState.value = PlebzBackupUiState()
                    send(PlebzBackupEvent.Message(T.plebzBackup.restored(result.connections.toString(), result.profiles.toString(), result.iptvSources.toString())))
                }
            }
        }
    }

    private fun send(event: PlebzBackupEvent) {
        mutableEvents.trySend(event)
    }

    companion object {
        private const val TAG = "PlebzBackup"

        /** The settings row that starts a backup ([HubPage]); the page holding it shows the dialogs. */
        const val ROW_ID = "plebz_full_backup"

        /** 2.x's floor: the file carries every server's access. */
        const val MIN_PASSWORD = 8

        /** Whether [bytes] are a Plebz 2.x backup, which only the IPTV page takes over (its sources). */
        fun isPlebz2Backup(bytes: ByteArray): Boolean = Plebz2IptvImport.isBackup(bytes) && !PlebzFullBackup.isBackup(bytes)
    }
}
