package com.iscan.core.ui.testing

import com.iscan.core.model.BatchId
import com.iscan.core.model.PendingScan
import com.iscan.core.model.SavedScan
import com.iscan.core.model.ScanRecovery
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Saves a pending scan as soon as [retry] is called. */
class FakeScanRecovery : ScanRecovery {
    override val pending = MutableStateFlow(emptyList<PendingScan>())
    override val recovered = MutableStateFlow(emptyList<SavedScan>())
    val discarded = mutableListOf<BatchId>()

    override suspend fun resumeAtStartup() = Unit

    override suspend fun retry(batchId: BatchId) {
        recovered.update { it + SavedScan(it.size + 1L) }
        pending.update { all -> all.filterNot { it.batchId == batchId } }
    }

    override suspend fun discard(batchId: BatchId) {
        discarded += batchId
        pending.update { all -> all.filterNot { it.batchId == batchId } }
    }

    override suspend fun dismissRecovered() {
        recovered.value = emptyList()
    }
}
