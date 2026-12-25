package com.iscan.core.export

import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class ResumePolicyTest {
    private fun work(
        state: WorkInfo.State,
        attempts: Int = 0,
    ) = WorkInfo(UUID.randomUUID(), state, tags = emptySet(), runAttemptCount = attempts)

    @Test
    fun `replaces only the wait after an interruption`() {
        assertEquals(ExistingWorkPolicy.KEEP, resumePolicy(emptyList()))
        assertEquals(ExistingWorkPolicy.KEEP, resumePolicy(listOf(work(WorkInfo.State.ENQUEUED))))
        assertEquals(ExistingWorkPolicy.KEEP, resumePolicy(listOf(work(WorkInfo.State.RUNNING, 2))))
        assertEquals(ExistingWorkPolicy.REPLACE, resumePolicy(listOf(work(WorkInfo.State.ENQUEUED, 1))))
    }
}
