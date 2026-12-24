package com.iscan.core.export

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

class ExporterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val reports = setOf("prompt-recherche.txt", "resultats.csv", "resultats.txt", "index.json")
    private val flyerImage = "flyers/${BAKERY.name}/face-1/image-1"
    private val bookPages = listOf("page-001", "page-002").map { "livres/20261205_livre-001_salon/$it/image-1" }

    @Test
    fun `writes the exact tree and valid content`() {
        val progress = mutableListOf<ExportProgress>()
        val files = export(request(), summary(2, imageCount = 3), flowOf(BAKERY, book())) { progress += it }
        assertEquals(listOf("export_20261205_143210_tout.zip"), files.map { it.name })
        val entries = unzip(files.single())

        val images =
            listOf("$flyerImage/${BAKERY_IMAGE.fileName}") +
                bookPages.zip(listOf("livre_page-001.jpg", "livre_page-002.jpg")) { page, name -> "$page/$name" }
        val metadata = (bookPages + flyerImage).map { "$it/meta-data-ocr.json" }
        assertEquals(reports + images + metadata, entries.keys)
        assertEquals("jpeg-1", entries["$flyerImage/${BAKERY_IMAGE.fileName}"])
        assertEquals("Le prompt", entries["prompt-recherche.txt"])
        metadata.forEach { assertTrue(Json.parseToJsonElement(entries.getValue(it)) is JsonObject) }
        assertEquals(4, entries.getValue("resultats.csv").split("\r\n").count { it.isNotEmpty() })
        assertTrue(entries.getValue("resultats.txt").contains("=== livre-001 | 20261205 | salon ==="))
        assertEquals((1..3).map { ExportProgress(it, 3) }, progress)

        val index = Json.parseToJsonElement(entries.getValue("index.json")).jsonObject
        assertEquals("""{"portee":"tout","categories":[],"du":null,"au":null}""", index["filtres"].toString())
        assertEquals(
            """[{"nom":"Flyer","prefixe":"flyer","organisation":"FACES","dossier":"flyers","nombre_max_faces":2},""" +
                """{"nom":"Livre de salon","prefixe":"livre","organisation":"PAGES","dossier":"livres",""" +
                """"nombre_max_faces":null}]""",
            index["categories"].toString(),
        )
        val paths = index.getValue("documents").jsonArray.flatMap { it.jsonObject.getValue("images") as JsonArray }
        assertEquals(
            images,
            paths.map {
                it.jsonObject
                    .getValue("fichier")
                    .jsonPrimitive.content
            },
        )
    }

    @Test
    fun `leaves the images out`() {
        val files = export(request(ExportContent.ZIP_WITHOUT_IMAGES), summary(1), flowOf(BAKERY))
        assertEquals(reports + "$flyerImage/meta-data-ocr.json", unzip(files.single()).keys)
    }

    @Test
    fun `writes a CSV or a TXT alone`() {
        val csv = export(request(ExportContent.CSV), summary(2, 3), flowOf(BAKERY, book())).single()
        assertEquals("export_20261205_143210_tout.csv", csv.name)
        assertEquals(listOf(0xEF, 0xBB, 0xBF), csv.readBytes().take(3).map { it.toInt() and 0xFF })
        val txt = export(request(ExportContent.TXT), summary(2, 3), flowOf(BAKERY, book())).single()
        assertEquals("export_20261205_143210_tout.txt", txt.name)
        assertTrue(txt.readText().startsWith("=== flyer-001 |"))
    }

    @Test
    fun `splits into lots without cutting a document`() {
        val files = export(request(documentsPerLot = 2), summary(5), (1..5).map { flyer(it) }.asFlow())
        val expected = (1..3).map { "export_20261205_143210_tout_lot-00$it.zip" }
        assertEquals(expected, files.map { it.name })
        val documents =
            files.map { file ->
                val index = Json.parseToJsonElement(unzip(file).getValue("index.json")).jsonObject
                index.getValue("documents").jsonArray.map {
                    it.jsonObject
                        .getValue("numero")
                        .jsonPrimitive.content
                }
            }
        assertEquals(listOf(listOf("1", "2"), listOf("3", "4"), listOf("5")), documents)
        assertEquals(3, lotCount(5, 2))
        assertEquals(1, lotCount(2, 2))
    }

    @Test
    fun `deletes every file after a failure, even in a later lot`() {
        val broken = image("broken", "x").copy(open = { throw IOException("unreadable") })
        val documents = flowOf(flyer(1), flyer(2).copy(parts = listOf(ExportPart(1, listOf(broken)))))
        assertThrows(IOException::class.java) { export(request(documentsPerLot = 1), summary(2), documents) }
        assertEquals(
            emptyList<File>(),
            folder.root
                .listFiles()
                .orEmpty()
                .toList(),
        )
    }

    @Test
    fun `deletes every file after a cancellation`() =
        runBlocking {
            val started = CompletableDeferred<Unit>()
            val documents =
                flow {
                    emit(flyer(1))
                    started.complete(Unit)
                    awaitCancellation()
                }
            val job = launch { Exporter(folder.root).export(request(), summary(2), documents) }
            started.await()
            job.cancelAndJoin()
            assertEquals(
                emptyList<File>(),
                folder.root
                    .listFiles()
                    .orEmpty()
                    .toList(),
            )
        }

    @Test
    fun `stops in the middle of an image`() =
        runBlocking {
            val started = CompletableDeferred<Unit>()
            // Never ends: only a cancellation check inside the copy can stop it.
            val endless =
                object : InputStream() {
                    override fun read(): Int = 0

                    override fun read(
                        buffer: ByteArray,
                        offset: Int,
                        length: Int,
                    ): Int = 1.also { started.complete(Unit) }
                }
            val document =
                flyer(
                    1,
                ).copy(parts = listOf(ExportPart(1, listOf(image("a", "a").copy(open = { endless })))))
            val job = launch { Exporter(folder.root).export(request(), summary(1), flowOf(document)) }
            started.await()
            job.cancelAndJoin()
            assertEquals(
                emptyList<File>(),
                folder.root
                    .listFiles()
                    .orEmpty()
                    .toList(),
            )
        }

    @Test
    fun `does not keep the documents in memory`() {
        // Together the documents weigh twice the heap: keeping them would end in an OutOfMemoryError.
        val ballastBytes = (Runtime.getRuntime().maxMemory() / MANY_DOCUMENTS * 2).toInt()
        val documents =
            flow {
                repeat(MANY_DOCUMENTS) { index ->
                    val ballast = ByteArray(ballastBytes)
                    val image = image("flyer-$index", "Texte $index").copy(open = { ballast.inputStream() })
                    emit(flyer(index).copy(parts = listOf(ExportPart(1, listOf(image)))))
                }
            }
        val files = export(request(ExportContent.ZIP_WITHOUT_IMAGES), summary(MANY_DOCUMENTS), documents)
        assertEquals(reports.size + MANY_DOCUMENTS, unzip(files.single()).size)
    }

    @Test
    fun `estimates the size of an export`() {
        val summary = ExportSummary(10, 2, 20, imageBytes = 1_000_000, textBytes = 5_000)
        assertEquals(10_000L, summary.estimateSize(ExportContent.CSV))
        assertEquals(40_000L, summary.estimateSize(ExportContent.ZIP_WITHOUT_IMAGES))
        assertEquals(1_040_000L, summary.estimateSize(ExportContent.FULL_ZIP))
    }

    @Test
    fun `refuses names that leave the export folder`() {
        listOf("../x", "a/b", "..", "", "a\\b").forEach { name ->
            assertThrows(name, IllegalArgumentException::class.java) { BAKERY.copy(name = name) }
        }
    }

    private fun export(
        request: ExportRequest,
        summary: ExportSummary,
        documents: Flow<ExportDocument>,
        onProgress: (ExportProgress) -> Unit = {},
    ): List<File> = runBlocking { Exporter(folder.root).export(request, summary, documents, onProgress) }

    private fun unzip(file: File): Map<String, String> =
        ZipInputStream(file.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() }
        }

    private companion object {
        const val MANY_DOCUMENTS = 500
    }
}
