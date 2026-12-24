package com.iscan.core.database

import androidx.room3.Entity
import androidx.room3.Fts4
import androidx.room3.FtsOptions
import com.iscan.core.model.CategoryRules

/** Index of [SearchEntryEntity.content]. Room keeps both in step with triggers. */
@Fts4(contentEntity = SearchEntryEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "SearchIndex")
internal data class SearchIndexEntity(
    val content: String,
)

private val SPACES = Regex("\\s+")
private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

/** Form in which texts are indexed and searched: without case or accents. */
internal fun searchable(text: String): String = CategoryRules.comparableName(text)

/**
 * Turns what the user typed into index expressions; a document must match them all.
 *
 * Only letters and digits are kept, so nothing typed can be read as an operator. The parts of a word such as
 * `flyer-001` must follow each other, and its end can be missing.
 */
internal fun searchExpressions(query: String): List<String> =
    searchable(query)
        .split(SPACES)
        .map { it.split(NOT_WORD).filter(String::isNotEmpty) }
        .filter { it.isNotEmpty() }
        .distinct()
        .map { words -> words.joinToString(" ", prefix = "\"", postfix = "*\"") }
