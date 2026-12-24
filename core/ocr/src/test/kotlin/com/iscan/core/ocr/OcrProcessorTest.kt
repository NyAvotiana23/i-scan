package com.iscan.core.ocr

import android.database.SQLException
import com.iscan.core.model.DetectedCode
import com.iscan.core.model.ImageQuality
import com.iscan.core.model.OcrTask
import com.iscan.core.model.OcrTaskStore
import com.iscan.core.model.RecognizedText
import com.iscan.core.model.StoredImage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrProcessorTest {
    private val events = mutableListOf<String>()
    private val queue = ArrayDeque<OcrTask>()
    private val engine = FakeRecognitionEngine()
    private val images = FakeReducer(events)
    private val processor = OcrProcessor(Tasks(), images, engine)

    @Test
    fun aFailureDoesNotStopTheQueue() =
        runTest {
            queue += listOf(OcrTask.Read(1, "a"), OcrTask.Read(2, "b"))
            engine.readings["b"] = readingOf("Bonjour")
            engine.onRead = { if (it.name == "a") throw RecognitionException("Damaged") }

            processor.run()

            assertEquals(listOf("recover", "fail 1", "save 2 Bonjour"), events)
        }

    @Test
    fun anUnexpectedErrorOfTheEngineDoesNotStopTheQueue() =
        runTest {
            queue += listOf(OcrTask.Read(1, "a"), OcrTask.Read(2, "b"))
            engine.readings["b"] = readingOf("Bonjour")
            engine.onRead = { if (it.name == "a") error("Unexpected") }

            processor.run()

            assertEquals(listOf("recover", "fail 1", "save 2 Bonjour"), events)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aStoppedReadingIsPutBackWithoutCountingAFailure() =
        runTest {
            queue += OcrTask.Read(1, "a")
            engine.onRead = { awaitCancellation() }

            val job = launch { processor.run() }
            runCurrent()
            job.cancel()
            job.join()

            assertEquals(listOf("recover", "release 1"), events)
        }

    @Test
    fun anImageThatCannotBeReducedIsKeptAsItIs() =
        runTest {
            queue += OcrTask.Reduce(1, "big", ImageQuality.STANDARD)
            queue += OcrTask.Reduce(2, "damaged", ImageQuality.LIGHT)
            queue += OcrTask.Extract(3)

            processor.run()

            assertEquals(
                listOf(
                    "recover",
                    "reduce big STANDARD",
                    "reduced 1 big",
                    "reduce damaged LIGHT",
                    "reduced 2 null",
                    "extract 3",
                ),
                events,
            )
        }

    @Test
    fun aFullPhoneIsNotAFailureOfTheImage() =
        runTest {
            queue += OcrTask.Read(1, "a")
            saveError = SQLException()

            val error = runCatching { processor.run() }.exceptionOrNull()

            assertTrue(error is SQLException)
            assertEquals(listOf("recover", "release 1"), events)
        }

    private var saveError: SQLException? = null

    private inner class Tasks : OcrTaskStore {
        override suspend fun recover() {
            events += "recover"
        }

        override suspend fun next(): OcrTask? = queue.removeFirstOrNull()

        override suspend fun saveReading(
            imageId: Long,
            text: RecognizedText,
            codes: List<DetectedCode>,
        ) {
            saveError?.let { throw it }
            events += "save $imageId ${text.text}"
        }

        override suspend fun fail(imageId: Long) {
            events += "fail $imageId"
        }

        override suspend fun release(imageId: Long) {
            events += "release $imageId"
        }

        override suspend fun saveReduction(
            imageId: Long,
            image: StoredImage?,
        ) {
            events += "reduced $imageId ${image?.name}"
        }

        override suspend fun extract(imageId: Long) {
            events += "extract $imageId"
        }
    }
}
