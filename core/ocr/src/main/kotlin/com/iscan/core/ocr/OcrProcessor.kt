package com.iscan.core.ocr

import android.database.SQLException
import android.util.Log
import com.iscan.core.model.ImageStore
import com.iscan.core.model.OcrTask
import com.iscan.core.model.OcrTaskStore
import com.iscan.core.model.Outcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val TAG = "OcrProcessor"

/**
 * Empties the queue, one image at a time to protect the memory.
 *
 * An image is reduced only once its text is saved. If the application stops between the two, the queue gives the
 * reduction again: the file received stays until then.
 */
internal class OcrProcessor
    @Inject
    constructor(
        private val tasks: OcrTaskStore,
        private val images: ImageStore,
        private val engine: RecognitionEngine,
    ) {
        suspend fun run() {
            tasks.recover()
            while (true) {
                val task = tasks.next() ?: break
                try {
                    perform(task)
                } catch (e: CancellationException) {
                    // The system stopped the work: this is not a failure of the image.
                    withContext(NonCancellable) { tasks.release(task.imageId) }
                    throw e
                } catch (e: SQLException) {
                    // Such as a full phone: the image has nothing to do with it either.
                    tasks.release(task.imageId)
                    throw e
                }
            }
        }

        private suspend fun perform(task: OcrTask) =
            when (task) {
                is OcrTask.Read -> read(task)
                is OcrTask.Reduce -> reduce(task)
                is OcrTask.Extract -> tasks.extract(task.imageId)
            }

        private suspend fun read(task: OcrTask.Read) {
            val reading = recognize(task)
            if (reading == null) {
                tasks.fail(task.imageId)
            } else {
                tasks.saveReading(task.imageId, reading.text, reading.codes)
            }
        }

        /** Returns null when the image cannot be read: the queue then goes on with the others. */
        private suspend fun recognize(task: OcrTask.Read): ImageReading? =
            try {
                engine.read(images.imageFile(task.fileName))
            } catch (e: CancellationException) {
                throw e
            } catch (e: RecognitionException) {
                Log.w(TAG, "Image ${task.imageId} not read: ${e.message}")
                null
            } catch (expected: RuntimeException) {
                // The engine is not ours: whatever it throws must not stop the queue. Only the kind of failure is
                // logged, because the message could contain what is written on the image.
                Log.w(TAG, "Image ${task.imageId} not read: ${expected.javaClass.name}")
                null
            }

        private suspend fun reduce(task: OcrTask.Reduce) {
            val reduced =
                when (val result = images.reduce(task.fileName, task.quality)) {
                    is Outcome.Success -> {
                        result.value
                    }

                    // The document stays complete, only heavier.
                    is Outcome.Failure -> {
                        Log.w(TAG, "Image ${task.imageId} not reduced: ${result.error}")
                        null
                    }
                }
            tasks.saveReduction(task.imageId, reduced)
        }
    }
