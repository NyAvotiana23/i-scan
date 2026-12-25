package com.iscan.core.importer

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class ImportFailuresTest {
    @Test
    fun `any exception of another application becomes a reason`() {
        val causes =
            listOf(IOException(), RuntimeException("undocumented"), IllegalStateException(), NullPointerException())
        for (cause in causes) assertEquals(ImportError.UNREADABLE, errorOf(cause))
        assertEquals(ImportError.NOT_ENOUGH_MEMORY, errorOf(OutOfMemoryError()))
        assertEquals(ImportError.PDF_PROTECTED, errorOf(ImportException(ImportError.PDF_PROTECTED)))
    }

    @Test
    fun `the end of the coroutine and the errors of i-Scan are not failures of a file`() {
        assertThrows(CancellationException::class.java) { errorOf(CancellationException("Stopped")) }
        assertThrows(AssertionError::class.java) { errorOf(AssertionError()) }
    }

    private fun errorOf(cause: Throwable): ImportError = importing { throw cause }.error()
}
