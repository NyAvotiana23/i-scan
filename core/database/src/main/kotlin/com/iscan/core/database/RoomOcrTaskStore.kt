package com.iscan.core.database

import androidx.room3.withWriteTransaction
import com.iscan.core.model.DetectedCode
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.OcrTask
import com.iscan.core.model.OcrTaskStore
import com.iscan.core.model.RecognizedText
import com.iscan.core.model.StoredImage
import javax.inject.Inject

/** Beyond that, the image waits for the user to ask again. */
private const val MAX_ATTEMPTS = 3

internal class RoomOcrTaskStore
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val rules: RulesProvider,
    ) : OcrTaskStore {
        private val tasks = database.ocrTasks()

        private val followUp = database.followUp()

        override suspend fun recover() =
            database.withWriteTransaction {
                tasks.retry(id = null, MAX_ATTEMPTS)
                followUp.giveUpReductions(MAX_ATTEMPTS)
                followUp.giveUpExtractions(MAX_ATTEMPTS)
            }

        /** A new scan comes before new rules on the old ones. */
        override suspend fun next(): OcrTask? =
            database.withWriteTransaction { nextReduction() ?: nextReading() ?: nextExtraction() }

        private suspend fun nextReduction(): OcrTask? =
            tasks.nextToReduce()?.let {
                followUp.start(it.id)
                OcrTask.Reduce(it.id, it.fileName, it.quality)
            }

        private suspend fun nextReading(): OcrTask? =
            tasks.nextToRead()?.let {
                tasks.start(it.id)
                OcrTask.Read(it.id, it.fileName)
            }

        private suspend fun nextExtraction(): OcrTask? =
            tasks.nextToExtract()?.let {
                followUp.start(it.id)
                OcrTask.Extract(it.id)
            }

        override suspend fun saveReading(
            imageId: Long,
            text: RecognizedText,
            codes: List<DetectedCode>,
        ) {
            database.withWriteTransaction {
                val current = rules.current()
                val writer = database.readingWriter()
                // The face may have been scanned again or deleted while it was being read.
                val part =
                    database.images().find(imageId)?.let { database.parts().find(it.partId) }
                        ?: return@withWriteTransaction
                writer.deleteResult(imageId)
                writer.deleteCodes(imageId)
                writer.insertResult(OcrResultEntity(imageId, text.text, text.engine, System.currentTimeMillis()))
                writer.insertLines(text.lines.map { it.toEntity(imageId) })
                writer.insertCodes(
                    codes.map { DetectedCodeEntity(imageId = imageId, format = it.format, content = it.content) },
                )
                tasks.finish(imageId, if (text.text.isBlank()) OcrStatus.NO_TEXT else OcrStatus.DONE)
                database.extractValues(imageId, current)
                database.followUp().markDone(imageId)
                database.refresh(part.documentId, current, part.id)
            }
        }

        override suspend fun fail(imageId: Long) = tasks.retry(imageId, MAX_ATTEMPTS)

        override suspend fun release(imageId: Long) = tasks.release(imageId)

        override suspend fun saveReduction(
            imageId: Long,
            image: StoredImage?,
        ) = database.withWriteTransaction {
            if (image != null) tasks.resize(imageId, image.widthPx, image.heightPx)
            tasks.markReduced(imageId)
        }

        override suspend fun extract(imageId: Long) {
            database.withWriteTransaction {
                val current = rules.current()
                val part = database.images().find(imageId)?.let { database.parts().find(it.partId) }
                if (part != null) {
                    database.extractValues(imageId, current)
                    database.refresh(part.documentId, current, part.id)
                }
                database.followUp().markDone(imageId)
            }
        }
    }
