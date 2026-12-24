package com.iscan.core.scanner

import android.app.Activity
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.ImageUri
import com.iscan.core.model.ScanPreparation
import com.iscan.core.model.ScanResult
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScanContractTest {
    private val contract = MlKitScanContract()

    @Test
    fun leavingTheScannerIsACancellation() {
        assertEquals(ScanResult.Cancelled, contract.parseResult(Activity.RESULT_CANCELED, null))
    }

    @Test
    fun aScannerThatCannotOpenOrGivesNothingIsAFailure() {
        val refused = Intent().putExtra(StartIntentSenderForResult.EXTRA_SEND_INTENT_EXCEPTION, "refused")

        assertEquals(ScanResult.Failed, contract.parseResult(Activity.RESULT_CANCELED, refused))
        assertEquals(ScanResult.Failed, contract.parseResult(Activity.RESULT_OK, null))
        assertEquals(ScanResult.Failed, contract.parseResult(Activity.RESULT_OK, Intent()))
    }

    @Test
    fun theFakeScannerAnswersWithoutOpeningAScreen() {
        val scanned = ScanResult.Scanned(listOf(ImageUri("file:///a.jpg")))
        val scanner = FakeDocumentScanner(scanned)
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        val ready = scanner.preparation.single() as ScanPreparation.Ready

        assertEquals(scanned, scanner.contract.getSynchronousResult(context, ready.launch)?.value)
    }
}
