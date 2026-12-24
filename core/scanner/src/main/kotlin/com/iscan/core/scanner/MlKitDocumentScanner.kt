package com.iscan.core.scanner

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContract
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.iscan.core.model.ScanLaunch
import com.iscan.core.model.ScanPreparation
import com.iscan.core.model.ScanResult
import com.iscan.core.model.ScannerProblem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

private const val TAG = "MlKitDocumentScanner"

/** ML Kit Document Scanner, whose screens and models are delivered by Google Play services. */
class MlKitDocumentScanner
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : DocumentScanner {
        override val contract: ActivityResultContract<ScanLaunch, ScanResult> = MlKitScanContract()

        override fun prepare(
            activity: Activity,
            pageLimit: Int,
        ): Flow<ScanPreparation> =
            flow {
                val playServices = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
                if (playServices != ConnectionResult.SUCCESS) {
                    emit(ScanPreparation.Unavailable(ScannerProblem.PLAY_SERVICES_MISSING))
                    return@flow
                }
                val scanner = GmsDocumentScanning.getClient(optionsFor(pageLimit))
                val installer = ModuleInstall.getClient(context)
                if (!installer.areModulesAvailable(scanner).await().areModulesAvailable()) {
                    emitAll(installer.download(scanner).map { ScanPreparation.Downloading(it) })
                }
                val request = IntentSenderRequest.Builder(scanner.getStartScanIntent(activity).await()).build()
                emit(ScanPreparation.Ready(MlKitScanLaunch(request)))
            }.catch { cause ->
                // Whatever Google Play services throws, the user gets an explanation instead of a crash.
                Log.w(TAG, "Scanner unavailable", cause)
                emit(ScanPreparation.Unavailable(scannerProblemOf(cause)))
            }

        private fun optionsFor(pageLimit: Int): GmsDocumentScannerOptions =
            GmsDocumentScannerOptions
                .Builder()
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .setGalleryImportAllowed(true)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setPageLimit(pageLimit)
                .build()
    }

internal fun scannerProblemOf(cause: Throwable): ScannerProblem =
    when {
        cause is ModuleDownloadException -> ScannerProblem.DOWNLOAD_FAILED
        cause !is MlKitException -> ScannerProblem.UNKNOWN
        cause.errorCode == MlKitException.UNSUPPORTED -> ScannerProblem.DEVICE_UNSUPPORTED
        cause.errorCode in DOWNLOAD_ERRORS -> ScannerProblem.DOWNLOAD_FAILED
        else -> ScannerProblem.UNKNOWN
    }

private val DOWNLOAD_ERRORS =
    setOf(MlKitException.UNAVAILABLE, MlKitException.NETWORK_ISSUE, MlKitException.NOT_ENOUGH_SPACE)
