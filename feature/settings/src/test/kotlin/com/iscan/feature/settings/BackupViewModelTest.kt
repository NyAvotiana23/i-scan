package com.iscan.feature.settings

import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupService
import com.iscan.core.model.BackupState
import com.iscan.core.model.BackupSummary
import com.iscan.core.ui.testing.FakeDocumentRepository
import com.iscan.core.ui.testing.FakeScanRecovery
import com.iscan.core.ui.testing.MainDispatcherRule
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class BackupViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private var restorations = 0

    private val service =
        object : BackupService {
            override val state = MutableStateFlow<BackupState>(BackupState.Ready(BackupSummary(0, 1, 1)))

            override suspend fun save(uri: String) = Unit

            override suspend fun check(uri: String) = Unit

            override suspend fun restore() {
                restorations++
                // The application is closed.
                awaitCancellation()
            }

            override suspend fun cancel() = Unit

            override suspend fun dismiss() = Unit

            override suspend fun resume() = Unit
        }

    @Test
    fun `a second tap does not restore twice`() {
        val model = BackupViewModel(service, FakeDocumentRepository(), FakeScanRecovery())

        model.restore()
        model.restore()

        assertEquals(1, restorations)
        assertEquals(true, model.isRestoring.value)
    }

    @Test
    fun `every failure says something else`() {
        val texts = BackupError.entries.map(::backupErrorText)

        assertEquals(texts.size, texts.toSet().size)
    }
}
