package com.iscan.core.database

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.Category
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.Document
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertTrue
import org.junit.rules.ExternalResource
import java.io.File

private const val TEST_DATABASE = "test.db"

/** A new database and its repositories, on real files. */
internal class DatabaseRule : ExternalResource() {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, "test-images")

    lateinit var database: IScanDatabase
        private set
    lateinit var store: TestImageStore
        private set
    lateinit var transaction: ImageTransaction
        private set
    lateinit var categories: RoomCategoryRepository
        private set
    lateinit var documents: RoomDocumentRepository
        private set

    override fun before() {
        context.deleteDatabase(TEST_DATABASE)
        root.deleteRecursively()
        store = TestImageStore(root)
        open()
    }

    override fun after() {
        database.close()
        context.deleteDatabase(TEST_DATABASE)
        root.deleteRecursively()
    }

    /** Opens the same files again, as after a restart of the application. */
    fun restart() {
        database.close()
        open()
    }

    private fun open() {
        database = openDatabase(context, TEST_DATABASE)
        transaction = ImageTransaction(database, store)
        categories = RoomCategoryRepository(database)
        documents = RoomDocumentRepository(database, store, transaction)
    }

    suspend fun category(prefix: String): Category =
        categories.observeAll().first().first {
            it.settings.prefix ==
                prefix
        }

    suspend fun createCategory(
        name: String,
        organization: Organization = Organization.FACES,
        maxFaces: Int = 2,
    ): Long {
        val identifiers = categories.suggestIdentifiers(name)
        val settings =
            CategorySettings(name, organization, identifiers.prefix, identifiers.folder, maxFaces = maxFaces)
        return categories.create(settings).value()
    }

    /** Creates a document whose images are named after [images]. */
    suspend fun scan(
        categoryId: Long,
        vararg images: String,
    ): Document = document(documents.create(categoryId, uris(*images)).value())

    suspend fun document(id: Long): Document = checkNotNull(documents.observe(id).first()) { "Document $id not found" }

    /** Images of each part, in order, by the name they were scanned with. */
    fun contentOf(document: Document): List<List<String>> =
        document.parts.map { part -> store.origins(part.images.map { it.file.name }) }
}

internal fun uris(vararg images: String): List<ImageUri> = images.map(::ImageUri)

internal fun <T> Outcome<T, *>.value(): T {
    assertTrue("Refused: $this", this is Outcome.Success)
    return (this as Outcome.Success).value
}
