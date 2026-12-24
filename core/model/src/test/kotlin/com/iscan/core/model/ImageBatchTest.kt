package com.iscan.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ImageBatchTest {
    /** A new version of the application must still read a batch written by the previous one. */
    @Test
    fun theFileFormatIsStable() {
        val batch =
            ImageBatch(
                id = BatchId("a-1"),
                createdAtMillis = 3,
                change = BatchChange.NewDocument(categoryId = 2, zoneId = "Europe/Paris"),
                source = DocumentSource.SCAN,
                images = listOf(BatchImage(uri = "file:///a", name = "b.jpg")),
            )
        val json =
            """{"id":"a-1","createdAtMillis":3,"change":{"type":"new_document","categoryId":2,""" +
                """"zoneId":"Europe/Paris"},"source":"SCAN","images":[{"uri":"file:///a","name":"b.jpg"}]}"""

        assertEquals(json, Json.encodeToString(batch))
        assertEquals(batch, Json.decodeFromString<ImageBatch>(json))
    }

    @Test
    fun anIdentifierCannotLeaveItsFolder() {
        listOf("", "..", "a/b", "a".repeat(65)).forEach {
            assertThrows(IllegalArgumentException::class.java) { BatchId(it) }
        }
    }
}
