package com.iscan.core.extraction

import com.google.re2j.Pattern
import com.google.re2j.PatternSyntaxException
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.CustomFieldError

/** A definition that has been checked. Values are in reading order, without duplicates. */
fun interface CustomFieldRule {
    fun extract(text: String): List<String>
}

sealed interface CustomFieldResult {
    data class Valid(
        val rule: CustomFieldRule,
    ) : CustomFieldResult

    data class Invalid(
        val error: CustomFieldError,
    ) : CustomFieldResult
}

fun compileCustomField(definition: CustomFieldDefinition): CustomFieldResult =
    when (definition) {
        is CustomFieldDefinition.Keywords -> compileKeywords(definition.keywords)
        is CustomFieldDefinition.Expression -> compileExpression(definition.pattern)
    }

// RE2 rejects by itself the repetitions that would exhaust the memory, such as `((a{1000}){1000})`.
private fun compileExpression(pattern: String): CustomFieldResult =
    if (pattern.isBlank()) {
        CustomFieldResult.Invalid(CustomFieldError.EmptyExpression)
    } else if (pattern.length > CustomFieldDefinition.Expression.MAX_LENGTH) {
        CustomFieldResult.Invalid(CustomFieldError.ExpressionTooLong)
    } else {
        try {
            val compiled = Pattern.compile(pattern, Pattern.MULTILINE)
            CustomFieldResult.Valid { text -> findAll(compiled, text) }
        } catch (error: PatternSyntaxException) {
            CustomFieldResult.Invalid(CustomFieldError.InvalidExpression(error.description))
        }
    }

private fun findAll(
    pattern: Pattern,
    text: String,
): List<String> {
    val matcher = pattern.matcher(text)
    return generateSequence { if (matcher.find()) matcher else null }
        .map { (if (it.groupCount() > 0) it.group(1) else null) ?: it.group() }
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinct()
        .toList()
}
