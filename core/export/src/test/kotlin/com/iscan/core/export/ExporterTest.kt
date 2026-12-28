package com.iscan.core.export

import com.iscan.core.model.ExportContent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.emptyFlow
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
import java.time.LocalDate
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
        assertEquals(
            listOf("""["Clients","Salons › Lyon"]""", "[]"),
            index.getValue("documents").jsonArray.map { it.jsonObject["libelles"].toString() },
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
    fun `keeps only the finished lots after a failure`() {
        val broken = image("broken", "x").copy(open = { throw IOException("unreadable") })
        val documents = flowOf(flyer(1), flyer(2).copy(parts = listOf(ExportPart(1, listOf(broken)))))
        assertThrows(IOException::class.java) { export(request(documentsPerLot = 1), summary(2), documents) }
        assertEquals(listOf("export_20261205_143210_tout_lot-001.zip"), names())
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

    @Test(timeout = TIMEOUT_MILLIS)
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
    fun `goes on after the lots of an earlier attempt`() {
        val split = request(documentsPerLot = 1)
        val first = File(folder.root, split.fileName(1)).apply { writeText("finished") }
        val progress = mutableListOf<ExportProgress>()

        val files =
            export(
                split,
                summary(2, imageCount = 2),
                flowOf(flyer(2)),
                FinishedLots(listOf(first), 1),
            ) { progress += it }

        assertEquals((1..2).map { "export_20261205_143210_tout_lot-00$it.zip" }, files.map { it.name })
        assertEquals("finished", first.readText())
        assertEquals(1, unzip(files.last()).keys.count { it.endsWith(".jpg") })
        assertEquals(listOf(ExportProgress(2, 2)), progress)
        // Killed just before saying that it was over: there is nothing left to write.
        assertEquals(files, export(split, summary(2), emptyFlow(), FinishedLots(files, 2)))
    }

    @Test
    fun `fails when a lot cannot be published`() {
        // A folder that is not empty cannot be replaced by a file.
        val obstacle = File(folder.root, "export_20261205_143210_tout_lot-002.zip")
        assertTrue(File(obstacle, "x").mkdirs())
        assertThrows(IOException::class.java) {
            export(request(documentsPerLot = 1), summary(2), flowOf(flyer(1), flyer(2)))
        }
        assertEquals(listOf("export_20261205_143210_tout_lot-001.zip", obstacle.name), names())
    }

    @Test
    fun `deletes what a killed export left`() {
        assertTrue(File(folder.root, "export_20261205_143210_tout.part/lot").mkdirs())
        val files = export(request(), summary(1), flowOf(flyer(1)))
        assertEquals(files.map { it.name }, names())
    }

    @Test
    fun `refuses an export without documents`() {
        ExportContent.entries.forEach { content ->
            assertThrows(IllegalStateException::class.java) { export(request(content), summary(0), emptyFlow()) }
        }
        assertEquals(emptyList<String>(), names())
    }

    @Test
    fun `puts each image of a face in its own folder`() {
        val images = listOf(image("a", "Haut"), image("b", "Bas").copy(number = 2))
        val document = BAKERY.copy(parts = listOf(ExportPart(1, images)))
        val entries = unzip(export(request(), summary(1, imageCount = 2), flowOf(document)).single())
        val face = "flyers/${BAKERY.name}/face-1"
        val expected = listOf("image-1/a.jpg", "image-1/$METADATA_FILE", "image-2/b.jpg", "image-2/$METADATA_FILE")
        assertEquals(expected.map { "$face/$it" }, entries.keys.filter { it.startsWith(face) })
    }

    @Test
    fun `writes the filters to the index`() {
        val filters = ExportFilters("flyers", listOf("flyer"), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5))
        val files = export(request().copy(filters = filters), summary(1), flowOf(flyer(1)))
        val index = Json.parseToJsonElement(unzip(files.single()).getValue("index.json")).jsonObject
        assertEquals(
            """{"portee":"flyers","categories":["flyer"],"du":"2026-12-01","au":"2026-12-05"}""",
            index["filtres"].toString(),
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

    private fun export(
        request: ExportRequest,
        summary: ExportSummary,
        documents: Flow<ExportDocument>,
        finished: FinishedLots = FinishedLots(),
        onProgress: (ExportProgress) -> Unit = {},
    ): List<File> = runBlocking { Exporter(folder.root).export(request, summary, documents, finished, onProgress) }

    private fun names(): List<String> =
        folder.root
            .list()
            .orEmpty()
            .sorted()

    private fun unzip(file: File): Map<String, String> =
        ZipInputStream(file.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() }
        }

    private companion object {
        const val TIMEOUT_MILLIS = 30_000L
        const val MANY_DOCUMENTS = 500
    }
}
