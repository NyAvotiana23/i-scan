package com.iscan.core.export

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class DefaultPromptTest {
    /** `prompt-section-8.txt` is the text of the specification, before section 15 added its rule. */
    @Test
    fun `ships the prompt of the specification with the rule about corrections`() {
        val specification = checkNotNull(javaClass.getResource("/prompt-section-8.txt")).readText()
        val rule =
            "- Les valeurs corrigées manuellement sont plus fiables que le texte OCR. " +
                "Une entreprise marquée \"à vérifier\" doit être confirmée.\n"
        val nextSection = "\nRésultat attendu :"
        assertEquals(
            specification.replace(nextSection, rule + nextSection),
            File("src/main/res/raw/export_default_prompt.txt").readText(),
        )
    }
}
