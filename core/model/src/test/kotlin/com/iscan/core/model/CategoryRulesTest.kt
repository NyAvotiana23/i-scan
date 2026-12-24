package com.iscan.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CategoryRulesTest {
    private val valid =
        CategorySettings(
            name = "Brochure",
            organization = Organization.FACES,
            prefix = "brochure",
            folder = "brochures",
        )

    @Test
    fun acceptsDefaultSettings() {
        assertNull(CategoryRules.validate(valid))
    }

    @Test
    fun refusesABlankName() {
        assertEquals(CategoryError.NameBlank, CategoryRules.validate(valid.copy(name = "  ")))
    }

    @Test
    fun refusesIdentifiersThatAreUnsafeInAPath() {
        listOf("", "Brochure", "été", "a b", "../a", "-a", "a-", "a/b", "a\n", "con", "lpt1", "a".repeat(31)).forEach {
            assertEquals(it, CategoryError.PrefixInvalid, CategoryRules.validate(valid.copy(prefix = it)))
            assertEquals(it, CategoryError.FolderInvalid, CategoryRules.validate(valid.copy(folder = it)))
        }
    }

    @Test
    fun proposalsAreAlwaysValid() {
        listOf("Con", "Aux", "COM1", "Catalogue des exposants du salon de l'habitat", "a".repeat(30)).forEach {
            val proposal = CategoryRules.identifiersFor(it)
            val settings = valid.copy(prefix = proposal.prefix, folder = proposal.folder)
            assertNull("$it: $proposal", CategoryRules.validate(settings))
        }
    }

    @Test
    fun keepsLimitsInRange() {
        listOf(0, 21).forEach {
            assertEquals(CategoryError.MaxFacesOutOfRange(1..20), CategoryRules.validate(valid.copy(maxFaces = it)))
        }
        listOf(4, 51).forEach {
            val settings = valid.copy(pagesPerSession = it)
            assertEquals(CategoryError.PagesPerSessionOutOfRange(5..50), CategoryRules.validate(settings))
        }
        assertNull(CategoryRules.validate(valid.copy(maxFaces = 20, pagesPerSession = 50)))
    }

    @Test
    fun comparesNamesWithoutCaseAccentsOrExtraSpaces() {
        assertEquals(CategoryRules.comparableName("depliant  ete"), CategoryRules.comparableName(" Dépliant ÉTÉ "))
    }

    @Test
    fun proposesIdentifiersFromTheName() {
        assertEquals(CategoryIdentifiers("brochure", "brochures"), CategoryRules.identifiersFor("Brochure"))
        assertEquals(
            CategoryIdentifiers("oeuvre-d-art", "oeuvre-d-arts"),
            CategoryRules.identifiersFor("Œuvre d'Art !"),
        )
        assertEquals(CategoryIdentifiers("prix", "prix"), CategoryRules.identifiersFor("Prix"))
        assertEquals(CategoryIdentifiers("", ""), CategoryRules.identifiersFor("日本"))
    }
}
