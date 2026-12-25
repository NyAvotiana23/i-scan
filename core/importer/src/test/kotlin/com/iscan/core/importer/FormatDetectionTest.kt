package com.iscan.core.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormatDetectionTest {
    private fun detect(header: String): ImportFormat? = detectFormat(header.toByteArray(Charsets.ISO_8859_1))

    private fun box(
        major: String,
        vararg compatible: String,
    ): String {
        val length = 16 + compatible.size * 4
        return "\u0000\u0000\u0000${length.toChar()}ftyp$major\u0000\u0000\u0000\u0000${compatible.joinToString("")}"
    }

    @Test
    fun `formats are found in the content`() {
        assertEquals(ImportFormat.JPEG, detect("\u00FF\u00D8\u00FF\u00E0"))
        assertEquals(ImportFormat.PNG, detect("\u0089PNG\r\n\u001A\n...."))
        assertEquals(ImportFormat.WEBP, detect("RIFF\u0001\u0002\u0003\u0004WEBPVP8 "))
        assertEquals(ImportFormat.PDF, detect("%PDF-1.7"))
        assertEquals(ImportFormat.PDF, detect("\r\nsome bytes before %PDF-1.4"))
    }

    @Test
    fun `heic is told apart from the formats that share its container`() {
        assertEquals(ImportFormat.HEIC, detect(box("heic", "mif1")))
        assertEquals(ImportFormat.HEIC, detect(box("mif1", "mif1", "heic") + "\u0000\u0000meta"))
        assertNull(detect(box("avif", "mif1", "miaf")))
        assertNull(detect(box("isom", "mp42")))
        // The brand must be in the list, not in what follows.
        assertNull(detect(box("isom", "mp42") + "heic"))
    }

    @Test
    fun `other contents are refused`() {
        assertNull(detect(""))
        assertNull(detect("GIF89a"))
        assertNull(detect("RIFF\u0001\u0002\u0003\u0004WAVE"))
        assertNull(detect("\u0000\u0000\u0000\u0010ftyp"))
    }
}
