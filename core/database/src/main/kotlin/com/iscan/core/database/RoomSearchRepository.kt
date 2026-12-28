package com.iscan.core.database

import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.DocumentSummary
import com.iscan.core.model.DraftRepository
import com.iscan.core.model.Outcome
import com.iscan.core.model.SearchRepository
import com.iscan.core.model.SearchScope
import com.iscan.core.model.StorageError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject

internal class RoomSearchRepository
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val documents: DocumentRepository,
    ) : SearchRepository {
        override fun search(
            query: String,
            categoryId: Long?,
            scope: SearchScope,
        ): Flow<List<DocumentSummary>> {
            val expressions = searchExpressions(query)
            val summaries = documents.observeSummaries(categoryId)
            return when {
                query.isBlank() -> summaries

                // Only signs, such as « ? »: no word can match.
                expressions.isEmpty() -> flowOf(emptyList())

                else -> combine(summaries, matches(expressions, scope)) { all, ids -> all.filter { it.id in ids } }
            }.distinctUntilChanged().flowOn(Dispatchers.Default)
        }

        /** The words can be on different pages, thus in different entries: each is searched on its own. */
        private fun matches(
            expressions: List<String>,
            scope: SearchScope,
        ): Flow<Set<Long>> =
            combine(expressions.map { database.search().observeMatches(it, scope) }) { found ->
                found.map { it.toSet() }.reduce(Set<Long>::intersect)
            }
    }

internal class RoomDraftRepository
    @Inject
    constructor(
        private val database: IScanDatabase,
    ) : DraftRepository {
        private val drafts = database.drafts()

        override suspend fun load(documentId: Long): Map<String, String> =
            drafts.of(documentId).associate { it.element to it.content }

        override suspend fun save(
            documentId: Long,
            key: String,
            text: String?,
        ): Outcome<Unit, StorageError> =
            database.writeSafely({ it }) {
                if (text == null) drafts.delete(documentId, key) else drafts.save(DraftEntity(documentId, key, text))
                Outcome.Success(Unit)
            }
    }
