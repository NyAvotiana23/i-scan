package com.iscan.core.scanner

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.iscan.core.model.ImageUri
import com.iscan.core.model.ScanLaunch
import com.iscan.core.model.ScanResult

internal class MlKitScanLaunch(
    val request: IntentSenderRequest,
) : ScanLaunch

internal class MlKitScanContract : ActivityResultContract<ScanLaunch, ScanResult>() {
    private val sender = StartIntentSenderForResult()

    override fun createIntent(
        context: Context,
        input: ScanLaunch,
    ): Intent {
        require(input is MlKitScanLaunch) { "This launch was made by another scanner" }
        return sender.createIntent(context, input.request)
    }

    override fun parseResult(
        resultCode: Int,
        intent: Intent?,
    ): ScanResult {
        val couldNotOpen = intent?.hasExtra(StartIntentSenderForResult.EXTRA_SEND_INTENT_EXCEPTION) == true
        if (resultCode == Activity.RESULT_CANCELED && !couldNotOpen) return ScanResult.Cancelled
        val pages =
            intent
                ?.takeIf { resultCode == Activity.RESULT_OK }
                ?.let(GmsDocumentScanningResult::fromActivityResultIntent)
                ?.pages
                .orEmpty()
        return if (pages.isEmpty()) {
            ScanResult.Failed
        } else {
            ScanResult.Scanned(pages.map { ImageUri(it.imageUri.toString()) })
        }
    }
}
