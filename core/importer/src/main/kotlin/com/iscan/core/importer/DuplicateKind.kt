package com.iscan.core.importer

import com.iscan.core.model.ImageUri

/** Why a file is left out at first. */
enum class DuplicateKind {
    /** Its fingerprint belongs to a document already in the library. */
    ALREADY_IMPORTED,

    /** The same content comes earlier in the batch; that first copy is not a duplicate. */
    REPEATED_IN_BATCH,
}

/** Finds the files already imported, from their [knownFingerprints], and those chosen twice. */
fun findDuplicates(
    files: List<ImportFile>,
    knownFingerprints: Set<String>,
): Map<ImageUri, DuplicateKind> {
    val seen = mutableSetOf<String>()
    return buildMap {
        for (file in files) {
            val isFirst = seen.add(file.sha256)
            when {
                file.sha256 in knownFingerprints -> put(file.uri, DuplicateKind.ALREADY_IMPORTED)
                !isFirst -> put(file.uri, DuplicateKind.REPEATED_IN_BATCH)
            }
        }
    }
}

/**
 * Leaves out the [duplicates], except those in [reinstated] that the user wants anyway.
 *
 * To call before [groupFiles]. To bring a file back into a preview that was already edited, use
 * [ImportPreview.restore], which keeps the changes.
 */
fun List<ImportFile>.withoutDuplicates(
    duplicates: Map<ImageUri, DuplicateKind>,
    reinstated: Set<ImageUri> = emptySet(),
): List<ImportFile> = filter { it.uri !in duplicates || it.uri in reinstated }
