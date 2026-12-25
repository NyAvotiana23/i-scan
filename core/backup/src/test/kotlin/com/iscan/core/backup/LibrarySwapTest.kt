package com.iscan.core.backup

import com.iscan.core.backup.LibrarySwap.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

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
            val swap = LibrarySwap(live, File(files, "restore")) { if (changes++ == cut) throw Killed() }
            return try {
                swap.block()
                true
            } catch (_: Killed) {
                false
            }
        }

        /** Every file, without those of the replacement. */
        fun library(): Map<String, String> =
            root
                .walk()
                .onEnter { it.name != "restore" }
                .filter { it.isFile }
                .associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }

        fun leftovers(): List<File> = File(files, "restore").walk().filter { it.isFile }.toList()
    }

    /** What the application does when it starts. */
    private fun LibrarySwap.start(opens: Boolean) {
        advance()
        if (step() == Step.IN_PLACE) {
            mark(Step.OPENING)
            mark(if (opens) Step.OPENED else Step.REJECTED)
            // The application restarts when the library is refused.
            advance()
        }
        if (step() == Step.OPENED || step() == Step.REVERTED) clear()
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

    private fun Phone.checkNextStart(
        opens: Boolean,
        message: String,
    ) {
        assertTrue(message, run(NEVER) { start(opens) })
        val library = library()
        assertTrue("$message: $library", library == former || (opens && library == restored))
        // Before the request, the prepared library is deleted by the service.
        val leftovers = leftovers()
        assertTrue("$message: $leftovers", leftovers.isEmpty() || leftovers.all { "restored" in it.readText() })
    }
}
