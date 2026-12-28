package com.iscan.core.ui.testing

import com.iscan.core.model.DocumentSummary
import com.iscan.core.model.SearchRepository
import com.iscan.core.model.SearchScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Searches in the codes and labels of [documents], and only in the labels for a company. */
class FakeSearchRepository(
    private val documents: FakeDocumentRepository,
) : SearchRepository {
    override fun search(
        query: String,
        categoryId: Long?,
        scope: SearchScope,
    ): Flow<List<DocumentSummary>> =
        documents.observeSummaries(categoryId).map { list ->
            list.filter {
                query.isBlank() ||
                    query in if (scope == SearchScope.COMPANY) "${it.label}" else "${it.code} ${it.label}"
            }
        }
}
