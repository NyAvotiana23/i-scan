package com.iscan.core.importer

import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Knows [files]; any other address is unreadable. */
class FakeImportFileReader(
    vararg files: ImportFile,
) : ImportFileReader {
    private val byUri = files.associateBy { it.uri }

    override fun read(uris: List<ImageUri>): Flow<Outcome<ImportFile, FailedFile>> =
        flow {
            uris.forEach { uri ->
                val file = byUri[uri]
                emit(
                    if (file != null) {
                        Outcome.Success(file)
                    } else {
                        Outcome.Failure(FailedFile(uri, uri.value, ImportError.UNREADABLE))
                    },
                )
            }
        }
}
