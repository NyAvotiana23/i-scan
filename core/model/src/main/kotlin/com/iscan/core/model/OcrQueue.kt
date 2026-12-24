package com.iscan.core.model

/** Background work on images. Screens follow it through [Document.ocrStatus] and [ImageContent.status]. */
interface OcrQueue {
    /** Starts the work if it is not running. Call it after adding work and when the application starts. */
    fun start()
}

/** One step of the queue. */
sealed interface OcrTask {
    val imageId: Long

    /** Read text and codes, then save them. */
    data class Read(
        override val imageId: Long,
        val fileName: String,
    ) : OcrTask

    /** The image was read, but not reduced yet to the quality of its category. */
    data class Reduce(
        override val imageId: Long,
        val fileName: String,
        val quality: ImageQuality,
    ) : OcrTask

    /** Apply the current rules to the saved text. */
    data class Extract(
        override val imageId: Long,
    ) : OcrTask
}

/** Persistent state of the queue, used by the worker only. */
interface OcrTaskStore {
    /**
     * Puts back the images left running by a killed process, and gives up the steps that stopped it too often.
     * Only call it when no other worker runs.
     */
    suspend fun recover()

    /** Returns the next step, or null when nothing is left, and counts an attempt. */
    suspend fun next(): OcrTask?

    /** Saves what was read and finds the values, in one transaction. */
    suspend fun saveReading(
        imageId: Long,
        text: RecognizedText,
        codes: List<DetectedCode>,
    )

    /** Records a failure: the image is tried again later, then marked in error after a few attempts. */
    suspend fun fail(imageId: Long)

    /** Puts back a step that was interrupted, without counting an attempt. */
    suspend fun release(imageId: Long)

    /** Records the size of the reduced image, or null when the reduction failed and the image stays as it is. */
    suspend fun saveReduction(
        imageId: Long,
        image: StoredImage?,
    )

    suspend fun extract(imageId: Long)
}
