package com.iscan.core.ocr

import com.iscan.core.model.DetectedCode
import com.iscan.core.model.RecognizedText
import com.iscan.core.model.RelativeBox
import com.iscan.core.model.TextLine
import java.io.File

private const val LINE_HEIGHT = 0.05f

/** An engine that gives prepared answers, by file name. Other images have no text. */
class FakeRecognitionEngine : RecognitionEngine {
    val readings = mutableMapOf<String, ImageReading>()

    /** Runs before each answer; it can throw, or wait. */
    var onRead: suspend (File) -> Unit = {}

    /** Names of the images read, in order. */
    val read = mutableListOf<String>()

    override suspend fun read(image: File): ImageReading {
        read += image.name
        onRead(image)
        return readings[image.name] ?: readingOf("")
    }
}

/** A reading with one block per paragraph of [text]. */
fun readingOf(
    text: String,
    codes: List<DetectedCode> = emptyList(),
): ImageReading {
    var row = 0
    val lines =
        text.split("\n\n").flatMapIndexed { block, paragraph ->
            paragraph.lines().filter(String::isNotEmpty).mapIndexed { line, content ->
                TextLine(block, line, content, confidence = null, RelativeBox(0f, LINE_HEIGHT * row++, 1f, LINE_HEIGHT))
            }
        }
    return ImageReading(RecognizedText(lines, engine = "fake"), codes)
}
