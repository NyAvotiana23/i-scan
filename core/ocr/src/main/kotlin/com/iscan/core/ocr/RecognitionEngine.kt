package com.iscan.core.ocr

import com.iscan.core.model.DetectedCode
import com.iscan.core.model.RecognizedText
import java.io.File

/** What was found on one image. */
data class ImageReading(
    val text: RecognizedText,
    val codes: List<DetectedCode>,
)

/** The image could not be read. The message never contains what is written on it. */
class RecognitionException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/** Reads the text and the codes of an image, on the phone. */
interface RecognitionEngine {
    /** Reads an upright image. Throws [RecognitionException] when it fails. */
    suspend fun read(image: File): ImageReading
}
