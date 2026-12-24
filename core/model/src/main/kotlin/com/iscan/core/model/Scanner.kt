package com.iscan.core.model

/** What the scanner needs to open. Only the scanner that made it can read it. */
interface ScanLaunch

/** Steps before the scanner can open. */
sealed interface ScanPreparation {
    /** Google Play services is downloading the scanner; [percent] is null while unknown. */
    data class Downloading(
        val percent: Int?,
    ) : ScanPreparation

    /** The scanner can open now. */
    data class Ready(
        val launch: ScanLaunch,
    ) : ScanPreparation

    data class Unavailable(
        val problem: ScannerProblem,
    ) : ScanPreparation
}

/** Why the scanner cannot open. */
enum class ScannerProblem {
    PLAY_SERVICES_MISSING,

    /** Not enough memory or an unsupported system. */
    DEVICE_UNSUPPORTED,

    /** Usually no network or no space: the user can try again. */
    DOWNLOAD_FAILED,

    UNKNOWN,
}

/** What the scanner gave back. */
sealed interface ScanResult {
    data class Scanned(
        val images: List<ImageUri>,
    ) : ScanResult

    data object Cancelled : ScanResult

    data object Failed : ScanResult
}
