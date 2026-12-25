package com.iscan.core.backup

import com.iscan.core.backup.LibrarySwap.Step
import com.iscan.core.model.LibraryDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** Stands for the end of the process: nothing after it runs. */
private class Killed : Error("Killed")

private const val NEVER = Int.MAX_VALUE

/** Whatever the moment of a cut, the phone holds the former library or the new one, never a part of each. */
class LibrarySwapTest {
    @get:Rule
    val temporary = TemporaryFolder()

    /** With an unfinished transaction and unfinished work, but no settings: they were never changed. */
    private val former =
        mapOf(
            "databases/i-scan.db" to "former database",
            "databases/i-scan.db-journal" to "former journal",
            "files/images/a.jpg" to "former image",
            "files/images/b.jpg" to "former image",
            "files/thumbnails/a.jpg" to "former thumbnail",
            "files/staging/batch/manifest.json" to "former batch",
            "files/export.json" to "former export",
        )
    private val restored =
        mapOf(
            "databases/i-scan.db" to "restored database",
            "files/images/a.jpg" to "restored image",
            "files/datastore/settings.preferences_pb" to "restored settings",
        )

    private inner class Phone(
        name: String,
    ) {
        private val root = temporary.newFolder(name)
        private val databases = File(root, "databases")
        private val files = File(root, "files")
        private val live =
            listOf("i-scan.db", "i-scan.db-journal").associateWith { File(databases, it) } +
                listOf(IMAGES, THUMBNAILS, "staging", "export.json", "datastore").associateWith { File(files, it) }

        init {
            former.forEach { (path, text) -> File(root, path).write(text) }
            restored.forEach { (path, text) -> File(files, "restore/new/${path.substringAfter('/')}").write(text) }
        }

        private fun File.write(text: String) {
            parentFile?.mkdirs()
            writeText(text)
        }

        /** Runs until the change number [cut] on the disk. Returns false if it was cut. */
        fun run(
            cut: Int,
            block: LibrarySwap.() -> Unit,
        ): Boolean {
            var changes = 0
            return run({ if (changes++ == cut) throw Killed() }, block)
        }

        private fun run(
            beforeChange: () -> Unit,
            block: LibrarySwap.() -> Unit,
        ): Boolean {
            val swap = LibrarySwap(live, File(files, "restore"), beforeChange)
            return try {
                swap.block()
                true
            } catch (_: Killed) {
                false
            }
        }

        /** The phone refuses [refused] changes, after having accepted [accepted]. Returns false if it stopped. */
        fun runFull(
            accepted: Int,
            refused: Int,
            block: LibrarySwap.() -> Unit,
        ): Boolean {
            var changes = 0
            return try {
                run({ if (changes++ in accepted until accepted + refused) throw IOException("Full") }, block)
            } catch (_: IOException) {
                false
            }
        }

        fun delete(path: String) = assertTrue(File(root, path).deleteRecursively())

        /** Every file, without those of the replacement. */
        fun library(): Map<String, String> =
            root
                .walk()
                .onEnter { it.name != "restore" }
                .filter { it.isFile }
                .associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }

        fun leftovers(): List<File> = File(files, "restore").walk().filter { it.isFile }.toList()
    }

    /** Opens the library, or fails as it would with one that does not work. */
    private class FakeLibrary(
        private val opens: Boolean,
    ) : LibraryDatabase {
        override val schemaVersion = 1

        override suspend fun copyTo(target: File) = error("Not expected")

        override suspend fun adopt(
            file: File,
            version: Int,
        ) = error("Not expected")

        override suspend fun checkOpening() = check(opens) { "Not a library" }
    }

    /** What the application does when it starts, until [onUse] when the screens can use the library. */
    private fun LibrarySwap.start(
        opens: Boolean,
        onUse: () -> Unit = {},
    ) {
        finish()
        var isRestarted = false
        val opening = RestoredLibraryOpening(FakeLibrary(opens), this) { isRestarted = true }
        runBlocking { opening.open() }
        if (isRestarted) return start(opens, onUse)
        onUse()
        when (step()) {
            Step.OPENED, Step.REVERTED -> clear()
            Step.REQUESTED -> abandon()
            else -> Unit
        }
    }

    @Test
    fun `the new library takes the place of the former one`() {
        val phone = Phone("phone")

        assertTrue(phone.run(NEVER) { request() })
        assertEquals("Nothing moves before the restart", former, phone.library())
        assertTrue(phone.run(NEVER) { start(opens = true) })

        assertEquals(restored, phone.library())
        assertEquals(emptyList<File>(), phone.leftovers())
    }

    @Test
    fun `a library that does not open gives way to the former one`() {
        val phone = Phone("phone")

        phone.run(NEVER) { request() }
        phone.run(NEVER) { start(opens = false) }

        assertEquals(former, phone.library())
        assertEquals(emptyList<File>(), phone.leftovers())
    }

    @Test
    fun `the former library stays until the new one has been opened`() {
        val phone = Phone("phone")

        phone.run(NEVER) { request() }
        phone.run(NEVER) { advance() }
        assertEquals(restored, phone.library())
        assertEquals(former.size, phone.leftovers().count { "former" in it.readText() })

        // The application did not survive the opening.
        phone.run(NEVER) { mark(Step.OPENING) }
        phone.run(NEVER) { start(opens = true) }
        assertEquals(former, phone.library())
    }

    @Test
    fun `a cut at any moment leaves a whole library`() {
        listOf(true, false).forEach { opens ->
            var cut = 0
            var isFinished = false
            while (!isFinished) {
                val phone = Phone("$opens-$cut")
                isFinished =
                    phone.run(cut) {
                        request()
                        start(opens)
                    }
                phone.checkNextStart(opens, "Cut $cut, opens $opens")
                cut++
            }
            assertTrue("Only $cut cuts", cut > former.size)
        }
    }

    @Test
    fun `two cuts in a row leave a whole library`() {
        listOf(true, false).forEach { opens ->
            // Starts after the request: a cut before it leaves nothing to do.
            generateSequence(1) { it + 1 }.takeWhile { first -> !isFinishedAfterCuts(first, opens) }.count()
        }
    }

    /** Tries every second cut. Returns true if there was nothing left to cut at [first]. */
    private fun isFinishedAfterCuts(
        first: Int,
        opens: Boolean,
    ): Boolean {
        var second = 0
        while (true) {
            val phone = Phone("$opens-$first-$second")
            val isFinished =
                phone.run(first) {
                    request()
                    start(opens)
                }
            val isSecondFinished = phone.run(second) { start(opens) }
            phone.checkNextStart(opens, "Cuts $first then $second, opens $opens")
            if (isSecondFinished) return isFinished
            second++
        }
    }

    @Test
    fun `a phone that refuses a change never opens a part of a library`() {
        listOf(true, false).forEach { opens ->
            // Once, or until the user makes some space.
            listOf(1, NEVER / 2).forEach { refused ->
                var accepted = 0
                var isFinished = false
                while (!isFinished) {
                    val phone = Phone("$opens-$refused-$accepted")
                    val message = "$refused refusals after $accepted changes, opens $opens"
                    isFinished = phone.confirmOnFullPhone(accepted, refused, opens, message)
                    phone.checkNextStart(opens, message)
                    accepted++
                }
            }
        }
    }

    /** Returns true if the replacement needed no more than [accepted] changes. */
    private fun Phone.confirmOnFullPhone(
        accepted: Int,
        refused: Int,
        opens: Boolean,
        message: String,
    ): Boolean {
        var isOpened = false
        val isFinished =
            runFull(accepted, refused) {
                request()
                start(opens) {
                    isOpened = true
                    assertWhole(opens, message)
                }
            }
        assertTrue(message, isOpened || !isFinished)
        return isFinished && library() == if (opens) restored else former
    }

    @Test
    fun `the current library stays when the first change is refused`() {
        val phone = Phone("phone")
        phone.run(NEVER) { request() }

        assertTrue(phone.runFull(accepted = 0, refused = 1) { start(opens = true) })

        assertEquals(former, phone.library())
        assertEquals(emptyList<File>(), phone.leftovers())
    }

    @Test
    fun `the current library stays when the checked copy has disappeared`() {
        val phone = Phone("phone")
        phone.run(NEVER) { request() }
        phone.delete("files/restore/new")

        assertTrue(phone.run(NEVER) { start(opens = true) })

        assertEquals(former, phone.library())
        assertEquals(emptyList<File>(), phone.leftovers())
    }

    private fun Phone.assertWhole(
        opens: Boolean,
        message: String,
    ) {
        val library = library()
        assertTrue("$message: $library", library == former || (opens && library == restored))
    }

    private fun Phone.checkNextStart(
        opens: Boolean,
        message: String,
    ) {
        assertTrue(message, run(NEVER) { start(opens) })
        assertWhole(opens, message)
        // Before the request, the prepared library is deleted by the service.
        val leftovers = leftovers()
        assertTrue("$message: $leftovers", leftovers.isEmpty() || leftovers.all { "restored" in it.readText() })
    }
}
