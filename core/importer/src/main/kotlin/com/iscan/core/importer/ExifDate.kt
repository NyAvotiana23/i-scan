package com.iscan.core.importer

import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val EXIF_DATE = DateTimeFormatter.ofPattern("uuuu:MM:dd HH:mm:ss")

/** Reads an EXIF date, in [zone] when the camera did not save an offset; null if it is not a real date. */
internal fun parseExifDate(
    date: String,
    offset: String?,
    zone: ZoneId,
): OffsetDateTime? {
    val local = orNull { LocalDateTime.parse(date.trim(), EXIF_DATE) } ?: return null
    return offset?.let { orNull { local.atOffset(ZoneOffset.of(it.trim())) } }
        ?: local.atZone(zone).toOffsetDateTime()
}

/** Cameras without a clock write dates such as `0000:00:00 00:00:00`: this is not worth a message. */
private inline fun <T> orNull(parse: () -> T): T? =
    try {
        parse()
    } catch (expected: DateTimeException) {
        null
    }
