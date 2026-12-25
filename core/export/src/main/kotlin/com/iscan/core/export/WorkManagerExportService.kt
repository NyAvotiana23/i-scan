package com.iscan.core.export

import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportDestination
import com.iscan.core.model.ExportError
import com.iscan.core.model.ExportOptions
import com.iscan.core.model.ExportOverview
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportService
import com.iscan.core.model.ExportState
import com.iscan.core.model.ExportStore
import com.iscan.core.model.Outcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.OffsetDateTime
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorkManagerExportService
    @Inject
    internal constructor(
        private val work: ExportWork,
        private val store: ExportStore,
        private val journal: ExportJournal,
        private val runner: ExportRunner,
        private val saver: ExportSaver,
        private val folder: ExportFolder,
    ) : ExportService {
        /** One request at a time. A request goes to its end even if its screen is closed. */
        private val requests = Mutex()

        /** Held while the files are copied to the place chosen by the user. */
        private val saving = Mutex()

        override val state: StateFlow<ExportState> =
            journal.state.stateIn(
                CoroutineScope(SupervisorJob() + Dispatchers.Default),
                SharingStarted.Eagerly,
                ExportState.Idle,
            )

        override fun observeOverview(
            scope: ExportScope,
            content: ExportContent,
        ): Flow<ExportOverview> =
            store
                .observeContents(scope)
                .conflate()
                .map { contents ->
                    ExportOverview(
                        documentCount = contents.documentIds.size,
                        estimatedBytes = store.summaryOf(contents, content).estimateSize(content),
                        unreadCount = contents.unreadCount,
                        categoryIds = contents.categoryIds,
                    )
                }.flowOn(Dispatchers.Default)

        override suspend fun start(
            options: ExportOptions,
            waitForOcr: Boolean,
        ) = request {
            if (journal.current()?.isActive == true) return@request
            val contents = store.observeContents(options.scope).first()
            val state =
                if (waitForOcr && contents.unreadCount > 0) {
                    ExportState.WaitingForOcr(contents.unreadCount)
                } else {
                    ExportState.Running(0, contents.imageCount)
                }
            journal.replace(options.toStorage(UUID.randomUUID().toString(), OffsetDateTime.now(), waitForOcr), state)
            work.start()
        }

        override suspend fun cancel() =
            request {
                if (journal.current()?.isActive == true) {
                    journal.replace(null)
                    work.cancel()
                    runner.clean()
                }
            }

        override suspend fun save(destination: ExportDestination): Outcome<Unit, ExportError> {
            val export = journal.current()
            val files = export?.result?.let { result -> result.files.map { File(folder.of(export.id), it) } }
            // A missing file has a length of 0.
            return if (files == null || files.sumOf { it.length() } != export.result.totalBytes) {
                Outcome.Failure(ExportError.FILES_LOST)
            } else {
                saving.withLock { saver.save(export.id, files, destination) }
            }
        }

        override suspend fun awaitSaving() = saving.withLock { }

        override suspend fun markShared() =
            request {
                val export = journal.current()?.takeIf { it.result != null } ?: return@request
                folder.markShared(export.id)
                journal.change(export.id) { it.copy(isShared = true) }
                work.cleanLater()
            }

        override suspend fun dismiss() = request { if (journal.current()?.isActive == false) close() }

        override suspend fun resume() =
            request {
                journal.current()?.let { saver.cleanInterrupted(it) }
                val export = journal.current()
                when {
                    export == null -> Unit
                    export.isActive -> work.resume()
                    export.isSaveInterrupted -> Unit
                    export.isSaved || export.isShared || journal.state.first() == ExportState.Idle -> close()
                }
            }

        /** The files that were shared stay until their time is over. */
        private suspend fun close() {
            journal.replace(null)
            runner.clean()
        }

        private suspend fun request(block: suspend () -> Unit) =
            withContext(NonCancellable + Dispatchers.Default) { requests.withLock { block() } }
    }
