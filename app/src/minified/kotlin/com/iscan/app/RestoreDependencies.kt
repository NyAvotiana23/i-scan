package com.iscan.app

import android.app.ActivityManager
import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupService
import com.iscan.core.model.BackupState
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.ContentRepository
import com.iscan.core.model.DocumentContent
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldRepository
import com.iscan.core.model.ImageUri
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Outcome
import com.iscan.core.model.PromptRepository
import com.iscan.core.model.SettingsRepository
import com.iscan.core.model.ValueRepository
import com.iscan.core.model.isActive
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.MessageDigest
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SAVED_LABEL_LENGTH = 25
private const val OTHER_LABEL_LENGTH = 50

/** Longest side of an image of standard quality. The card is wider. */
private const val REDUCED_WIDTH = 3_000

/** The restoration closes the application: the first run asks for it, the second one checks the result. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface RestoreDependencies {
    fun backups(): BackupService

    fun allCategories(): CategoryRepository

    fun allDocuments(): DocumentRepository

    fun allContents(): ContentRepository

    fun allFields(): FieldRepository

    fun allPrompts(): PromptRepository

    fun allSettings(): SettingsRepository

    fun allValues(): ValueRepository
}

/** What the library must be again. It is not part of a library, so the restoration leaves it there. */
private fun expectation(context: Context) = File(context.filesDir, "self-check.txt")

private fun exportJournal(context: Context) = File(context.filesDir, "export.json")

/** Saves a library with a correction, a book and a deleted document, changes it, then restores it. */
suspend fun RestoreDependencies.requestRestore(
    context: Context,
    card: File,
    onReady: () -> Unit,
) {
    fillLibrary(card)
    expectation(context).writeText(describeLibrary())
    checkForeground(context)
    val file = File(context.filesDir, "self-check.zip")
    backups().save(file.toUri().toString())
    val saved = end()
    check(saved is BackupState.Saved) { "Backup: $saved" }
    backups().dismiss()

    val documents = allDocuments().observeSummaries().first()
    allDocuments().delete(documents.map { it.id }.toSet())
    allSettings().setLabelLength(OTHER_LABEL_LENGTH)
    allDocuments().create(
        categoryId =
            allCategories()
                .observeAll()
                .first()
                .first()
                .id,
        images = listOf(ImageUri(card.toUri().toString())),
    )
    check(describeLibrary() != expectation(context).readText()) { "The library did not change" }

    // The export checked before is finished: the next start would find it again.
    check(exportJournal(context).exists()) { "There is no export to forget" }

    backups().check(file.toUri().toString())
    val ready = end()
    check(ready is BackupState.Ready) { "Restoration: $ready" }
    onReady()
    backups().restore()
}

/** Android stops ordinary work after ten minutes. */
private suspend fun RestoreDependencies.checkForeground(context: Context) {
    // Nothing comes out of this file until its other end is closed.
    val (output, input) = ParcelFileDescriptor.createPipe()
    backups().check("file:///proc/self/fd/${output.fd}")
    val isReached =
        try {
            withTimeoutOrNull(20.seconds) {
                while (!isInForeground(context)) delay(50.milliseconds)
                true
            }
        } finally {
            input.close()
        }
    val end = end()
    output.close()
    check(isReached == true) { "The backup is not in the foreground" }
    check(end == BackupState.Failed(BackupError.NOT_A_BACKUP)) { "Empty backup: $end" }
    backups().dismiss()
}

@Suppress("DEPRECATION") // Still answers for the services of the application itself.
private fun isInForeground(context: Context) =
    context
        .getSystemService(ActivityManager::class.java)
        .getRunningServices(Int.MAX_VALUE)
        .any { it.foreground }

/** Runs in the process that opened the restored library. */
suspend fun RestoreDependencies.checkRestored(context: Context) {
    val state = backups().state.first { it != BackupState.Idle }
    check(state == BackupState.Restored) { "Restoration: $state" }
    val expected = expectation(context).readText()
    val actual = describeLibrary()
    check(actual == expected) { "Restored:\n$actual\ninstead of:\n$expected" }
    // The export of the former library left with it.
    check(!exportJournal(context).exists()) { "The former export is still there" }
    check(context.contentResolver.persistedUriPermissions.isEmpty()) { "Some files can still be read" }
    // The number of the document deleted before the backup is not given again.
    val card = allDocuments().observeSummaries().first().last()
    val image =
        allDocuments()
            .observe(card.id)
            .first()
            ?.parts
            .orEmpty()
            .first()
            .images
            .first()
    val next = allDocuments().create(card.categoryId, listOf(ImageUri(image.file.toUri().toString())))
    check(next is Outcome.Success) { "Nothing can be added: $next" }
    val numbers =
        allDocuments()
            .observeSummaries(
                card.categoryId,
            ).first()
            .map { it.code.substringAfterLast('-').toInt() }
    check(numbers.max() == numbers.size + 1) { "Numbers $numbers" }
}

private suspend fun RestoreDependencies.end() = backups().state.first { !it.isActive && it != BackupState.Idle }

private suspend fun RestoreDependencies.fillLibrary(card: File) {
    allSettings().setLabelLength(SAVED_LABEL_LENGTH)
    val image = ImageUri(card.toUri().toString())
    val categories = allCategories().observeAll().first()
    val deleted = allDocuments().create(categories.first().id, listOf(image))
    check(deleted is Outcome.Success) { "Not saved: $deleted" }
    allDocuments().delete(setOf(deleted.value.documentId))
    val book = allDocuments().create(categories.last().id, listOf(image, image))
    check(book is Outcome.Success) { "Not saved: $book" }
    val first = allDocuments().observeSummaries(categories.first().id).first().first()
    allValues().addValue(first.id, null, FieldRef.Free("Hall"), "4 bis")
    allDocuments().observeSummaries().first { documents -> documents.all { it.ocrStatus == OcrStatus.DONE } }
    // An image is reduced after its reading, which would change what is compared.
    allDocuments().observeSummaries().first().forEach { summary ->
        allDocuments().observe(summary.id).first { document ->
            document
                ?.parts
                .orEmpty()
                .flatMap { it.images }
                .all { it.widthPx <= REDUCED_WIDTH }
        }
    }
}

/** Everything the user sees, and the content of the images. */
private suspend fun RestoreDependencies.describeLibrary(): String =
    buildString {
        appendLine(allSettings().reading.first())
        appendLine(allCategories().observeAll().first())
        appendLine(allFields().observeCustomFields().first())
        appendLine(allPrompts().prompts.first())
        allDocuments().observeSummaries().first().forEach { summary ->
            appendLine(summary)
            val document = checkNotNull(allDocuments().observe(summary.id).first())
            appendLine(document)
            val content: DocumentContent? = allContents().observe(summary.id).first()
            appendLine(content)
            document.parts.flatMap { it.images }.forEach { appendLine(fingerprint(it.file)) }
        }
    }

private fun fingerprint(file: File): String =
    MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
