package com.iscan.feature.settings

import com.iscan.core.model.CustomField
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.CustomFieldError
import java.io.Serializable

/** Values being typed. Both kinds of rule are kept, so that trying the other one loses nothing. */
internal data class CustomFieldForm(
    val name: String = "",
    val isAdvanced: Boolean = false,
    /** Separated by commas. */
    val keywords: String = "",
    val pattern: String = "",
) : Serializable {
    val definition: CustomFieldDefinition
        get() =
            if (isAdvanced) {
                CustomFieldDefinition.Expression(pattern)
            } else {
                CustomFieldDefinition.Keywords(keywords.split(',').map(String::trim).filter(String::isNotEmpty))
            }

    companion object {
        private const val serialVersionUID = 1L

        fun of(field: CustomField): CustomFieldForm =
            when (val definition = field.definition) {
                is CustomFieldDefinition.Keywords -> {
                    CustomFieldForm(field.name, keywords = definition.keywords.joinToString())
                }

                is CustomFieldDefinition.Expression -> {
                    CustomFieldForm(field.name, isAdvanced = true, pattern = definition.pattern)
                }
            }
    }
}

/** Whether the refusal is about the name; the others are about the rule. */
internal val CustomFieldError.isAboutName: Boolean
    get() = this == CustomFieldError.NameBlank || this == CustomFieldError.NameTaken

/** Whether the refusal is about the rule. The others need a dialog: no text field explains them. */
internal val CustomFieldError.isAboutRule: Boolean
    get() = !isAboutName && this != CustomFieldError.NotFound && this !is CustomFieldError.Storage

/** Nothing has been typed yet: this is not a mistake to report while typing. */
internal val CustomFieldError.isUnfinished: Boolean
    get() = this == CustomFieldError.NoKeyword || this == CustomFieldError.EmptyExpression
