package com.iscan.feature.scan

import com.iscan.core.model.BatchId
import com.iscan.core.model.Document
import com.iscan.core.model.DocumentError
import com.iscan.core.model.ScanLaunch
import com.iscan.core.model.ScannerProblem

internal sealed interface CaptureState {
    /** Before the scanner opens. */
    data object Preparing : CaptureState

    data class Downloading(
        val percent: Int?,
    ) : CaptureState

    data object LowSpace : CaptureState

    data class Unavailable(
        val problem: ScannerProblem,
    ) : CaptureState

    /** The screen must open the scanner now, once. */
    data class Ready(
        val launch: ScanLaunch,
    ) : CaptureState

    /** The scanner is on top of the application. */
    data object Scanning : CaptureState

    data class Saving(
        val imageCount: Int,
    ) : CaptureState

    /** The images are still there: saving can be tried again. */
    data class NotSaved(
        val error: DocumentError,
    ) : CaptureState

    /** The category, document or part was deleted meanwhile, or has no room left. */
    data object TargetMissing : CaptureState

    data class Saved(
        val document: Document,
        /** Positions of the unreadable images among those just scanned, starting at 1. */
        val missingImages: List<Int>,
        /** First face or page just scanned: a book can already have others. */
        val firstPartId: Long? = null,
    ) : CaptureState

    /** Nothing more to do here: the screen must close. */
    data object Closed : CaptureState
}

/** Leaving now would lose the images that the scanner is about to give, or hide a failure to save them. */
internal val CaptureState.mustStay: Boolean
    get() = this is CaptureState.Ready || this == CaptureState.Scanning || this is CaptureState.Saving

/** The images are safe on the phone, and wait on the home screen. */
internal val CaptureState.canWait: Boolean
    get() = pendingBatch != null

internal val CaptureState.pendingBatch: BatchId?
    get() = ((this as? CaptureState.NotSaved)?.error as? DocumentError.Storage)?.pendingBatch
