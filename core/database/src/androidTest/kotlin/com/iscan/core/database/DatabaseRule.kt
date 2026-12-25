package com.iscan.core.database

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.Category
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.Document
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import com.iscan.core.storage.openImageStore
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertTrue
import org.junit.rules.ExternalResource
import java.io.File

private const val TEST_DATABASE = "test.db"
private const val FIRST_WIDTH = 20

/** A new database and its repositories, on real files. */
internal class DatabaseRule : ExternalResource() {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val sources = File(context.cacheDir, "test-sources")

    /** An image is recognized by its width, which nothing changes on the way. */
    private val names = mutableListOf<String>()

    lateinit var database: IScanDatabase
        private set
    lateinit var store: InterruptibleImageStore
        private set
    lateinit var recovery: RoomScanRecovery
        private set
    lateinit var categories: RoomCategoryRepository
        private set
    lateinit var documents: RoomDocumentRepository
        private set

    lateinit var imports: RoomImportStore
        private set

    lateinit var reading: ReadingFixture
        private set

    lateinit var exports: RoomExportStore
        private set
    lateinit var prompts: RoomPromptRepository
        private set
    lateinit var presets: RoomExportPresetRepository
        private set
    lateinit var library: RoomLibraryDatabase
        private set
    val settings = FakeSettings()
    val queue = CountingQueue()

    override fun before() {
        deleteFiles()
        open()
    }

    override fun after() {
        database.close()
        deleteFiles()
    }

    private fun deleteFiles() {
        context.deleteDatabase(TEST_DATABASE)
        context.filesDir
            .listFiles()
            .orEmpty()
            .forEach { it.deleteRecursively() }
        sources.deleteRecursively()
    }

    /** Opens the same files again, as after a restart of the application. */
    fun restart() {
        database.close()
        open()
    }

    private fun open() {
        database = openDatabase(context, TEST_DATABASE)
        store = InterruptibleImageStore(openImageStore(context))
        val rules = RulesProvider(database, settings)
        val transaction = ImageTransaction(database, store, rules, queue)
        recovery = RoomScanRecovery(database, store, transaction)
        categories = RoomCategoryRepository(database, store)
        documents = RoomDocumentRepository(database, store, transaction, rules, context)
        imports = RoomImportStore(database, transaction)
        reading = ReadingFixture(database, rules, queue, documents)
        exports = RoomExportStore(database, rules, store)
        prompts = RoomPromptRepository(database, context)
        presets = RoomExportPresetRepository(database)
        library = RoomLibraryDatabase(context, database, settings, store)
    }

    suspend fun category(prefix: String): Category =
        categories.observeAll().first().first { it.settings.prefix == prefix }

    suspend fun createCategory(
        name: String,
        organization: Organization = Organization.FACES,
    ): Long {
        val identifiers = categories.suggestIdentifiers(name)
        return categories
            .create(CategorySettings(name, organization, identifiers.prefix, identifiers.folder))
            .value()
    }

    /** Images on the phone, one per name. */
    fun uris(vararg images: String): List<ImageUri> =
        images.map { name ->
            if (name !in names) names += name
            // A test may have deleted the folder, as Android does with temporary images.
            sources.mkdirs()
            val file = File(sources, "$name.jpg")
            if (!file.exists()) {
                val bitmap = createBitmap(FIRST_WIDTH + names.indexOf(name), FIRST_WIDTH)
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            }
            ImageUri(file.toUri().toString())
        }

    fun deleteSources() = sources.deleteRecursively()

    suspend fun scan(
        categoryId: Long,
        vararg images: String,
    ): Document = document(documents.create(categoryId, uris(*images)).value().documentId)

    suspend fun document(id: Long): Document = checkNotNull(documents.observe(id).first()) { "Document $id not found" }

    /** Names of the images of each part, in order. Fails if a file is missing. */
    fun contentOf(document: Document): List<List<String>> =
        document.parts.map { part ->
            part.images.map {
                assertTrue("Missing file", it.file.exists() && it.thumbnail.exists())
                names[it.widthPx - FIRST_WIDTH]
            }
        }

    fun imageFiles(): List<File> = filesIn("images")

    fun filesIn(folder: String): List<File> = File(context.filesDir, folder).listFiles().orEmpty().toList()
}

internal fun <T> Outcome<T, *>.value(): T {
    assertTrue("Refused: $this", this is Outcome.Success)
    return (this as Outcome.Success).value
}
