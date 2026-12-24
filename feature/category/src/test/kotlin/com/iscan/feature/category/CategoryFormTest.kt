package com.iscan.feature.category

import com.iscan.core.ui.testing.sampleCategory
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryFormTest {
    @Test
    fun givesBackTheSameSettings() {
        val category = sampleCategory(1, "Brochure", maxFaces = 3)
        val settings = category.settings.copy(faceNames = listOf("Recto", "", "Rabat"))

        assertEquals(settings, CategoryForm.of(category.copy(settings = settings)).toSettings())
    }

    @Test
    fun ignoresTheNamesOfFacesOverTheLimit() {
        val form = CategoryForm(maxFaces = 2).withFaceName(0, " Recto ").withFaceName(5, "Rabat")

        assertEquals(listOf("Recto"), form.toSettings().faceNames)
    }

    @Test
    fun restoresOnlyTheOptionsThatExportsDoNotDependOn() {
        val form = CategoryForm(name = "Brochure", prefix = "bro", pagesPerSession = 50).withFaceName(0, "Recto")

        assertEquals(CategoryForm(name = "Brochure", prefix = "bro"), form.withDefaultOptions())
    }
}
