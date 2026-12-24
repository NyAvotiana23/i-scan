package com.iscan.feature.importer

import com.iscan.core.importer.DuplicateKind
import com.iscan.core.importer.FailedFile
import com.iscan.core.importer.Grouping
import com.iscan.core.importer.GroupingError
import com.iscan.core.importer.ImportFile
import com.iscan.core.importer.ImportPlan
import com.iscan.core.importer.ImportPreview
import com.iscan.core.importer.SourcePage
import com.iscan.core.importer.findDuplicates
import com.iscan.core.importer.groupFiles
import com.iscan.core.importer.sortedNaturally
import com.iscan.core.importer.toPlaceholder
import com.iscan.core.importer.toPlan
import com.iscan.core.importer.withoutDuplicates
import com.iscan.core.model.Category
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.Outcome
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

private val DRAFT_JSON = Json { ignoreUnknownKeys = true }

/** What the user has chosen so far. Every change returns a new draft. */
@Serializable
internal data class ImportDraft(
    /** Files being read. They are read again if Android closes the application meanwhile. */
    val pendingUris: List<String> = emptyList(),
    /** Readable files, in natural order. */
    val files: List<ImportFile> = emptyList(),
    val failedFiles: List<FailedFile> = emptyList(),
    /** By address. */
    val duplicates: Map<String, DuplicateKind> = emptyMap(),
    /** Addresses of the files to group: neither ignored duplicates nor files removed by the user. */
    val included: Set<String> = emptySet(),
    /** Addresses of the files removed by hand: unlike the others left out, they keep no place in a group. */
    val removed: Set<String> = emptySet(),
    val categoryId: Long? = null,
    val isChoosingCategory: Boolean = true,
    val grouping: Grouping = Grouping.OneFilePerDocument,
    val pdfPagesPerDocument: Int? = null,
    /** Null until the files can be grouped as asked. */
    val preview: ImportPreview? = null,
    /** The preview has changes that a new grouping would lose. */
    val isEdited: Boolean = false,
) {
    private val includedFiles: List<ImportFile>
        get() = files.filter { it.uri.value in included }

    /** Files with at least one page that will not be imported. */
    val leftOut: List<ImportFile>
        get() {
            val pages = preview?.pages() ?: return files.filter { it.uri.value !in included }
            return files.filterNot { pages.containsAll(it.pages) }
        }

    fun withFiles(
        read: List<ImportFile>,
        failed: List<FailedFile>,
        knownFingerprints: Set<String>,
    ): ImportDraft {
        val sorted = read.sortedNaturally()
        val found = findDuplicates(sorted, knownFingerprints)
        return ImportDraft(
            files = sorted,
            failedFiles = failed,
            duplicates = found.mapKeys { it.key.value },
            included = sorted.withoutDuplicates(found).mapTo(mutableSetOf()) { it.uri.value },
        )
    }

    /** Coming back to the same category keeps the changes made to the preview. */
    fun withCategory(category: Category): ImportDraft =
        if (category.id == categoryId) {
            copy(isChoosingCategory = false)
        } else {
            copy(categoryId = category.id, isChoosingCategory = false, pdfPagesPerDocument = null)
                .withGrouping(Grouping.defaultFor(category.settings.organization, includedFiles), category.settings)
        }

    fun withGrouping(
        grouping: Grouping,
        settings: CategorySettings,
        pdfPagesPerDocument: Int? = this.pdfPagesPerDocument,
    ): ImportDraft =
        copy(grouping = grouping, pdfPagesPerDocument = pdfPagesPerDocument, isEdited = false).regrouped(settings)

    /** Says why there is no preview. */
    fun groupingError(settings: CategorySettings): GroupingError? =
        if (preview != null) null else (group(settings) as? Outcome.Failure)?.error

    fun edited(change: (ImportPreview) -> ImportPreview): ImportDraft {
        val current = preview ?: return this
        val changed = change(current)
        val pages = changed.pages()
        val kept = pages.mapTo(mutableSetOf()) { it.file.uri.value }
        // A document removed by hand takes with it the place of the files that it missed.
        val gone = current.documents.filter { it.pages.none(pages::contains) }.flatMap { it.missing }
        return copy(
            preview = changed,
            included = kept,
            removed = removed + (included - kept) + gone.map { it.value } - kept,
            isEdited = isEdited || changed != current,
        )
    }

    /** Brings back a duplicate, a removed file, or its missing pages. */
    fun restored(
        file: ImportFile,
        settings: CategorySettings,
    ): ImportDraft {
        val current = preview
        if (!isEdited || current == null) {
            val uri = file.uri.value
            return copy(included = included + uri, removed = removed - uri).regrouped(settings)
        }
        // Splitting is only asked for a whole batch: here the documents can still be cut by hand.
        val restored = current.restore(file, pdfPagesPerDocument ?: settings.maxFaces)
        return if (restored is Outcome.Success) edited { restored.value } else this
    }

    fun toPlan(id: String): ImportPlan? {
        val confirmed = preview?.takeIf { it.documents.isNotEmpty() }
        if (categoryId == null || confirmed == null) return null
        val used = confirmed.pages().mapTo(mutableSetOf()) { it.file.uri }
        return confirmed.toPlan(
            id = id,
            categoryId = categoryId,
            ignoredFiles = files.filter { it.uri !in used }.map { it.name },
            failedFiles = failedFiles,
        )
    }

    /** Compressed, because Android limits the size of a saved state and addresses are long and alike. */
    fun toBytes(): ByteArray =
        ByteArrayOutputStream()
            .also { output ->
                GZIPOutputStream(output).bufferedWriter().use { it.write(DRAFT_JSON.encodeToString(this)) }
            }.toByteArray()

    private fun group(settings: CategorySettings): Outcome<ImportPreview, GroupingError> {
        val batch = (files + failedFiles.mapNotNull { it.toPlaceholder() }).filterNot { it.uri.value in removed }
        val leftOut = batch.map { it.uri }.filterNotTo(mutableSetOf()) { it.value in included }
        return groupFiles(batch.sortedNaturally(), settings, grouping, pdfPagesPerDocument, leftOut)
    }

    private fun regrouped(settings: CategorySettings): ImportDraft =
        copy(preview = (group(settings) as? Outcome.Success)?.value)

    companion object {
        fun fromBytes(bytes: ByteArray): ImportDraft =
            DRAFT_JSON.decodeFromString(
                GZIPInputStream(ByteArrayInputStream(bytes)).bufferedReader().use { it.readText() },
            )
    }
}

private fun ImportPreview.pages(): Set<SourcePage> = documents.flatMapTo(mutableSetOf()) { it.pages }
