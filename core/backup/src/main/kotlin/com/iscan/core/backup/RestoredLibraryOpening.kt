package com.iscan.core.backup

import android.util.Log
import com.iscan.core.backup.LibrarySwap.Step
import com.iscan.core.model.LibraryDatabase
import com.iscan.core.model.RestoredLibrary
import kotlinx.coroutines.CancellationException
import java.io.IOException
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
            try {
                noteOpening()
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

        /** If the phone refuses this change, the library is opened all the same: a next start would try again. */
        private fun noteOpening() {
            try {
                swap.mark(Step.OPENING)
            } catch (e: IOException) {
                Log.w(TAG, "Opening not noted: ${e.javaClass.simpleName}")
            }
        }
    }
