package com.iscan.core.importer

import com.iscan.core.model.DocumentError
import com.iscan.core.model.ImportFailure
import com.iscan.core.model.ImportResult
import com.iscan.core.model.ImportState
import com.iscan.core.model.ImportStore
import com.iscan.core.model.ImportedImage
import com.iscan.core.model.Outcome
import com.iscan.core.model.SavedScan
import com.iscan.core.model.StepListener
import com.iscan.core.model.StorageError
import com.iscan.core.model.StoredImport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** The rules of the real store, which `ImportStoreTest` checks on the database. */
internal class MemoryImportStore : ImportStore {
    val import = MutableStateFlow<StoredImport?>(null)
    val created = mutableListOf<List<ImportedImage>>()
    var attempts = 0

    /** Runs before each creation; an answer replaces it. */
    var onCreate: suspend (String) -> DocumentError? = { null }

    /** Runs before the images are copied. */
    var onStart: () -> Unit = {}

    override fun observe() = import

    override suspend fun fingerprints(): Set<String> = emptySet()

    override suspend fun add(
        id: String,
        plan: String,
    ): Outcome<Boolean, StorageError> =
        Outcome.Success(import.compareAndSet(null, StoredImport(id, ImportState.RUNNING, plan, emptyList())))

    override suspend fun startDocument(
        id: String,
        key: String,
    ): Int = ++attempts

    override suspend fun resetAttempts(id: String) {
        attempts = 0
    }

    override suspend fun createDocument(
        id: String,
        key: String,
        categoryId: Long,
        images: List<ImportedImage>,
        onStep: StepListener,
    ): Outcome<SavedScan, DocumentError> {
        onStart()
        repeat(2 * images.size) { onStep(it + 1, true) }
        onCreate(key)?.let { return Outcome.Failure(it) }
        created += images
        record(ImportResult(key, failure = null))
        return Outcome.Success(SavedScan(created.size.toLong()))
    }

    override suspend fun fail(
        id: String,
        key: String,
        failure: ImportFailure,
    ) = record(ImportResult(key, failure))

    override suspend fun close(
        id: String,
        state: ImportState,
    ): Outcome<Unit, StorageError> {
        import.update { it?.copy(state = state) }
        return Outcome.Success(Unit)
    }

    override suspend fun reopen(id: String): Outcome<Unit, StorageError> = close(id, ImportState.RUNNING)

    override suspend fun delete(id: String): Outcome<Unit, StorageError> {
        import.value = null
        return Outcome.Success(Unit)
    }

    private fun record(result: ImportResult) {
        attempts = 0
        import.update { it?.copy(results = it.results + result) }
    }
}
