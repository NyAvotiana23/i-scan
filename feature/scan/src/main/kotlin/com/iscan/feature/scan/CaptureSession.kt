package com.iscan.feature.scan

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.model.ImageUri

private const val TARGET = "target"
private const val TARGET_ID = "targetId"
private const val STEP = "step"
private const val IMAGES = "images"
private const val DOCUMENT = "savedDocument"
private const val LOW_SPACE = "ignoresLowSpace"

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

    /** Last document saved from this screen. */
    var savedDocumentId: Long?
        get() = savedState[DOCUMENT]
        set(value) {
            savedState[DOCUMENT] = value
        }

    var ignoresLowSpace: Boolean
        get() = savedState[LOW_SPACE] ?: false
        set(value) {
            savedState[LOW_SPACE] = value
        }

    fun aimAt(
        newTarget: ScanTarget,
        id: Long,
    ) {
        savedState[TARGET] = newTarget
        savedState[TARGET_ID] = id
    }
}
