package com.iscan.core.database

import com.iscan.core.extraction.CustomFieldResult
import com.iscan.core.extraction.CustomFieldRule
import com.iscan.core.extraction.FieldExtraction
import com.iscan.core.extraction.FormatChecker
import com.iscan.core.extraction.LibPhoneNumbers
import com.iscan.core.extraction.SourceText
import com.iscan.core.extraction.ValueFormatter
import com.iscan.core.extraction.compileCustomField
import com.iscan.core.model.CustomField
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldType
import com.iscan.core.model.SettingsRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

private val SPACES = Regex("\\s+")
private val NUMBERS = setOf(FieldType.PHONE, FieldType.SIRET, FieldType.SIREN)

/** A value before it is attached to an image. */
internal data class FoundValue(
    val field: String,
    val raw: String,
    val key: String,
)

/** Built-in and personal rules, for one phone region. */
internal class ReadingRules(
    val phoneRegion: String,
    val customFields: List<CustomField>,
) {
    private val phoneNumbers = LibPhoneNumbers(phoneRegion)
    private val extraction = FieldExtraction(phoneNumbers)
    private val formats = FormatChecker(phoneNumbers)
    private val formatter = ValueFormatter(phoneNumbers)

    // A saved definition was checked before; one that a later engine refuses finds nothing.
    private val customRules: Map<String, CustomFieldRule> =
        customFields
            .mapNotNull { field ->
                val result = compileCustomField(field.definition)
                (result as? CustomFieldResult.Valid)?.let { FieldRef.Custom(field.id).storageKey() to it.rule }
            }.toMap()

    /** Values of a text, then those of the codes, without duplicates. */
    fun findAll(
        text: String,
        codes: List<String>,
    ): List<FoundValue> {
        val source = SourceText(id = "", text = text)
        val builtIn =
            extraction.fromText(source) + codes.flatMap { extraction.fromCode(SourceText(id = "", text = it)) }
        val custom =
            customRules.flatMap { (field, rule) -> rule.extract(text).map { FoundValue(field, it, plainKey(it)) } }
        return (builtIn.map { FoundValue(it.field.name, it.raw, it.normalized) } + custom)
            .distinctBy { it.field to it.key }
    }

    /** The only value of [field] in [text], or null when there is none or several. */
    fun singleValue(
        field: FieldRef,
        text: String,
    ): String? {
        val name = field.storageKey()
        return findAll(text, codes = emptyList()).filter { it.field == name }.map { it.raw }.singleOrNull()
    }

    /** Comparable form of a value typed by the user. */
    fun keyOf(
        field: FieldRef,
        value: String,
    ): String {
        if (field !is FieldRef.BuiltIn) return plainKey(value)
        return extraction
            .fromText(SourceText(id = "", text = value))
            .singleOrNull { it.field == field.type && it.raw == value.trim() }
            ?.normalized
            ?: searchable(value).replace(SPACES, "")
    }

    fun isDoubtful(
        field: FieldRef,
        value: String,
    ): Boolean = field is FieldRef.BuiltIn && formats.isDoubtful(field.type, value)

    /** What to index for a value: a number is found with or without its spaces, and a phone with +33 too. */
    fun searchForms(
        field: FieldRef,
        value: String,
    ): List<String> {
        val type = (field as? FieldRef.BuiltIn)?.type
        if (type !in NUMBERS) return listOf(value)
        val formatted = type?.let { formatter.format(it, value) }.orEmpty()
        val international = if (type == FieldType.PHONE) phoneNumbers.find(value).map { it.second } else emptyList()
        return (listOf(value, formatted, formatted.filter(Char::isDigit)) + international).distinct()
    }

    private fun plainKey(value: String): String = searchable(value)
}

/** Gives the current rules, prepared again only when a setting or a personal field has changed. */
@Singleton
internal class RulesProvider
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val settings: SettingsRepository,
    ) {
        @Volatile
        private var latest: ReadingRules? = null

        suspend fun current(): ReadingRules {
            val region = settings.reading.first().phoneRegion
            val fields = database.fields().all().map { it.toModel() }
            return latest?.takeIf { it.phoneRegion == region && it.customFields == fields }
                ?: ReadingRules(region, fields).also { latest = it }
        }
    }
