package com.iscan.core.extraction

import org.junit.Assert.assertEquals
import org.junit.Test

class WebsiteExtractorTest {
    private val extractor = WebsiteExtractor()

    @Test
    fun `reads links and bare domains`() {
        val text =
            "https://www.exemple.fr/contact?x=1.\n" +
                "WWW.MENUISERIE-DUPONT.COM\nboulangerie-martin.fr (http://salon.paris)"
        assertEquals(
            listOf(
                "https://www.exemple.fr/contact?x=1",
                "WWW.MENUISERIE-DUPONT.COM",
                "boulangerie-martin.fr",
                "http://salon.paris",
            ),
            extractor.raw(text),
        )
        assertEquals(
            listOf("exemple.fr/contact?x=1", "menuiserie-dupont.com", "boulangerie-martin.fr", "salon.paris"),
            extractor.normalized(text),
        )
    }

    @Test
    fun `the same site is kept once`() =
        assertEquals(listOf("exemple.fr"), extractor.normalized("exemple.fr\nwww.exemple.fr\nhttps://exemple.fr/"))

    @Test
    fun `ignores the domain of an email even when it is damaged`() =
        extractor.assertNothingIn(
            "contact@exemple.fr",
            "contact @exemple.fr",
            "contact@ exemple.fr",
            "contact @ exemple.fr",
            "contact.pro@exemple.fr",
            "éric@exemple.fr",
            "Mail:marie.info@exemple.fr",
        )

    @Test
    fun `reads the site next to an email`() =
        assertEquals(listOf("www.exemple.fr"), extractor.raw("contact@exemple.fr - www.exemple.fr"))

    @Test
    fun `ignores doubtful domains and social networks`() =
        extractor.assertNothingIn(
            "S.A.R.L. Martin",
            "M.Dupont",
            "Ouvert le midi.Fermé le lundi",
            "www.exemple.corn",
            "wwww.exemple.fr",
            "vvww.exemple.fr",
            "www.évasion.fr",
            "www.facebook.com/martin",
            "12.50",
        )
}
