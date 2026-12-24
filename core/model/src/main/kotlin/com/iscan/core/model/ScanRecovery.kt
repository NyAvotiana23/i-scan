package com.iscan.core.model

import kotlinx.coroutines.flow.StateFlow

/** Images safely copied to the phone, but not yet part of a document. */
data class PendingScan(
    val batchId: BatchId,
    /** Last failure or refusal; the scan can still be tried again. */
    val cause: DocumentError,
)

/** Finishes the saves that were interrupted or that failed, oldest first. */
interface ScanRecovery {
    /** Scans waiting for [retry] or [discard]. */
    val pending: StateFlow<List<PendingScan>>

    /** Scans saved by [resumeAtStartup] or [retry], until [dismissRecovered], even after a restart. */
    val recovered: StateFlow<List<SavedScan>>

    /** Finishes interrupted saves, then removes useless files; called when the application starts. */
    suspend fun resumeAtStartup()

    /** Tries again to save a pending scan, and the older ones that it waits for. */
    suspend fun retry(batchId: BatchId)

    /** Gives up a pending scan and deletes its images. */
    suspend fun discard(batchId: BatchId)

    /** Forgets [recovered] once the user has seen it. */
    suspend fun dismissRecovered()
}
