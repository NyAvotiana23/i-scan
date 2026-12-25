package com.iscan.core.importer

import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class StartPolicyTest {
    private fun work(
        state: WorkInfo.State,
        attempts: Int = 0,
    ) = WorkInfo(UUID.randomUUID(), state, tags = emptySet(), runAttemptCount = attempts)

    @Test
    fun onlyTheWaitAfterAFailureIsReplaced() {
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, startPolicy(emptyList()))
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, startPolicy(listOf(work(WorkInfo.State.ENQUEUED))))
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, startPolicy(listOf(work(WorkInfo.State.RUNNING, 2))))
        assertEquals(
            ExistingWorkPolicy.REPLACE,
            startPolicy(listOf(work(WorkInfo.State.ENQUEUED, 1), work(WorkInfo.State.BLOCKED))),
        )
    }
}
