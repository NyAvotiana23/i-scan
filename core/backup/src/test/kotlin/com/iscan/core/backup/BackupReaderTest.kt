package com.iscan.core.backup

import com.iscan.core.model.BackupError
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val PLENTY = Long.MAX_VALUE

/** A backup comes back as it was, and a hostile file never writes outside of its folder. */
class BackupReaderTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var library: File
    private lateinit var target: File
    private val database = ByteArray(300_000) { (it % 97).toByte() }

    @Before
    fun prepare() {
        library = temporary.newFolder("library")
        target = temporary.newFolder("restore", "new")
        File(library, "live.db").writeBytes(database)
        File(library, "live.preferences_pb").writeText("settings")
        listOf("a.jpg", "b.jpg").forEach {
            File(library, it).writeText("image $it")
            File(library, "small-$it").writeText("thumbnail $it")
        }
    }

    private fun manifest(files: List<BackupFile> = emptyList()) =
        BackupManifest(FORMAT_VERSION, schema = 4, "1.0.0", createdAtMillis = 5, documentCount = 2, files)

    private fun backup(progress: (Float) -> Unit = {}): ByteArray {
        val bytes = ByteArrayOutputStream()
        val source =
            BackupSource(
                database = File(library, "live.db"),
                settings = File(library, "live.preferences_pb"),
                images = listOf("a.jpg", "b.jpg", "lost.jpg").map { File(library, it) },
                thumbnails = emptyList(),
                manifest = manifest(),
            )
        runBlocking { BackupWriter(bytes, progress).write(source) }
        return bytes.toByteArray()
    }

    /** Writes the entries as they are, with a manifest that describes them unless told otherwise. */
    private fun zip(
        vararg entries: Pair<String, ByteArray>,
        manifest: BackupManifest? = manifest(entries.map { (name, content) -> describe(name, content) }),
    ): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            val all = entries.toList() + listOfNotNull(manifest?.let { MANIFEST_ENTRY to it.toBytes() })
            all.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun BackupManifest.toBytes() = manifestJson.encodeToString(this).toByteArray()

    private fun describe(
        name: String,
        content: ByteArray,
    ): BackupFile {
        val digest = MessageDigest.getInstance("SHA-256").digest(content)
        return BackupFile(name, content.size.toLong(), digest.joinToString("") { "%02x".format(it) })
    }

    private fun extract(
        bytes: ByteArray,
        freeBytes: Long = PLENTY,
    ): BackupManifest = runBlocking { BackupReader(target, { freeBytes }).extract(bytes.inputStream()) }

    private fun errorOf(
        bytes: ByteArray,
        freeBytes: Long = PLENTY,
    ): BackupError? {
        target.deleteRecursively()
        target.mkdirs()
        val before = outside()
        val failure = runCatching { extract(bytes, freeBytes) }.exceptionOrNull()
        assertEquals("Written outside", before, outside())
        if (failure != null && failure !is RefusedBackupException) throw failure
        return (failure as? RefusedBackupException)?.error
    }

    /** Every file of the test except those of the target. */
    private fun outside(): Set<String> =
        temporary.root
            .walk()
            .onEnter { it != target }
            .map { it.path }
            .toSet()

    @Test
    fun `a backup comes back as it was`() {
        val progress = mutableListOf<Float>()

        val manifest = extract(backup(progress::add))

        assertArrayEquals(database, File(target, DATABASE_ENTRY).readBytes())
        assertEquals("settings", File(target, SETTINGS_FILE).readText())
        assertEquals("image a.jpg", File(target, "$IMAGES/a.jpg").readText())
        assertEquals("image b.jpg", File(target, "$IMAGES/b.jpg").readText())
        assertEquals(listOf("lost.jpg"), manifest.missingImages)
        assertEquals(2, manifest.documentCount)
        assertEquals(progress.sorted(), progress)
        assertEquals(1f, progress.last())
    }

    @Test
    fun `a file cut anywhere is refused`() {
        val bytes = zip(DATABASE_ENTRY to ByteArray(40) { it.toByte() }, "$IMAGES/a.jpg" to byteArrayOf(1, 2))
        val manifestEnd = String(bytes, Charsets.ISO_8859_1).indexOf("PK\u0001\u0002")

        // After the manifest, only an index that is not used is missing.
        (0 until manifestEnd).forEach { size ->
            assertTrue("$size of ${bytes.size}", errorOf(bytes.copyOf(size)) != null)
        }
    }

    @Test
    fun `a file changed since it was written is refused`() {
        val bytes = backup()
        val position = String(bytes, Charsets.ISO_8859_1).indexOf("image a.jpg")
        bytes[position] = 'I'.code.toByte()

        assertEquals(BackupError.DAMAGED, errorOf(bytes))
    }

    @Test
    fun `names that are not those of a backup are refused`() {
        listOf(
            "../databases/i-scan.db",
            "$IMAGES/../../evil.jpg",
            "/data/evil.jpg",
            "$IMAGES\\..\\evil.jpg",
            "$IMAGES/sub/evil.jpg",
            "$IMAGES/",
            "$IMAGES/a.png",
            "$IMAGES/.jpg",
            "$IMAGES/a.jpg\u0000",
            "export.json",
            "",
        ).forEach { name ->
            val error = errorOf(zip(DATABASE_ENTRY to database, name to byteArrayOf(1)))
            assertEquals("« $name »", BackupError.DAMAGED, error)
        }
    }

    @Test
    fun `two files of the same name are refused`() {
        val bytes =
            zip(DATABASE_ENTRY to database, "$IMAGES/a.jpg" to byteArrayOf(1), "$IMAGES/b.jpg" to byteArrayOf(1))
        val text = String(bytes, Charsets.ISO_8859_1).replace("$IMAGES/b.jpg", "$IMAGES/a.jpg")

        assertEquals(BackupError.DAMAGED, errorOf(text.toByteArray(Charsets.ISO_8859_1)))
    }

    @Test
    fun `a file made to fill the phone is stopped early`() {
        val zeros = ByteArray(64 * 1024 * 1024)

        assertEquals(BackupError.DAMAGED, errorOf(zip(DATABASE_ENTRY to zeros)))
        val written = target.walk().filter { it.isFile }.sumOf { it.length() }
        assertTrue("$written", written < zeros.size / 2)
        assertEquals(
            BackupError.DAMAGED,
            errorOf(zip(DATABASE_ENTRY to database, MANIFEST_ENTRY to zeros, manifest = null)),
        )
        assertEquals(BackupError.DAMAGED, errorOf(zip(DATABASE_ENTRY to database, SETTINGS_ENTRY to zeros)))
    }

    @Test
    fun `the free space is watched during the copy`() {
        assertEquals(BackupError.NOT_ENOUGH_SPACE, errorOf(backup(), freeBytes = RESERVED_BYTES - 1))
    }

    @Test
    fun `the manifest must describe exactly the content`() {
        val image = "$IMAGES/a.jpg" to byteArrayOf(1)
        val files = listOf(describe(DATABASE_ENTRY, database), describe(image.first, image.second))
        val wrongSize = files.map { it.copy(size = it.size + 1) }
        val wrongHash = files.map { it.copy(sha256 = "0".repeat(64)) }

        listOf(
            files.take(1),
            files + files,
            files + files[1].copy(path = "$IMAGES/c.jpg"),
            wrongSize,
            wrongHash,
        ).forEach {
            val error = errorOf(zip(DATABASE_ENTRY to database, image, manifest = manifest(it)))
            assertEquals("$it", BackupError.DAMAGED, error)
        }
        assertEquals(null, errorOf(zip(DATABASE_ENTRY to database, image, manifest = manifest(files))))
    }

    /** The database is accepted with these names: deleting the document would delete the file. */
    @Test
    fun `a lost image cannot have the path of another file`() {
        val described = manifest(listOf(describe(DATABASE_ENTRY, database)))

        val error =
            errorOf(
                zip(
                    DATABASE_ENTRY to database,
                    manifest = described.copy(missingImages = listOf("../../databases/i-scan.db")),
                ),
            )

        assertEquals(BackupError.DAMAGED, error)
    }

    @Test
    fun `nothing can follow the manifest`() {
        val manifest = MANIFEST_ENTRY to manifest(listOf(describe(DATABASE_ENTRY, database))).toBytes()

        val bytes = zip(DATABASE_ENTRY to database, manifest, "$IMAGES/a.jpg" to byteArrayOf(1), manifest = null)

        assertEquals(BackupError.DAMAGED, errorOf(bytes))
    }

    @Test
    fun `other files are recognized as such`() {
        assertEquals(BackupError.NOT_A_BACKUP, errorOf("Not a ZIP".toByteArray()))
        assertEquals(BackupError.NOT_A_BACKUP, errorOf(ByteArray(0)))
        assertEquals(BackupError.NOT_A_BACKUP, errorOf(zip("cartes/carte-001/image.jpg" to byteArrayOf(1))))
        val later = manifest(listOf(describe(DATABASE_ENTRY, database))).copy(format = FORMAT_VERSION + 1)
        assertEquals(BackupError.TOO_RECENT, errorOf(zip(DATABASE_ENTRY to database, manifest = later)))
    }
}
