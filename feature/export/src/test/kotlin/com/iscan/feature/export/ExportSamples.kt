package com.iscan.feature.export

import com.iscan.core.export.provisional.InMemoryPromptRepository
import com.iscan.core.model.ExportOverview
import com.iscan.core.model.Outcome
import com.iscan.core.model.Prompt

internal fun promptRepository() = InMemoryPromptRepository(Prompt(1, "Recherche", "Original", "Original"))

internal fun overview(
    documentCount: Int = 12,
    unreadCount: Int = 0,
    categoryIds: Set<Long> = setOf(1, 2),
) = ExportOverview(documentCount, estimatedBytes = 5_000_000, unreadCount, categoryIds)

internal fun <T> Outcome<T, *>.value(): T = (this as Outcome.Success).value
