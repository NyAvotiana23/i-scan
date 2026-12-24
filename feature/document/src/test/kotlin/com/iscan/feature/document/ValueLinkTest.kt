package com.iscan.feature.document

import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ValueLinkTest {
    @Test
    fun completesTheAddressOfAWebsite() {
        assertEquals("https://www.exemple.fr/contact", webAddress("www.exemple.fr/contact"))
        assertEquals("http://exemple.fr", webAddress("http://exemple.fr"))
    }

    @Test
    fun opensOnlyWebPages() {
        listOf("javascript:alert(1)", "intent://x#Intent;end", "file:///data/x", "@dupont", "tel:3615", "").forEach {
            assertNull(it, webAddress(it))
        }
    }

    @Test
    fun aCompanyCanOnlyBeCopied() {
        assertNull(linkOf(FieldRef.Company, "exemple.fr"))
        assertNull(linkOf(FieldRef.BuiltIn(FieldType.SIRET), "12345678901234"))
        assertEquals(ValueLink.Kind.CALL, linkOf(FieldRef.BuiltIn(FieldType.PHONE), "01 23 45 67 89")?.kind)
    }
}
