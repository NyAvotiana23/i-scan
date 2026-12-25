package com.iscan.core.importer

import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import kotlinx.coroutines.flow.Flow

/** Reads what must be known about the files chosen by the user, without changing them. */
interface ImportFileReader {
    /** Emits one result per file, in order. A file that fails never stops the others. */
    fun read(uris: List<ImageUri>): Flow<Outcome<ImportFile, FailedFile>>
}
