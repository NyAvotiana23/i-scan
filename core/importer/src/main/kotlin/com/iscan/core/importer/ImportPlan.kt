package com.iscan.core.importer

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val PLAN_JSON =
    Json {
        // The version must be written even when it is the default one.
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

/**
 * Everything the background work needs to run an import, saved once when the user confirms.
 *
 * **Resuming.** The plan never changes and holds no progress: two places to update could disagree after a
 * crash. What has been done is known from the [PlannedDocument.key] saved with the import batch:
 * 1. On confirmation, save the plan and take a persistable permission on each URI. Without it, a restart
 *    of the phone makes the files unreadable.
 * 2. For each document of [remaining], call [ImportImagePreparer.prepare] with an empty temporary folder, then
 *    create the document **and** save its key in the same database transaction. The key must be unique.
 * 3. Delete the temporary folder. If a file fails, save the key with the error and go on with the next one.
 * 4. After an interruption, delete the temporary folders and start again at step 2.
 *
 * Stopped before the transaction, a document does not exist at all and is made again. Stopped after it, the
 * document is complete and [remaining] leaves it out. Keep the keys in the batch and not in the document:
 * otherwise a document deleted by the user during the import would come back.
 *
 * Duplicates are only searched before confirmation, never when resuming: the files of the batch itself
 * would be found.
 */
@Serializable
data class ImportPlan(
    /** Unique among all imports. */
    val id: String,
    val categoryId: Long,
    val files: List<ImportFile>,
    val documents: List<PlannedDocument>,
    /** Names of the duplicates and files that the user left out, for the final report. */
    val ignoredFiles: List<String> = emptyList(),
    /** Files that could not be read before confirmation, for the final report. */
    val failedFiles: List<FailedFile> = emptyList(),
    val version: Int = CURRENT_VERSION,
) {
    init {
        require(version in 1..CURRENT_VERSION) { "Unknown import plan version: $version" }
        require(documents.all { it.pages.isNotEmpty() && it.pages.all(::exists) }) { "Broken import plan" }
    }

    /** Returns the documents still to create, given the keys already saved. */
    fun remaining(savedKeys: Set<String>): List<PlannedDocument> = documents.filterNot { it.key in savedKeys }

    fun toJson(): String = PLAN_JSON.encodeToString(this)

    private fun exists(page: PlannedPage): Boolean = page.page in 0..<(files.getOrNull(page.file)?.pageCount ?: 0)

    companion object {
        const val CURRENT_VERSION = 1

        /** Throws [IllegalArgumentException] if [json] is not a plan that this version can run. */
        fun fromJson(json: String): ImportPlan = PLAN_JSON.decodeFromString(json)
    }
}

@Serializable
data class PlannedDocument(
    /** Unique among all imports, and the same each time the plan is read. */
    val key: String,
    /** Faces or pages, in order. */
    val pages: List<PlannedPage>,
)

@Serializable
data class PlannedPage(
    /** Position in [ImportPlan.files], starting at 0. */
    val file: Int,
    /** Page of that file, starting at 0. */
    val page: Int,
)

/** Turns what the user confirmed into a plan. [id] must be unique, for example a UUID. */
fun ImportPreview.toPlan(
    id: String,
    categoryId: Long,
    ignoredFiles: List<String> = emptyList(),
    failedFiles: List<FailedFile> = emptyList(),
): ImportPlan {
    val files = documents.flatMap { draft -> draft.pages.map { it.file } }.distinct()
    val positions = files.withIndex().associate { (index, file) -> file.uri to index }
    return ImportPlan(
        id = id,
        categoryId = categoryId,
        files = files,
        documents =
            documents.mapIndexed { index, draft ->
                PlannedDocument(
                    key = "$id/$index",
                    pages = draft.pages.map { PlannedPage(positions.getValue(it.file.uri), it.index) },
                )
            },
        ignoredFiles = ignoredFiles,
        failedFiles = failedFiles,
    )
}
