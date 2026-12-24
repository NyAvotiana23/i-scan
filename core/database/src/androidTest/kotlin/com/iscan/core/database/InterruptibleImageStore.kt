package com.iscan.core.database

import com.iscan.core.model.BatchId
import com.iscan.core.model.ImageBatch
import com.iscan.core.model.ImageStore
import com.iscan.core.model.Outcome
import com.iscan.core.model.PreparedBatch
import com.iscan.core.model.StagingFailure

/** Stands for the end of the process: nothing after it runs. */
internal class Killed : Error("Killed")

/** The real store, with a hook between the steps of a save. */
internal class InterruptibleImageStore(
    private val store: ImageStore,
) : ImageStore by store {
    enum class Step { BEFORE_PREPARE, PREPARED, PUBLISHED, COMMITTED, OLD_FILES_DELETED }

    var onStep: suspend (Step) -> Unit = {}

    fun killAt(step: Step) {
        onStep = { if (it == step) throw Killed() }
    }

    override suspend fun prepare(batch: ImageBatch): Outcome<PreparedBatch, StagingFailure> {
        onStep(Step.BEFORE_PREPARE)
        return store.prepare(batch).also { onStep(Step.PREPARED) }
    }

    override suspend fun publish(prepared: PreparedBatch): Boolean =
        store.publish(prepared).also { onStep(Step.PUBLISHED) }

    override suspend fun delete(names: Collection<String>) {
        onStep(Step.COMMITTED)
        store.delete(names)
        onStep(Step.OLD_FILES_DELETED)
    }

    override suspend fun forget(id: BatchId) = store.forget(id)
}
