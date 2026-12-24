package com.iscan.core.ui.testing

import com.iscan.core.model.DocumentSummary
import com.iscan.core.model.SearchRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Searches in the codes and labels of [documents]. */
class FakeSearchRepository(
    private val documents: FakeDocumentRepository,
) : SearchRepository {
    override fun search(
        query: String,
        categoryId: Long?,
    ): Flow<List<DocumentSummary>> =
        documents.observeSummaries(categoryId).map { list ->
            list.filter { query.isBlank() || query in "${it.code} ${it.label}" }
        }
}
