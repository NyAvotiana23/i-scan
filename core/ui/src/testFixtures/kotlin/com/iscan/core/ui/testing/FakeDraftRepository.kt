package com.iscan.core.ui.testing

import com.iscan.core.model.DraftRepository

/** Keeps the drafts of a single document in memory. */
class FakeDraftRepository(
    vararg drafts: Pair<String, String>,
) : DraftRepository {
    val drafts = mutableMapOf(*drafts)

    override suspend fun load(documentId: Long): Map<String, String> = drafts.toMap()

    override suspend fun save(
        documentId: Long,
        key: String,
        text: String?,
    ) {
        if (text == null) drafts -= key else drafts[key] = text
    }
}
