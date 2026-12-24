package com.iscan.core.model

/** Fields found by the built-in rules. The stored value is the constant name: never rename one. */
enum class FieldType { EMAIL, PHONE, WEBSITE, SIRET, SIREN, VAT, ADDRESS, SOCIAL }

/** Where a value can be saved. */
sealed interface FieldRef {
    /** One value per document in faces; any number per page in pages. */
    data object Company : FieldRef

    data class BuiltIn(
        val type: FieldType,
    ) : FieldRef

    /** A field created by the user for every document, see [CustomField]. */
    data class Custom(
        val fieldId: Long,
    ) : FieldRef

    /** A name and a value that only exist in one document. */
    data class Free(
        val name: String,
    ) : FieldRef
}

/** How the user describes a field of their own. */
sealed interface CustomFieldDefinition {
    /** Text that follows one of [keywords] on the same line. */
    data class Keywords(
        val keywords: List<String>,
    ) : CustomFieldDefinition

    /** RE2 expression: its first group if it has one, otherwise the whole match. `^` and `$` match each line. */
    data class Expression(
        val pattern: String,
    ) : CustomFieldDefinition {
        companion object {
            /** The engine is recursive: thousands of nested groups would overflow the stack. */
            const val MAX_LENGTH = 500
        }
    }
}

data class CustomField(
    val id: Long,
    val name: String,
    /** Unique name in the exports, made from [name], such as `stand`. */
    val key: String,
    val definition: CustomFieldDefinition,
)

/** Why a personal field was refused. */
sealed interface CustomFieldError {
    data object NotFound : CustomFieldError

    data object NameBlank : CustomFieldError

    /** Names are compared without case or accents. */
    data object NameTaken : CustomFieldError

    data object NoKeyword : CustomFieldError

    data object EmptyExpression : CustomFieldError

    /** Longer than [CustomFieldDefinition.Expression.MAX_LENGTH]. */
    data object ExpressionTooLong : CustomFieldError

    /** @property detail technical reason, in English, from the expression engine. */
    data class InvalidExpression(
        val detail: String,
    ) : CustomFieldError

    /** The phone could not save the field. */
    data class Storage(
        val cause: StorageError,
    ) : CustomFieldError
}
