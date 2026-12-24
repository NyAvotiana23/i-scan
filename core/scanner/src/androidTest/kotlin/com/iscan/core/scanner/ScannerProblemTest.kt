package com.iscan.core.scanner

import androidx.test.ext.junit.runners.AndroidJUnit4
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
                MlKitException("", MlKitException.UNSUPPORTED) to ScannerProblem.DEVICE_UNSUPPORTED,
                MlKitException("", MlKitException.UNAVAILABLE) to ScannerProblem.DOWNLOAD_FAILED,
                MlKitException("", MlKitException.NETWORK_ISSUE) to ScannerProblem.DOWNLOAD_FAILED,
                MlKitException("", MlKitException.INTERNAL) to ScannerProblem.UNKNOWN,
                ModuleDownloadException() to ScannerProblem.DOWNLOAD_FAILED,
                IllegalStateException() to ScannerProblem.UNKNOWN,
            )

        expected.forEach { (cause, problem) -> assertEquals(problem, scannerProblemOf(cause)) }
    }
}
