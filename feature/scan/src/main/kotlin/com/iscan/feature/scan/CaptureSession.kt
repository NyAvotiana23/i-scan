package com.iscan.feature.scan

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.model.BatchId
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.ImageUri
import com.iscan.core.model.SavedScan

private const val TARGET = "target"
private const val TARGET_ID = "targetId"
private const val STEP = "step"
private const val IMAGES = "images"
private const val BATCH = "batch"
private const val DOCUMENT = "savedDocument"
private const val MISSING_IMAGES = "missingImages"
private const val FIRST_PART = "firstPartId"
private const val LOW_SPACE = "ignoresLowSpace"
private const val SOURCE = "source"
private const val CONFIRMED = "wasConfirmed"
private const val IS_PHOTO = "isPhoto"
private const val PHOTO = "photo"

/** What must survive if Android kills the application behind the scanner. Starts with the values of the route. */
internal class CaptureSession(
    private val savedState: SavedStateHandle,
) {
    /** The constant names are saved: never rename one. */
    enum class Step { PREPARING, SCANNING, SAVING, SAVED }

    val target: ScanTarget
        get() = checkNotNull(savedState[TARGET])

    val targetId: Long
        get() = checkNotNull(savedState[TARGET_ID])

    var step: Step
        get() = savedState[STEP] ?: Step.PREPARING
        set(value) {
            savedState[STEP] = value
        }

    /** Images received and not saved yet. */
    var images: List<ImageUri>
        get() = savedState.get<Array<String>>(IMAGES).orEmpty().map(::ImageUri)
        set(value) {
            savedState[IMAGES] = value.map { it.value }.toTypedArray()
        }

    /** One identifier per opening of the scanner: saving the same scan twice cannot create two documents. */
    val batchId: BatchId
        get() = BatchId(checkNotNull(savedState[BATCH]))

    /** Last scan saved from this screen, when it has a document to show. */
    var saved: SavedScan?
        get() {
            val documentId: Long = savedState[DOCUMENT] ?: return null
            return SavedScan(documentId, savedState.get<IntArray>(MISSING_IMAGES).orEmpty())
        }
        set(value) {
            savedState[DOCUMENT] = value?.documentId
            savedState[MISSING_IMAGES] = value?.missingImages?.toIntArray()
        }

    /** First face or page of the last saved scan. */
    var firstPartId: Long?
        get() = savedState[FIRST_PART]
        set(value) {
            savedState[FIRST_PART] = value
        }

    var ignoresLowSpace: Boolean
        get() = savedState[LOW_SPACE] ?: false
        set(value) {
            savedState[LOW_SPACE] = value
        }

    /** Where [images] come from. */
    val source: DocumentSource
        get() = savedState[SOURCE] ?: DocumentSource.SCAN

    /** The confirmation has been shown: what is added from it comes back to it. */
    var wasConfirmed: Boolean
        get() = savedState[CONFIRMED] ?: false
        set(value) {
            savedState[CONFIRMED] = value
        }

    /** Chosen when the screen opens: it stays the same if Android recreates it. */
    var isPhoto: Boolean?
        get() = savedState[IS_PHOTO]
        set(value) {
            savedState[IS_PHOTO] = value
        }

    /** Where the camera writes the photo being taken. */
    var photo: String?
        get() = savedState[PHOTO]
        set(value) {
            savedState[PHOTO] = value
        }

    fun startBatch(source: DocumentSource) {
        savedState[BATCH] = BatchId.random().value
        savedState[SOURCE] = source
    }

    fun aimAt(
        newTarget: ScanTarget,
        id: Long,
    ) {
        savedState[TARGET] = newTarget
        savedState[TARGET_ID] = id
    }
}

private fun IntArray?.orEmpty(): List<Int> = this?.toList() ?: emptyList()
