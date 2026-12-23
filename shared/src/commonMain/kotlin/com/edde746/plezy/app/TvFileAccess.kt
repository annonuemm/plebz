package com.edde746.plezy.app

/**
 * Plebz: a TV's storage as plain folders, for Settings → Backup where the box has no document picker a remote can work
 * ([AppPlatform.hasFileDialogs] false): Plebz 2.x's own file browser saves and opens the settings file through it. The
 * app asks once for access to all files ([requestAccess]).
 */
interface TvFileAccess {
    /** Whether the app may read and write the storage now. */
    fun hasAccess(): Boolean

    /** Opens the system's page that grants access; false when the box has none ([accessCommand] then). */
    fun requestAccess(): Boolean

    /** The command that grants access from a computer, for a box without the system's page. */
    val accessCommand: String

    /** The storage volumes: internal storage, a USB stick, an SD card. */
    fun roots(): List<TvFile>

    /**
     * The folders the app may write to and read its own files from without that access: the way to a backup on a box that
     * won't grant it (a Fire TV, 2026-12-23).
     */
    fun openRoots(): List<TvFile> = emptyList()

    /** [folder]'s folders and files, folders first, each by name; hidden ones left out. */
    suspend fun list(folder: TvFile): List<TvFile>

    /** [file]'s text; null when it can't be read. */
    suspend fun read(file: TvFile): String?

    /** Writes [text] to [name] in [folder]; the file, or null when it can't be written. */
    suspend fun write(folder: TvFile, name: String, text: String): TvFile?

    /** Where a save starts. */
    fun startFolder(): TvFile?
}

/** Plebz: a folder or a file of a [TvFileAccess]; [removable]: a volume that can be taken out (a stick, a card). */
data class TvFile(val path: String, val name: String, val folder: Boolean, val removable: Boolean = false) {
    /** The folder holding it, by its path; null at a volume's root ([roots] tells those). */
    fun parentPath(): String? = path.trimEnd('/').substringBeforeLast('/', "").ifEmpty { null }
}
