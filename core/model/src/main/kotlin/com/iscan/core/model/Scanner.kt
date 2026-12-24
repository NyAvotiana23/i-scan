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

    /** Installed, but turned off in the settings of the phone. */
    PLAY_SERVICES_DISABLED,

    /** Too old, or being updated. */
    PLAY_SERVICES_OUTDATED,

    /** Not enough memory or an unsupported system. */
    DEVICE_UNSUPPORTED,

    /** Not enough space to download the scanner. */
    NOT_ENOUGH_SPACE,

    /** Usually no network: the user can try again. */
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
