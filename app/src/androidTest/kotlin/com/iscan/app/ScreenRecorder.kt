package com.iscan.app

import android.graphics.Bitmap
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.accessibility.disableAccessibilityChecks
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.Parameters
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityValidator
import com.google.android.apps.common.testing.accessibility.framework.utils.contrast.BitmapImage
import java.io.File

private const val IMAGE_LOADING_MS = 1_500L

/**
 * Takes a picture of a screen, then runs on it the checks of the Google Accessibility Scanner: names, size of the
 * targets, contrasts. Everything goes to the folder published by the CI.
 */
class ScreenRecorder(
    private val compose: ComposeTestRule,
    private val look: String,
) {
    private val folder =
        File(checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")))
    private val problems = mutableListOf<String>()

    /** Picture of the whole screen, system bars and dialogs included. */
    fun capture(name: String) {
        compose.waitForIdle()
        // Images are decoded outside of Compose, which does not wait for them.
        Thread.sleep(IMAGE_LOADING_MS)
        val picture = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(folder, "$look-$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        check(name, picture)
    }

    /** All the problems of a tour at once: each run on an emulator is long. */
    fun assertAccessible() {
        File(folder, "$look-accessibilite.txt").writeText(problems.joinToString("\n"))
        val errors =
            problems.filter { it.startsWith(AccessibilityCheckResultType.ERROR.name) && CALENDAR !in it }
        if (errors.isNotEmpty()) throw AssertionError(errors.joinToString("\n", prefix = "${errors.size} errors\n"))
    }

    private fun check(
        name: String,
        picture: Bitmap,
    ) {
        // The checks read the pixels to measure the contrasts.
        val pixels = checkNotNull(picture.copy(Bitmap.Config.ARGB_8888, false))
        val validator =
            AccessibilityValidator()
                .setRunChecksFromRootView(true)
                .setThrowExceptionFor(null)
                .setParameters(Parameters().apply { putScreenCapture(BitmapImage(pixels)) })
                .addCheckListener(
                    AccessibilityValidator.AccessibilityCheckListener { _, results ->
                        problems += results.filter { it.type in REPORTED }.map { it.describe(name) }
                    },
                )
        compose.enableAccessibilityChecks(validator)
        // The last window: what is behind a dialog cannot be used.
        compose.onAllNodes(isRoot()).onLast().tryPerformAccessibilityChecks()
        compose.disableAccessibilityChecks()
    }

    private fun AccessibilityViewCheckResult.describe(screen: String): String {
        val what = element?.run { text ?: contentDescription ?: className }
        return "$type | $screen | ${sourceCheckClass.simpleName} | $what ${element?.boundsInScreen} | $message"
    }

    private companion object {
        /** The days of the Material calendar are 46 dp wide with very large fonts. The date can be typed instead. */
        const val CALENDAR = "| export-date | TouchTargetSizeCheck |"
        val REPORTED = setOf(AccessibilityCheckResultType.ERROR, AccessibilityCheckResultType.WARNING)
    }
}
