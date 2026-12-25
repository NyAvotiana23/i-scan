package com.iscan.core.export

import java.io.File

private const val PLAN_FILE = "plan"

/**
 * Returns the lots that an earlier attempt finished in [directory], in order.
 *
 * They are only worth keeping if the others would still go with them: when the [plan] of the export has changed since,
 * they are deleted and everything starts again.
 */
internal fun ExportRequest.finishedLots(
    directory: File,
    summary: ExportSummary,
    plan: String,
): List<File> {
    if (!isSplit(summary)) return emptyList()
    val planFile = File(directory, PLAN_FILE)
    if (!planFile.exists() || planFile.readText() != plan) {
        directory.deleteRecursively()
        directory.mkdirs()
        planFile.writeText(plan)
    }
    return generateSequence(1) { it + 1 }.map { File(directory, fileName(it)) }.takeWhile { it.exists() }.toList()
}
