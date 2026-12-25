package com.iscan.app

import android.app.Application
import android.util.Log
import com.iscan.core.importer.ImportService
import com.iscan.core.model.ExportService
import com.iscan.core.model.OcrQueue
import com.iscan.core.model.ScanRecovery
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TAG = "IScanApplication"

@HiltAndroidApp
class IScanApplication : Application() {
    @Inject
    lateinit var scanRecovery: ScanRecovery

    @Inject
    lateinit var ocrQueue: OcrQueue

    @Inject
    lateinit var importService: ImportService

    @Inject
    lateinit var exportService: ExportService

    // The application must open even if this fails: the next start tries again.
    private val logFailure =
        CoroutineExceptionHandler { _, cause ->
            // Only the kind of failure: its message could contain scanned text or addresses.
            Log.e(TAG, "Startup recovery failed: ${cause.javaClass.simpleName}")
        }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + logFailure)

    override fun onCreate() {
        super.onCreate()
        scope.launch { scanRecovery.resumeAtStartup() }
        // Finishes what a closed application left, and reads the documents saved before version 0.3.0.
        scope.launch { ocrQueue.start() }
        scope.launch { importService.resume() }
        scope.launch { exportService.resume() }
    }
}
