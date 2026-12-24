package com.iscan.core.extraction

import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.CustomFieldDefinition.Expression
import com.iscan.core.model.CustomFieldDefinition.Keywords
import com.iscan.core.model.CustomFieldError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomFieldTest {
    private fun values(
        definition: CustomFieldDefinition,
        text: String,
    ): List<String> = (compileCustomField(definition) as CustomFieldResult.Valid).rule.extract(text)

    private fun error(definition: CustomFieldDefinition): CustomFieldError =
        (compileCustomField(definition) as CustomFieldResult.Invalid).error

    @Test
    fun `reads what follows a keyword`() {
        val definition = Keywords(listOf("Stand", "N° de stand", "Allée"))
        val expected =
            mapOf(
                "Stand B12" to "B12",
                "STAND : B12" to "B12",
                "stand n° B12" to "B12",
                "Stand N°12" to "12",
                "Stand - B12" to "B12",
                "Venez au stand B12 " to "B12",
                "N° de stand : B12" to "B12",
                "ALLEE C" to "C",
                "Allée : Cœur d'Été" to "Cœur d'Été",
                "Cœur Stand Nord" to "Nord",
            )
        expected.forEach { (text, value) -> assertEquals(text, listOf(value), values(definition, text)) }
    }

    @Test
    fun `ignores other words, other lines and repeated values`() {
        val definition = Keywords(listOf("Stand :"))
        assertEquals(emptyList<String>(), values(definition, "Standard 12\nStands B12\nStand\nB12\nStand :"))
        assertEquals(listOf("A1", "B2"), values(definition, "Stand A1\nStand : A1\nStand B2"))
    }

    @Test
    fun `treats keyword symbols literally`() {
        assertEquals(listOf("12"), values(Keywords(listOf("N°")), "N°12"))
        assertEquals(listOf("5"), values(Keywords(listOf("Prix (HT)")), "prix (ht) : 5"))
        assertEquals(emptyList<String>(), values(Keywords(listOf("a.c")), "abc 1"))
    }

    @Test
    fun `an expression gives its first group or the whole match`() {
        assertEquals(listOf("B12", "C3"), values(Expression("Stand ([A-Z]\\d+)"), "Stand B12, Stand C3, Stand B12"))
        assertEquals(listOf("Hall 4"), values(Expression("(?i)^hall \\d"), "Salon\nHall 4"))
        assertEquals(emptyList<String>(), values(Expression("x*"), "abc"))
    }

    @Test
    fun `wrong definitions give a typed error`() {
        assertEquals(CustomFieldError.NoKeyword, error(Keywords(listOf(" ", ":"))))
        assertEquals(CustomFieldError.EmptyExpression, error(Expression(" ")))
        assertEquals(CustomFieldError.ExpressionTooLong, error(Expression("(".repeat(20_000))))
        listOf(
            "(",
            "[z-a]",
            "a**",
            "(?=a)",
            "\\",
            "((a{1000}){1000})",
            "(".repeat(249) + ")".repeat(250),
        ).forEach {
            assertTrue(it.take(20), error(Expression(it)) is CustomFieldError.InvalidExpression)
        }
    }

    @Test(timeout = 5_000)
    fun `no expression can block`() {
        assertEquals(emptyList<String>(), values(Expression("(a+)+$"), "a".repeat(20_000) + "!"))
    }
}
