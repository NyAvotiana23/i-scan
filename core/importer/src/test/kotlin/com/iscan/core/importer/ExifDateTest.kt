package com.iscan.core.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.OffsetDateTime
import java.time.ZoneId

class ExifDateTest {
    private val paris = ZoneId.of("Europe/Paris")

    @Test
    fun `the offset of the camera is used when there is one`() {
        assertEquals(
            OffsetDateTime.parse("2026-07-01T10:20:30-05:00"),
            parseExifDate("2026:07:01 10:20:30", "-05:00", paris),
        )
    }

    @Test
    fun `without a valid offset the zone of the phone is used`() {
        val expected = OffsetDateTime.parse("2026-07-01T10:20:30+02:00")
        assertEquals(expected, parseExifDate("2026:07:01 10:20:30", null, paris))
        assertEquals(expected, parseExifDate("2026:07:01 10:20:30", "?", paris))
    }

    @Test
    fun `a date that does not exist is ignored`() {
        assertNull(parseExifDate("0000:00:00 00:00:00", null, paris))
        assertNull(parseExifDate("", null, paris))
    }
}
