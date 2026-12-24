package com.iscan.feature.scan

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
    ) : CaptureState

    /** Nothing more to do here: the screen must close. */
    data object Closed : CaptureState
}
