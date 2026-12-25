package com.iscan.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Runs exports in the background, one at a time. A request goes on even if the screen that made it is closed. */
interface ExportService {
    /** Follows the only export, even after the application was closed. */
    val state: StateFlow<ExportState>

    /** Emits what an export would contain, then again whenever the documents change. */
    fun observeOverview(
        scope: ExportScope,
        content: ExportContent,
    ): Flow<ExportOverview>

    /**
     * Deletes the files of the previous export, unless they were shared less than an hour ago, then starts a new one.
     * Does nothing if one is already running.
     *
     * @param waitForOcr waits until the documents have been read. Otherwise they are exported as they are.
     */
    suspend fun start(
        options: ExportOptions,
        waitForOcr: Boolean,
    )

    /** Stops the export and deletes what it wrote. */
    suspend fun cancel()

    /** Copies the files of the finished export to a place chosen by the user. */
    suspend fun save(destination: ExportDestination): Outcome<Unit, ExportError>

    /** Waits for the end of a copy started with [save], so that closing the application cannot cut it. */
    suspend fun awaitSaving()

    /** The user gave the files of the finished export to another application, which may read them for a while. */
    suspend fun markShared()

    /**
     * Goes back to [ExportState.Idle] after an export finished or failed, and deletes its files: at once, or an hour
     * later when they were shared.
     */
    suspend fun dismiss()

    /** Finds the last export again and continues it if it was interrupted. Call it when the application starts. */
    suspend fun resume()
}
