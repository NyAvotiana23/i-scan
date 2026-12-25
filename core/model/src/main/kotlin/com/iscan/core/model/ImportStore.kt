package com.iscan.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.OffsetDateTime

/** The file that an imported image comes from. */
@Serializable
data class ImageOrigin(
    val fileName: String,
    /** Null when no one knows it. */
    @Serializable(with = OffsetDateTimeSerializer::class)
    val date: OffsetDateTime?,
    /** Lowercase hexadecimal digest of the whole file, even for a single page of a PDF. */
    val sha256: String,
)

object OffsetDateTimeSerializer : KSerializer<OffsetDateTime> {
    override val descriptor = PrimitiveSerialDescriptor("com.iscan.OffsetDateTime", PrimitiveKind.STRING)

    override fun serialize(
        encoder: Encoder,
        value: OffsetDateTime,
    ) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): OffsetDateTime = OffsetDateTime.parse(decoder.decodeString())
}

/** The name is saved in the database: never rename one. */
enum class ImportState {
    RUNNING,

    /** The phone is full: the import waits for the user to make room. */
    SUSPENDED,
    DONE,
    CANCELLED,
}

/** An import as it is kept on the phone. */
data class StoredImport(
    val id: String,
    val state: ImportState,
    /** What the user confirmed, in the format of the import module. Never changes. */
    val plan: String,
    /** Documents already handled, whatever happened to them since. */
    val results: List<ImportResult>,
)

data class ImportResult(
    /** Identifies the document in the plan. */
    val key: String,
    /** Null when the document was created. */
    val failure: ImportFailure?,
)

data class ImportFailure(
    /** Name of the error in the import module. */
    val error: String,
    /** The file that failed, when a single one did. */
    val uri: String?,
)

/** An image to add to the library, with the file it was made from. */
data class ImportedImage(
    val uri: ImageUri,
    val origin: ImageOrigin,
)

/** Persistent state of the imports, used by the import service only. */
interface ImportStore {
    /** Emits the import in progress, or the last one until [delete]. */
    fun observe(): Flow<StoredImport?>

    /** Returns the digest of every imported file that is still in the library, at least in part. */
    suspend fun fingerprints(): Set<String>

    /** Saves a new import. Returns false when there is already one. */
    suspend fun add(
        id: String,
        plan: String,
    ): Outcome<Boolean, StorageError>

    /** Returns how many times the work on this document has started since [resetAttempts], this one included. */
    suspend fun startDocument(
        id: String,
        key: String,
    ): Int

    /** The work moved forward, or was stopped on purpose: it is not what stops the application. */
    suspend fun resetAttempts(id: String)

    /**
     * Creates a document with all of [images], or nothing, and saves [key] in the same transaction.
     *
     * A second call with the same key gives the first result again. Refused unless the import is running.
     * [onStep] is the one of [ImageStore.prepare].
     */
    suspend fun createDocument(
        id: String,
        key: String,
        categoryId: Long,
        images: List<ImportedImage>,
        onStep: StepListener = { _, _ -> },
    ): Outcome<SavedScan, DocumentError>

    /** Records that a document cannot be created. Does nothing unless the import is running. */
    suspend fun fail(
        id: String,
        key: String,
        failure: ImportFailure,
    )

    /** Ends or suspends the import, unless it is already over. */
    suspend fun close(
        id: String,
        state: ImportState,
    ): Outcome<Unit, StorageError>

    /** Runs a suspended import again. */
    suspend fun reopen(id: String): Outcome<Unit, StorageError>

    /** Forgets an import that is over. */
    suspend fun delete(id: String): Outcome<Unit, StorageError>
}
