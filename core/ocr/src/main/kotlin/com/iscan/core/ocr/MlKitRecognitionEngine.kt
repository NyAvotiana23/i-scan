package com.iscan.core.ocr

import android.content.Context
import android.graphics.Rect
import androidx.core.net.toUri
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.iscan.core.extraction.sortForReading
import com.iscan.core.model.DetectedCode
import com.iscan.core.model.RecognizedText
import com.iscan.core.model.RelativeBox
import com.iscan.core.model.TextLine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val ENGINE_NAME = "mlkit-text-recognition-v2"

private val FORMAT_NAMES =
    mapOf(
        Barcode.FORMAT_QR_CODE to "QR_CODE",
        Barcode.FORMAT_AZTEC to "AZTEC",
        Barcode.FORMAT_CODABAR to "CODABAR",
        Barcode.FORMAT_CODE_39 to "CODE_39",
        Barcode.FORMAT_CODE_93 to "CODE_93",
        Barcode.FORMAT_CODE_128 to "CODE_128",
        Barcode.FORMAT_DATA_MATRIX to "DATA_MATRIX",
        Barcode.FORMAT_EAN_8 to "EAN_8",
        Barcode.FORMAT_EAN_13 to "EAN_13",
        Barcode.FORMAT_ITF to "ITF",
        Barcode.FORMAT_PDF417 to "PDF417",
        Barcode.FORMAT_UPC_A to "UPC_A",
        Barcode.FORMAT_UPC_E to "UPC_E",
    )

/** ML Kit, with the models shipped in the application: it works without network. */
@Singleton
internal class MlKitRecognitionEngine
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : RecognitionEngine {
        private val textRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
        private val barcodeScanner by lazy { BarcodeScanning.getClient() }

        override suspend fun read(image: File): ImageReading =
            withContext(Dispatchers.Default) {
                try {
                    val input = InputImage.fromFilePath(context, image.toUri())
                    // Both run at the same time, each on its own thread.
                    val reading = textRecognizer.process(input)
                    val scanning = barcodeScanner.process(input)
                    val text = reading.await()
                    val codes = scanning.await()
                    ImageReading(
                        text = RecognizedText(text.toLines(input.width, input.height), ENGINE_NAME),
                        codes = codes.mapNotNull { it.toModel() }.distinct(),
                    )
                } catch (e: IOException) {
                    throw RecognitionException("The image cannot be opened", e)
                } catch (e: MlKitException) {
                    throw RecognitionException("ML Kit failed with code ${e.errorCode}", e)
                } catch (e: OutOfMemoryError) {
                    throw RecognitionException("Not enough memory", e)
                }
            }
    }

private fun Text.toLines(
    width: Int,
    height: Int,
): List<TextLine> =
    sortForReading(textBlocks) { it.boundingBox.relativeTo(width, height) }.flatMapIndexed { blockIndex, block ->
        block.lines.mapIndexed { lineIndex, line ->
            TextLine(
                block = blockIndex,
                line = lineIndex,
                text = line.text,
                // Zero means that the engine gives none.
                confidence = line.confidence.takeIf { it > 0f },
                box = line.boundingBox.relativeTo(width, height),
            )
        }
    }

/** The engine can place a box slightly outside of the image. */
private fun Rect?.relativeTo(
    width: Int,
    height: Int,
): RelativeBox {
    if (this == null) return RelativeBox(x = 0f, y = 0f, width = 0f, height = 0f)
    val x = (left.toFloat() / width).coerceIn(0f, 1f)
    val y = (top.toFloat() / height).coerceIn(0f, 1f)
    return RelativeBox(
        x = x,
        y = y,
        width = (right.toFloat() / width).coerceIn(x, 1f) - x,
        height = (bottom.toFloat() / height).coerceIn(y, 1f) - y,
    )
}

/** A code without text, such as binary data, cannot be shown or exported. */
private fun Barcode.toModel(): DetectedCode? = rawValue?.let { DetectedCode(FORMAT_NAMES[format] ?: "UNKNOWN", it) }
