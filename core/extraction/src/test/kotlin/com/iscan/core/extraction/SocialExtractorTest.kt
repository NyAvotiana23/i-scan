package com.iscan.core.extraction

import org.junit.Assert.assertEquals
import org.junit.Test

class SocialExtractorTest {
    private val extractor = SocialExtractor()

    @Test
    fun `reads links`() {
        val text = "www.facebook.com/BoulangerieMartin\nhttps://fr.linkedin.com/company/dupont/\ntiktok.com/@martin"
        assertEquals(
            listOf(
                "www.facebook.com/BoulangerieMartin",
                "https://fr.linkedin.com/company/dupont/",
                "tiktok.com/@martin",
            ),
            extractor.raw(text),
        )
        assertEquals("facebook.com/boulangeriemartin", extractor.normalized(text).first())
    }

    @Test
    fun `reads identifiers`() {
        assertEquals(listOf("Instagram : @boulange_martin"), extractor.raw("Instagram : @boulange_martin"))
        assertEquals(listOf("instagram.com/boulange.martin"), extractor.normalized("Insta: boulange.martin"))
        assertEquals(listOf("tiktok.com/@martin"), extractor.normalized("Tik Tok @Martin"))
        assertEquals(listOf("@boulange_martin"), extractor.raw("Suivez-nous @boulange_martin !"))
    }

    @Test
    fun `ignores names, home pages and emails`() =
        extractor.assertNothingIn(
            "Retrouvez-nous sur facebook.com",
            "Facebook : Martin",
            "Instagram Boulangerie Martin",
            "contact@exemple.fr",
            "contact @exemple.fr",
            "netflix.com/fr",
            "@ 12",
        )
}
