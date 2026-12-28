package com.iscan.core.database

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.FieldRef
import com.iscan.core.model.Organization
import com.iscan.core.model.SearchScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import kotlin.time.measureTimedValue

private const val TAG = "SearchTest"

@RunWith(AndroidJUnit4::class)
class SearchTest {
    @get:Rule
    internal val db = DatabaseRule()
    private val reading get() = db.reading

    @Test
    fun ignoresCaseAccentsAndTheEndOfWords() =
        runTest {
            val card = db.scan(db.category("carte").id, "a", "b")
            reading.read(card, "Hôtel Cœur d'Été\n01.23.45.67.89", "contact@hotel.fr")

            listOf(
                "hotel",
                "HÔTEL cœ",
                "coeur ete",
                "carte-001",
                "001",
                "contact@hot",
                "hotel contact",
                "0123456789",
                "01 23 45 67 89",
                "+33123456789",
            ).forEach { assertEquals(it, listOf("carte-001"), reading.find(it)) }
            listOf("motel", "hotel absent", "*", "\"", "tel").forEach {
                assertEquals(it, emptyList<String>(), reading.find(it))
            }
            listOf("\"hotel", "hotel*", "(hotel)", "hotel'", "-hotel", "hotel:").forEach {
                assertEquals(it, listOf("carte-001"), reading.find(it))
            }
            assertEquals(listOf("carte-001"), reading.find("  "))
        }

    @Test
    fun searchesInOneKindOfInformation() =
        runTest {
            val card = db.scan(db.category("carte").id, "a")
            reading.read(card, "Hall quatre\n01 23 45 67 89\ncontact@bois.fr")
            reading.values.addValue(card.id, null, FieldRef.Company, "Martin").value()

            val found =
                listOf("martin", "0123456789", "contact@bois", "quatre", "carte-001").associateWith { query ->
                    SearchScope.entries.filter { reading.find(query, it).isNotEmpty() }
                }

            val everywhere = SearchScope.EVERYTHING
            assertEquals(listOf(everywhere, SearchScope.COMPANY), found["martin"])
            assertEquals(listOf(everywhere, SearchScope.CONTACT), found["0123456789"])
            assertEquals(listOf(everywhere, SearchScope.CONTACT, SearchScope.TEXT), found["contact@bois"])
            assertEquals(listOf(everywhere, SearchScope.TEXT), found["quatre"])
            assertEquals(listOf(everywhere), found["carte-001"])
        }

    @Test
    fun findsWhatTheUserCorrected() =
        runTest {
            val card = db.scan(db.category("carte").id, "a")
            reading.read(card, "B0ulangerie")
            val image =
                card.parts
                    .single()
                    .images
                    .single()
                    .id

            reading.values.addValue(card.id, null, FieldRef.Company, "Martin").value()
            reading.values.addValue(card.id, null, FieldRef.Free("Hall"), "Quatre").value()
            reading.contents.correctText(image, "Fournil").value()

            listOf("martin", "quatre", "hall", "fournil").forEach {
                assertEquals(it, listOf("carte-001"), reading.find(it))
            }
            assertEquals(emptyList<String>(), reading.find("b0ulangerie"))
        }

    @Test
    fun findsWordsOfDifferentPagesAndForgetsDeletedOnes() =
        runTest {
            val book = db.scan(db.category("livre").id, "a", "b")
            reading.read(book, "Alpha", "Beta")
            reading.contents.setLabel(book.id, "Salon").value()

            assertEquals(listOf("livre-001"), reading.find("alpha beta salon"))
            db.documents.deletePart(book.parts.last().id).value()
            assertEquals(emptyList<String>(), reading.find("beta"))
            db.documents.changeCategory(setOf(book.id), db.category("carte").id).value()
            assertEquals(listOf("carte-001"), reading.find("alpha carte"))
            db.documents.delete(setOf(book.id)).value()
            assertEquals(emptyList<String>(), reading.find("alpha"))
        }

    @Test
    fun searchesAThousandDocumentsQuickly() =
        runBlocking {
            val card = db.createCategory("Lot", Organization.FACES)
            repeat(1_000) { number ->
                val document = db.scan(card, "a", "b")
                val front = "Entreprise $number\n01 23 45 67 89\n12 rue de la Paix"
                reading.read(document, front, "contact@societe$number.fr")
            }

            // Only reported: the target of 300 ms depends on the phone.
            val (found, first) = measureTimedValue { reading.search.search("entreprise 999").first() }
            val again = measureTime { reading.search.search("contact paix").first() }

            Log.i(TAG, "Search in 1000 documents: first $first, every document matching $again")
            println("SEARCH_1000 first=$first all=$again")
            // The company "Entreprise 999", and the document whose number is 999.
            assertEquals(setOf("lot-999", "lot-1000"), found.map { it.code }.toSet())
            assertTrue("Took $first and $again", first < 5.seconds && again < 5.seconds)
        }
}
