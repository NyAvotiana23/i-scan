package com.iscan.app

import android.app.ActivityManager
import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupService
import com.iscan.core.model.BackupState
import com.iscan.core.model.isActive
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Android stops ordinary work after ten minutes: a large backup must not be ordinary work. */
@HiltAndroidTest
class BackupForegroundTest {
    @get:Rule(order = 0)
    val emptyDatabase = EmptyDatabaseRule()

    @get:Rule(order = 1)
    val hilt = HiltAndroidRule(this)

    @Inject
    lateinit var service: BackupService

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Suppress("DEPRECATION") // Still answers for the services of the application itself.
    private fun isInForeground() =
        context
            .getSystemService(ActivityManager::class.java)
            .getRunningServices(Int.MAX_VALUE)
            .any { it.service.className.endsWith("SystemForegroundService") && it.foreground }

    @Test
    fun theWorkIsInTheForeground() {
        hilt.inject()
        ActivityScenario.launch(MainActivity::class.java).use {
            runBlocking {
                service.cancel()
                service.dismiss()
                // Nothing comes out of this file until its other end is closed.
                val (output, input) = ParcelFileDescriptor.createPipe()
                service.check("file:///proc/self/fd/${output.fd}")
                try {
                    withTimeout(20.seconds) { while (!isInForeground()) delay(50.milliseconds) }
                } finally {
                    input.close()
                }
                val end = withTimeout(20.seconds) { service.state.first { !it.isActive && it != BackupState.Idle } }
                assertEquals(BackupState.Failed(BackupError.NOT_A_BACKUP), end)
                withTimeout(20.seconds) { while (isInForeground()) delay(50.milliseconds) }
                output.close()
                service.dismiss()
            }
        }
    }
}
