package com.iscan.core.database

import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.CorrectionError
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.CustomFieldError
import com.iscan.core.model.FieldRef
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A full phone refuses a correction with a reason, and loses nothing of what was saved. */
@RunWith(AndroidJUnit4::class)
class FullPhoneTest {
    @get:Rule
    internal val db = DatabaseRule()
    private val reading get() = db.reading

    @Test
    fun everyKindOfWritingTellsThatThePhoneIsFull() =
        runTest {
            val card = db.scan(db.category("carte").id, "a")
            reading.read(card, "Alpha")
            val image =
                card.parts
                    .single()
                    .images
                    .single()
                    .id
            // Longer than the free pages left in the file.
            val long = "x".repeat(1_000_000)
            db.database.useWriterConnection { it.executeSQL("PRAGMA max_page_count = 1") }

            val full = StorageError.NOT_ENOUGH_SPACE
            val refusedCorrection = Outcome.Failure(CorrectionError.Storage(full))
            assertEquals(refusedCorrection, reading.contents.correctText(image, long))
            assertEquals(refusedCorrection, reading.values.addValue(card.id, null, FieldRef.Company, long))
            assertEquals(Outcome.Failure(full), reading.drafts.save(card.id, "company", long))
            val keywords = CustomFieldDefinition.Keywords(listOf(long))
            assertEquals(Outcome.Failure(CustomFieldError.Storage(full)), reading.fields.create("Stand", keywords))

            assertEquals("Alpha", db.document(card.id).label)
            assertEquals(emptyMap<String, String>(), reading.drafts.load(card.id))
        }
}
