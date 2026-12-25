package com.iscan.core.backup

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.export.testing.FakeExportService
import com.iscan.core.model.BackupError
import com.iscan.core.model.ImageStore
import com.iscan.core.model.LibraryContents
import com.iscan.core.model.LibraryDatabase
import com.iscan.core.model.Outcome
import com.iscan.core.model.SettingsFile
import com.iscan.core.model.StorageMonitor
import com.iscan.core.model.StorageUsage
import java.io.File
import java.lang.reflect.Proxy

/** Only used to read the images and to postpone deletions. */
private val unused =
    Proxy.newProxyInstance(ImageStore::class.java.classLoader, arrayOf(ImageStore::class.java)) { _, method, _ ->
        error("A backup must not call ${method.name}")
    } as ImageStore

/** The real files, journal and replacement, around a library that a test controls. */
internal class BackupFixture {
    val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.filesDir, "fixture")
    private val documents = File(context.filesDir, TestDocuments.FOLDER)
    private val live = File(root, "i-scan.db")

    /** Read once the chosen file is being written: a folder makes the backup fail, a pipe makes it wait. */
    val image = File(root, "a.jpg")

    /** Runs while the database is being copied: before anything is written in the chosen file. */
    var onCopy: suspend () -> Unit = {}

    var free = Long.MAX_VALUE
    var opens = true
    var restarts = 0

    val library =
        object : LibraryDatabase {
            override val schemaVersion = 4

            override suspend fun copyTo(target: File): Outcome<LibraryContents, BackupError> {
                onCopy()
                target.writeText("database")
                return Outcome.Success(LibraryContents(documentCount = 1, imageNames = setOf("a.jpg")))
            }

            override suspend fun adopt(
                file: File,
                version: Int,
            ) = Outcome.Success(LibraryContents(documentCount = 1, imageNames = setOf("a.jpg")))

            override suspend fun checkOpening() = check(opens) { "Not a library" }
        }
    private val images =
        object : ImageStore by unused {
            override suspend fun <T> withoutDeletions(block: suspend () -> T): T = block()

            override fun imageFile(name: String) = image

            override fun thumbnailFile(name: String) = File(root, "thumbnail-$name")
        }
    private val settings =
        object : SettingsFile {
            override val file = File(root, "settings.preferences_pb")

            override suspend fun isValid(file: File) = true
        }
    private val storage =
        object : StorageMonitor {
            override suspend fun hasSpaceForScan() = true

            override suspend fun usage() = StorageUsage(images = 0, database = 0, temporary = 0)

            override suspend fun freeBytes() = free
        }

    init {
        listOf(root, documents).forEach {
            it.deleteRecursively()
            it.mkdirs()
        }
        TestDocuments.isBroken = false
        live.writeText("former")
        image.writeText("image")
    }

    val journal = BackupJournal(File(root, "backup.json"))
    val swap = LibrarySwap(mapOf(DATABASE_ENTRY to live), File(root, "restore"))
    private val document = BackupDocument(context)
    private val workspace = BackupWorkspace(context)
    private val restarter = AppRestarter { restarts++ }
    val runner =
        BackupRunner(
            journal,
            LibrarySaver(library, images, settings, storage, document, workspace),
            BackupChecker(library, settings, storage, document, swap),
            document,
            swap,
            workspace,
        )
    val service by lazy {
        val closer = LibraryCloser(context, FakeExportService(), restarter)
        WorkManagerBackupService(context, journal, runner, document, swap, closer)
    }
    val opening = RestoredLibraryOpening(library, swap, restarter)

    fun file(name: String) = File(documents, name)

    fun uri(name: String) = TestDocuments.document(name).toString()

    fun liveText() = live.readText()
}
