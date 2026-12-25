package com.iscan.core.backup

import android.util.Log
import com.iscan.core.backup.LibrarySwap.Step
import com.iscan.core.model.LibraryDatabase
import com.iscan.core.model.RestoredLibrary
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

private const val TAG = "RestoredLibrary"

internal class RestoredLibraryOpening
    @Inject
    constructor(
        private val library: LibraryDatabase,
        private val swap: LibrarySwap,
        private val restarter: AppRestarter,
    ) : RestoredLibrary {
        override suspend fun open() {
            if (swap.step() != Step.IN_PLACE) return
            swap.mark(Step.OPENING)
            try {
                library.checkOpening()
                swap.mark(Step.OPENED)
            } catch (e: CancellationException) {
                throw e
            } catch (expected: Exception) {
                // Whatever the reason, the former library is still there.
                Log.e(TAG, "Restored library refused: ${expected.javaClass.simpleName}")
                swap.mark(Step.REJECTED)
                restarter.restart()
            }
        }
    }
