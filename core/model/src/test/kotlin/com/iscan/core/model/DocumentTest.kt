package com.iscan.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DocumentTest {
    @Test
    fun codeHasAtLeastThreeDigits() {
        assertEquals("flyer-001", documentCode("flyer", 1))
        assertEquals("flyer-1234", documentCode("flyer", 1234))
    }

    @Test
    fun documentStatusFollowsThePriorityOfItsImages() {
        assertEquals(OcrStatus.ERROR, OcrStatus.of(listOf(OcrStatus.RUNNING, OcrStatus.ERROR)))
        assertEquals(OcrStatus.RUNNING, OcrStatus.of(listOf(OcrStatus.PENDING, OcrStatus.RUNNING)))
        assertEquals(OcrStatus.PENDING, OcrStatus.of(listOf(OcrStatus.DONE, OcrStatus.PENDING)))
        assertEquals(OcrStatus.DONE, OcrStatus.of(listOf(OcrStatus.NO_TEXT, OcrStatus.DONE)))
        assertEquals(OcrStatus.NO_TEXT, OcrStatus.of(listOf(OcrStatus.NO_TEXT)))
    }
}
