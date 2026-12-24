package com.iscan.core.scanner

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import com.iscan.core.model.ScanLaunch
import com.iscan.core.model.ScanPreparation
import com.iscan.core.model.ScanResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow

/** Gives [result] back at once, without opening any screen. */
class FakeDocumentScanner(
    var result: ScanResult = ScanResult.Cancelled,
) : DocumentScanner {
    private object Launch : ScanLaunch

    /** What [prepare] emits; replace it to test a download or an unavailable scanner. */
    var preparation: List<ScanPreparation> = listOf(ScanPreparation.Ready(Launch))

    /** Page limits received, oldest first. */
    val pageLimits = mutableListOf<Int>()

    override val contract =
        object : ActivityResultContract<ScanLaunch, ScanResult>() {
            override fun getSynchronousResult(
                context: Context,
                input: ScanLaunch,
            ): SynchronousResult<ScanResult> = SynchronousResult(result)

            override fun createIntent(
                context: Context,
                input: ScanLaunch,
            ): Intent = error("The fake scanner never opens a screen")

            override fun parseResult(
                resultCode: Int,
                intent: Intent?,
            ): ScanResult = result
        }

    override fun prepare(
        activity: Activity,
        pageLimit: Int,
    ): Flow<ScanPreparation> {
        pageLimits += pageLimit
        return preparation.asFlow()
    }
}
