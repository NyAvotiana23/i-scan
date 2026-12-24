package com.iscan.core.scanner

import android.app.Activity
import androidx.activity.result.contract.ActivityResultContract
import com.iscan.core.model.ScanLaunch
import com.iscan.core.model.ScanPreparation
import com.iscan.core.model.ScanResult
import kotlinx.coroutines.flow.Flow

/**
 * Opens a document scanner.
 *
 * The result goes through an [ActivityResultContract] rather than a suspending function: Android can kill
 * the application while the scanner is on screen, and only a registered contract still gets the images then.
 */
interface DocumentScanner {
    /** To register with `rememberLauncherForActivityResult`. */
    val contract: ActivityResultContract<ScanLaunch, ScanResult>

    /** Emits the preparation steps and ends with `Ready` or `Unavailable`; [pageLimit] is at least 1. */
    fun prepare(
        activity: Activity,
        pageLimit: Int,
    ): Flow<ScanPreparation>
}
