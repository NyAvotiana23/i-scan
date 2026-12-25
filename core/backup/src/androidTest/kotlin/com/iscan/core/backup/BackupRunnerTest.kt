package com.iscan.core.backup

import android.system.Os
import android.system.OsConstants
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupState
import com.iscan.core.model.BackupSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val YESTERDAY = "yesterday's backup"

/** What becomes of the chosen file, of the library and of the request when something goes wrong. */
@RunWith(AndroidJUnit4::class)
class BackupRunnerTest {
    private val fixture = BackupFixture()
    private val target = fixture.file("backup.zip").apply { writeText(YESTERDAY) }
    private val uri = fixture.uri("backup.zip")

    private suspend fun request(state: BackupState) = fixture.journal.replace(BackupRequest("1", uri, state))

    private suspend fun save(): BackupState? {
        request(BackupState.Saving())
        fixture.runner.run()
        return fixture.journal.current()?.state
    }

    private suspend fun check(): BackupState? {
        request(BackupState.Checking())
        fixture.runner.run()
        return fixture.journal.current()?.state
    }

    @Test
    fun replacesAnOlderBackupWithOneThatCanBeChecked() =
        runBlocking {
            val saved = save()

            assertTrue("$saved", saved is BackupState.Saved)
            val ready = check()
            assertEquals(BackupState.Ready((saved as BackupState.Saved).summary), ready)
            assertTrue(fixture.swap.isPrepared)
        }

    @Test
    fun aFailureBeforeTheFirstByteKeepsTheOlderBackup() =
        runBlocking {
            fixture.free = 0
            assertEquals(BackupState.Failed(BackupError.NOT_ENOUGH_SPACE), save())
            assertEquals(YESTERDAY, target.readText())

            fixture.free = Long.MAX_VALUE
            fixture.onCopy = { error("Nobody expects it") }
            assertEquals(BackupState.Failed(BackupError.WRITE_FAILED), save())
            assertEquals(YESTERDAY, target.readText())

            fixture.onCopy = { throw OutOfMemoryError() }
            assertEquals(BackupState.Failed(BackupError.WRITE_FAILED), save())
            assertEquals(YESTERDAY, target.readText())
        }

    @Test
    fun lookingForFreeSpaceDoesNotEmptyTheOlderBackup() {
        assertTrue(checkNotNull(BackupDocument(fixture.context).freeBytes(uri)) > 0)
        assertEquals(YESTERDAY, target.readText())
    }

    @Test
    fun aFailureDeletesTheEmptyFileOfThePicker() =
        runBlocking {
            target.writeText("")
            fixture.free = 0

            save()

            assertFalse(target.exists())
        }

    @Test
    fun aFailureInTheMiddleDeletesTheIncompleteFile() =
        runBlocking {
            fixture.image.delete()
            fixture.image.mkdirs()

            assertEquals(BackupState.Failed(BackupError.WRITE_FAILED), save())

            assertFalse(target.exists())
        }

    @Test
    fun givingUpDeletesOnlyWhatWasWritten() =
        runBlocking {
            request(BackupState.Saving())
            fixture.runner.giveUp()
            assertEquals(BackupState.Failed(BackupError.INTERRUPTED), fixture.journal.current()?.state)
            assertEquals(YESTERDAY, target.readText())

            request(BackupState.Saving())
            fixture.journal.markWriting("1")
            fixture.runner.giveUp()
            assertFalse(target.exists())
        }

    @Test
    fun cancellingBeforeTheFirstByteKeepsTheOlderBackup() =
        runBlocking {
            request(BackupState.Saving())
            fixture.service.cancel()
            assertEquals(YESTERDAY, target.readText())

            // Cancelled while the database is being copied: the file is about to be opened.
            fixture.onCopy = { fixture.journal.replace(null) }
            request(BackupState.Saving())
            val end = runCatching { fixture.runner.run() }
            assertTrue("$end", end.isFailure)
            assertEquals(null, fixture.journal.current())
            assertEquals(YESTERDAY, target.readText())
        }

    @Test
    fun cancellingInTheMiddleDeletesTheIncompleteFile() =
        runBlocking {
            fixture.image.delete()
            Os.mkfifo(fixture.image.path, OsConstants.S_IRUSR or OsConstants.S_IWUSR)
            request(BackupState.Saving())
            val run = async(Dispatchers.IO) { fixture.runner.run() }
            withTimeout(10.seconds) {
                while (fixture.journal.current()?.isWriting != true) delay(10.milliseconds)
            }

            val cancel = async(Dispatchers.IO) { fixture.service.cancel() }
            withTimeout(10.seconds) { while (fixture.journal.current() != null) delay(10.milliseconds) }
            // The backup was waiting for this image.
            fixture.image.outputStream().use { it.write(1) }
            run.await()
            cancel.await()

            assertFalse(target.exists())
            assertEquals(null, fixture.journal.current())
        }

    /** The screen must never show a work that nobody does any more. */
    @Test
    fun anApplicationThatFailsEndsTheRequest() =
        runBlocking {
            TestDocuments.isBroken = true

            assertEquals(BackupState.Failed(BackupError.WRITE_FAILED), save())
            assertEquals(BackupState.Failed(BackupError.READ_FAILED), check())

            assertEquals(YESTERDAY, target.readText())
        }

    @Test
    fun aLibraryThatDoesNotOpenGivesWayToTheFormerOne() =
        runBlocking {
            save()
            check()
            fixture.service.restore()
            assertEquals(1, fixture.restarts)

            fixture.opens = false
            // The next start.
            fixture.swap.finish()
            assertEquals("database", fixture.liveText())
            fixture.opening.open()
            assertEquals(2, fixture.restarts)

            // The one after.
            fixture.swap.finish()
            fixture.opening.open()
            fixture.service.resume()

            assertEquals("former", fixture.liveText())
            assertEquals(BackupState.Failed(BackupError.REVERTED), fixture.journal.current()?.state)
            assertEquals(null, fixture.swap.step())
            assertFalse(fixture.swap.isPrepared)
            fixture.service.dismiss()
            assertEquals(null, fixture.journal.current())
        }

    @Test
    fun aRestorationEndsWithItsResult() =
        runBlocking {
            save()
            check()
            fixture.service.restore()

            fixture.swap.finish()
            fixture.opening.open()
            fixture.service.resume()

            assertEquals("database", fixture.liveText())
            assertEquals(BackupState.Restored, fixture.journal.current()?.state)
            assertEquals(null, fixture.swap.step())
        }

    @Test
    fun aCheckedCopyThatDisappearedAsksForTheFileAgain() =
        runBlocking {
            request(BackupState.Ready(BackupSummary(createdAtMillis = 0, documentCount = 1, imageCount = 1)))

            fixture.service.restore()

            assertEquals(BackupState.Failed(BackupError.COPY_LOST), fixture.journal.current()?.state)
            assertEquals(0, fixture.restarts)
            assertEquals("former", fixture.liveText())
        }
}
