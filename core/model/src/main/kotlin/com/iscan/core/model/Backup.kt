package com.iscan.core.model

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File

/** What a complete backup holds, as shown before it replaces the documents of the phone. */
@Serializable
data class BackupSummary(
    val createdAtMillis: Long,
    val documentCount: Int,
    val imageCount: Int,
    /** Images already lost when the backup was made: their documents are saved without them. */
    val missingImageCount: Int = 0,
)

enum class BackupError {
    NOT_ENOUGH_SPACE,
    WRITE_FAILED,

    /** The chosen file could not be read to its end. */
    READ_FAILED,
    NOT_A_BACKUP,

    /** Incomplete, changed since it was written, or contradictory. */
    DAMAGED,

    /** Made by a later version of the application. */
    TOO_RECENT,

    /** Android stopped the work too many times. */
    INTERRUPTED,

    /** The restored documents could not be opened: the former ones are back. */
    REVERTED,

    /** The replacement could not start: nothing changed. */
    NOT_REPLACED,

    /** The copy that had been checked is no longer on the phone. */
    COPY_LOST,
}

/** Written to disk: never rename a [SerialName]. */
@Serializable
sealed interface BackupState {
    @Serializable
    @SerialName("idle")
    data object Idle : BackupState

    @Serializable
    @SerialName("saving")
    data class Saving(
        val progress: Float = 0f,
    ) : BackupState

    @Serializable
    @SerialName("checking")
    data class Checking(
        val progress: Float = 0f,
    ) : BackupState

    @Serializable
    @SerialName("saved")
    data class Saved(
        val summary: BackupSummary,
    ) : BackupState

    /** The file is valid and copied on the phone. Nothing is replaced before [BackupService.restore]. */
    @Serializable
    @SerialName("ready")
    data class Ready(
        val summary: BackupSummary,
    ) : BackupState

    @Serializable
    @SerialName("restored")
    data object Restored : BackupState

    @Serializable
    @SerialName("failed")
    data class Failed(
        val error: BackupError,
    ) : BackupState
}

val BackupState.isActive: Boolean
    get() = this is BackupState.Saving || this is BackupState.Checking

/** The outcome of a restoration, only known once the application has started again. */
val BackupState.isRestoreResult: Boolean
    get() =
        this is BackupState.Restored ||
            (this is BackupState.Failed && (error == BackupError.REVERTED || error == BackupError.NOT_REPLACED))

/** Saves the whole library in a file, and replaces it with such a file. One request at a time. */
interface BackupService {
    /** Follows the only request, even after the application was closed. */
    val state: StateFlow<BackupState>

    /** Writes a complete backup at the address chosen by the user. */
    suspend fun save(uri: String)

    /** Copies and checks a backup, without changing the library. Ends with [BackupState.Ready]. */
    suspend fun check(uri: String)

    /** Replaces the whole library with the backup that is ready. The application restarts. */
    suspend fun restore()

    /** Stops the request, or gives up the backup that is ready. */
    suspend fun cancel()

    /** Goes back to [BackupState.Idle] after a request ended. */
    suspend fun dismiss()

    /** Continues what was interrupted. Call it when the application starts. */
    suspend fun resume()
}

/** The first opening of a restored library. */
interface RestoredLibrary {
    /**
     * Does nothing without a restoration. Goes back to the former library if the new one does not open.
     *
     * Call it when the application starts, before anything else uses the database.
     */
    suspend fun open()
}

/** What the database says about the documents of a file. */
data class LibraryContents(
    val documentCount: Int,
    val imageNames: Set<String>,
)

/** The file of the database, for the backups only. */
interface LibraryDatabase {
    /** Version of the tables of this application. */
    val schemaVersion: Int

    /** Writes a consistent copy in [target], even while documents are being saved. */
    suspend fun copyTo(target: File): Outcome<LibraryContents, BackupError>

    /**
     * Checks a database of unknown origin and brings it to the current version, in place.
     *
     * @param version the one announced with the file.
     */
    suspend fun adopt(
        file: File,
        version: Int,
    ): Outcome<LibraryContents, BackupError>

    /** Fails if the current database cannot be opened. */
    suspend fun checkOpening()
}

/** The file of the settings, for the backups only. */
interface SettingsFile {
    /** Does not exist while every setting has its default value. */
    val file: File

    /** Tells whether the settings of a file of unknown origin can be used. */
    suspend fun isValid(file: File): Boolean
}
