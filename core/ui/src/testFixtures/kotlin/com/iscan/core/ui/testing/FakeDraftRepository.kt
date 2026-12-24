package com.iscan.core.ui.testing

import com.iscan.core.model.DraftRepository
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError

/** Keeps the drafts of a single document in memory. */
class FakeDraftRepository(
    vararg drafts: Pair<String, String>,
) : DraftRepository {
    val drafts = mutableMapOf(*drafts)
    var refusal: StorageError? = null

    override suspend fun load(documentId: Long): Map<String, String> = drafts.toMap()

    override suspend fun save(
        documentId: Long,
        key: String,
        text: String?,
    ): Outcome<Unit, StorageError> {
        refusal?.let { return Outcome.Failure(it) }
        if (text == null) drafts -= key else drafts[key] = text
        return Outcome.Success(Unit)
    }
}
