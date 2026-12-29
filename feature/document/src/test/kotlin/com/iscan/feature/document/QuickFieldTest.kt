package com.iscan.feature.document

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickFieldTest {
    @Test
    fun buildsTheAddressOfEachNetwork() {
        assertEquals("instagram.com/mon_salon", QuickField.INSTAGRAM.valueOf("@mon_ salon"))
        assertEquals("tiktok.com/@salon", QuickField.TIKTOK.valueOf("salon"))
        assertEquals("wa.me/33612345678", QuickField.WHATSAPP.valueOf("+33 6 12 34 56 78"))
        assertEquals("contact@salon.fr", QuickField.EMAIL.valueOf("contact @ salon.fr"))
    }

    @Test
    fun keepsAnAddressAlreadyPrinted() {
        assertEquals("facebook.com/salon", QuickField.FACEBOOK.valueOf("facebook.com/ salon"))
    }
}
