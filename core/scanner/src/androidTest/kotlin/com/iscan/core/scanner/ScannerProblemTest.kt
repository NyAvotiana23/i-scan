package com.iscan.core.scanner

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusCodes.INSUFFICIENT_STORAGE
import com.google.mlkit.common.MlKitException
import com.iscan.core.model.ScannerProblem
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScannerProblemTest {
    @Test
    fun explainsEachFailure() {
        val expected =
            mapOf(
                MlKitException("test", MlKitException.UNSUPPORTED) to ScannerProblem.DEVICE_UNSUPPORTED,
                MlKitException("test", MlKitException.UNAVAILABLE) to ScannerProblem.DOWNLOAD_FAILED,
                MlKitException("test", MlKitException.NETWORK_ISSUE) to ScannerProblem.DOWNLOAD_FAILED,
                MlKitException("test", MlKitException.INTERNAL) to ScannerProblem.UNKNOWN,
                MlKitException("test", MlKitException.NOT_ENOUGH_SPACE) to ScannerProblem.NOT_ENOUGH_SPACE,
                ApiException(Status(INSUFFICIENT_STORAGE)) to ScannerProblem.NOT_ENOUGH_SPACE,
                ApiException(Status(CommonStatusCodes.NETWORK_ERROR)) to ScannerProblem.DOWNLOAD_FAILED,
                ModuleDownloadException(INSUFFICIENT_STORAGE) to ScannerProblem.NOT_ENOUGH_SPACE,
                ModuleDownloadException(CommonStatusCodes.CANCELED) to ScannerProblem.DOWNLOAD_FAILED,
                IllegalStateException() to ScannerProblem.UNKNOWN,
            )

        expected.forEach { (cause, problem) -> assertEquals(problem, scannerProblemOf(cause)) }
    }

    @Test
    fun distinguishesTheStatesOfPlayServices() {
        val expected =
            mapOf(
                ConnectionResult.SERVICE_MISSING to ScannerProblem.PLAY_SERVICES_MISSING,
                ConnectionResult.SERVICE_DISABLED to ScannerProblem.PLAY_SERVICES_DISABLED,
                ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED to ScannerProblem.PLAY_SERVICES_OUTDATED,
            )

        expected.forEach { (result, problem) -> assertEquals(problem, playServicesProblemOf(result)) }
    }
}
