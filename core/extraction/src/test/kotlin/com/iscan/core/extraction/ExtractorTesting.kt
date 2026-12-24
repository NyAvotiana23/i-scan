package com.iscan.core.extraction

import org.junit.Assert.assertEquals

internal fun FieldExtractor.raw(text: String): List<String> = extract(SourceText("face-1", text)).map { it.raw }

internal fun FieldExtractor.normalized(text: String): List<String> =
    extract(SourceText("face-1", text)).map { it.normalized }

internal fun FieldExtractor.assertNothingIn(vararg texts: String) {
    texts.forEach { assertEquals(it, emptyList<String>(), raw(it)) }
}
