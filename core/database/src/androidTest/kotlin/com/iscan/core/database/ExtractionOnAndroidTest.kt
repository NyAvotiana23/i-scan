package com.iscan.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.CustomField
import com.iscan.core.model.CustomFieldDefinition
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The regular expressions of Android are not those of the JVM, where the rules are tested in detail. */
@RunWith(AndroidJUnit4::class)
class ExtractionOnAndroidTest {
    private val stand = CustomField(1, "Stand", "stand", CustomFieldDefinition.Keywords(listOf("N° de stand")))
    private val rules = ReadingRules("FR", listOf(stand))

    @Test
    fun everyFieldIsFound() {
        val text =
            """
            Menuiserie Dupont
            Tél. 01 23 45 67 89 – contact@dupont-bois.fr
            www.dupont-bois.fr
            SIRET 732 829 320 00074
            TVA FR44732829320
            12 rue de la Paix, 75002 Paris
            facebook.com/dupontbois
            N° de stand : B12
            """.trimIndent()

        val found = rules.findAll(text, emptyList()).groupBy({ it.field }, { it.raw })

        assertEquals(listOf("01 23 45 67 89"), found["PHONE"])
        assertEquals(listOf("contact@dupont-bois.fr"), found["EMAIL"])
        assertEquals(listOf("www.dupont-bois.fr"), found["WEBSITE"])
        assertEquals(listOf("732 829 320 00074"), found["SIRET"])
        assertEquals(listOf("FR44732829320"), found["VAT"])
        assertEquals(listOf("75002 Paris"), found["ADDRESS"])
        assertEquals(1, found["SOCIAL"]?.size)
        assertEquals(listOf("B12"), found["CUSTOM:1"])
    }

    @Test
    fun codesFeedTheFields() {
        val card = "BEGIN:VCARD\nVERSION:3.0\nTEL:+33123456789\nEMAIL:a@exemple.fr\nEND:VCARD"

        val found = rules.findAll("", listOf(card, "https://exemple.fr")).map { it.field to it.raw }

        val expected =
            setOf("PHONE" to "+33123456789", "EMAIL" to "a@exemple.fr", "WEBSITE" to "https://exemple.fr")
        assertEquals(expected, found.toSet())
    }
}
