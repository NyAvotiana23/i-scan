package com.iscan.core.importer

import android.content.Context
import android.database.Cursor
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.InputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.inject.Inject

/** Date columns of the Android media library and file picker, with their unit in milliseconds. */
private val DATE_COLUMNS = listOf("datetaken" to 1L, "last_modified" to 1L, "date_modified" to 1_000L)

/** Any size would do: it only serves to ask whether a decoder exists. */
private const val PROBE_SIDE_PX = 512

/** Reads what must be known about the files chosen by the user, without changing them. */
class ImportFileReader
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val resolver = context.contentResolver

        /** Emits one result per file, in order. A file that fails never stops the others. */
        fun read(uris: List<ImageUri>): Flow<Outcome<ImportFile, FailedFile>> =
            flow { uris.distinct().forEach { emit(read(it)) } }.flowOn(Dispatchers.IO)

        private suspend fun read(uri: ImageUri): Outcome<ImportFile, FailedFile> {
            // Some applications give a content but no details: the file is still usable.
            val details = (importing { queryDetails(uri) } as? Outcome.Success)?.value
            val name = details?.name ?: uri.value.substringAfterLast('/')
            return when (val result = importing { inspect(uri, name, details?.date) }) {
                is Outcome.Success -> result
                is Outcome.Failure -> Outcome.Failure(FailedFile(uri, name, result.error))
            }
        }

        private suspend fun inspect(
            uri: ImageUri,
            name: String,
            providerDate: OffsetDateTime?,
        ): ImportFile {
            val content = resolver.openSource(uri).use { fingerprint(it) }
            val isPdf = content.format == ImportFormat.PDF
            if (!isPdf) checkImage(uri, content.format)
            return ImportFile(
                uri = uri,
                name = name,
                format = content.format,
                sizeBytes = content.sizeBytes,
                sha256 = content.sha256,
                pageCount = if (isPdf) countPages(uri) else 1,
                originalDate = (if (isPdf) null else photoDate(uri)) ?: providerDate,
            )
        }

        private fun checkImage(
            uri: ImageUri,
            format: ImportFormat,
        ) {
            if (format == ImportFormat.HEIC && !canDecodeHeic()) throw ImportException(ImportError.HEIC_UNSUPPORTED)
            resolver.readBounds(uri)
        }

        private fun countPages(uri: ImageUri): Int {
            val count = context.openPdf(uri).use { it.pageCount }
            if (count == 0) throw ImportException(ImportError.PDF_DAMAGED)
            return count
        }

        private fun photoDate(uri: ImageUri): OffsetDateTime? {
            val exif = resolver.readExif(uri)
            val date = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            return if (date != null) {
                parseExifDate(date, exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL), ZoneId.systemDefault())
            } else {
                exif.getAttribute(ExifInterface.TAG_DATETIME)?.let {
                    parseExifDate(it, exif.getAttribute(ExifInterface.TAG_OFFSET_TIME), ZoneId.systemDefault())
                }
            }
        }

        private fun queryDetails(uri: ImageUri): Details? =
            // Every column is asked for: naming one that an application does not know makes some of them fail.
            resolver.query(uri.value.toUri(), null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) Details(cursor.name(), cursor.date()) else null
            }
    }

private class Details(
    val name: String?,
    val date: OffsetDateTime?,
)

private class Content(
    val format: ImportFormat,
    val sizeBytes: Long,
    val sha256: String,
)

private fun Cursor.name(): String? {
    val column = getColumnIndex(OpenableColumns.DISPLAY_NAME)
    return if (column < 0) null else getString(column)?.takeIf { it.isNotBlank() }
}

private fun Cursor.date(): OffsetDateTime? =
    DATE_COLUMNS.firstNotNullOfOrNull { (name, unit) ->
        val column = getColumnIndex(name)
        // Zero is how some applications say that they do not know.
        val value = if (column < 0) 0 else getLong(column)
        if (value > 0) Instant.ofEpochMilli(value * unit).atZone(ZoneId.systemDefault()).toOffsetDateTime() else null
    }

/** The format is checked first, so that a long video is refused without being read. */
private suspend fun fingerprint(input: InputStream): Content {
    val buffer = ByteArray(ImportConfig.READ_BUFFER_BYTES)
    var read = input.readHeader(buffer)
    if (read == 0) throw ImportException(ImportError.UNREADABLE)
    val format =
        detectFormat(buffer.copyOf(read)) ?: throw ImportException(ImportError.UNSUPPORTED_FORMAT)
    val digest = MessageDigest.getInstance("SHA-256")
    var size = 0L
    while (read >= 0) {
        currentCoroutineContext().ensureActive()
        digest.update(buffer, 0, read)
        size += read
        read = input.read(buffer)
    }
    return Content(format, size, digest.digest().joinToString("") { "%02x".format(it) })
}

/** Fills the start of [buffer]: a network stream can give fewer bytes than asked at each call. */
private fun InputStream.readHeader(buffer: ByteArray): Int {
    var size = 0
    while (size < ImportConfig.HEADER_BYTES) {
        val read = read(buffer, size, ImportConfig.HEADER_BYTES - size)
        if (read < 0) break
        size += read
    }
    return size
}

/** Android reads HEIC since version 9, with the video decoder of the phone. */
private fun canDecodeHeic(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
    val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC, PROBE_SIDE_PX, PROBE_SIDE_PX)
    return MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(format) != null
}
