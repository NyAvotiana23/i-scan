package com.iscan.core.importer

import com.iscan.core.model.ImageUri
import com.iscan.core.model.OffsetDateTimeSerializer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.net.URLConnection
import java.time.OffsetDateTime

/** Formats that can be imported. The name is saved in [ImportPlan]: never rename one. */
enum class ImportFormat { JPEG, PNG, WEBP, HEIC, PDF }

/** Why a file cannot be imported. The name is saved in [ImportPlan]: never rename one. */
enum class ImportError {
    UNSUPPORTED_FORMAT,

    /** Missing, damaged, empty, or no longer allowed by the application that owns it. */
    UNREADABLE,

    /** The PDF needs a password. */
    PDF_PROTECTED,
    PDF_DAMAGED,

    /** This phone has no decoder for HEIC. */
    HEIC_UNSUPPORTED,

    NOT_ENOUGH_MEMORY,

    /** Usually a full phone. */
    WRITE_FAILED,

    /** The category was deleted, or its face limit lowered, after the import was confirmed. */
    CATEGORY_CHANGED,

    /** The file is fine, but another one of the same document failed. */
    DOCUMENT_INCOMPLETE,

    /** The application stopped each time it worked on this file. */
    INTERRUPTED,
}

/** A file chosen by the user that can be imported. The file itself is never changed. */
@Serializable
data class ImportFile(
    @Serializable(with = ImageUriSerializer::class)
    val uri: ImageUri,
    val name: String,
    /** Found in the content, whatever the extension says. */
    val format: ImportFormat,
    val sizeBytes: Long,
    /** Lowercase hexadecimal digest of the whole file. */
    val sha256: String,
    /** Always 1 for an image. */
    val pageCount: Int = 1,
    /** Date of the photo, else the date given by the application that owns the file, else null. */
    @Serializable(with = OffsetDateTimeSerializer::class)
    val originalDate: OffsetDateTime? = null,
) {
    /** One element per image that this file will give. */
    val pages: List<SourcePage>
        get() = List(pageCount) { SourcePage(this, it) }
}

/** A file left out of the import, with the reason to show. */
@Serializable
data class FailedFile(
    @Serializable(with = ImageUriSerializer::class)
    val uri: ImageUri,
    val name: String,
    val error: ImportError,
)

/**
 * Stands for this file when grouping the others: see `leftOut` in [groupFiles].
 *
 * Null when its name says that it is neither an image nor a PDF: it was never one side of a card.
 */
fun FailedFile.toPlaceholder(): ImportFile? {
    val type = URLConnection.guessContentTypeFromName(name)
    val format =
        when {
            error == ImportError.PDF_PROTECTED || error == ImportError.PDF_DAMAGED -> ImportFormat.PDF
            type == "application/pdf" -> ImportFormat.PDF
            type == null || type.startsWith("image/") -> ImportFormat.JPEG
            else -> null
        }
    return format?.let { ImportFile(uri, name, it, sizeBytes = 0, sha256 = "") }
}

/** One image to import: a whole image file, or one page of a PDF. */
@Serializable
data class SourcePage(
    val file: ImportFile,
    /** Starts at 0. */
    val index: Int,
)

internal object ImageUriSerializer : KSerializer<ImageUri> {
    override val descriptor = PrimitiveSerialDescriptor("com.iscan.ImageUri", PrimitiveKind.STRING)

    override fun serialize(
        encoder: Encoder,
        value: ImageUri,
    ) = encoder.encodeString(value.value)

    override fun deserialize(decoder: Decoder): ImageUri = ImageUri(decoder.decodeString())
}
