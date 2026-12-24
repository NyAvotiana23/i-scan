package com.iscan.core.importer

import com.iscan.core.model.CategorySettings
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import org.junit.Assert.assertTrue

internal fun image(name: String): ImportFile =
    ImportFile(ImageUri("content://test/$name"), name, ImportFormat.JPEG, sizeBytes = 1, sha256 = "hash of $name")

internal fun pdf(
    name: String,
    pageCount: Int,
): ImportFile = image(name).copy(format = ImportFormat.PDF, pageCount = pageCount)

internal fun faces(maxFaces: Int = 2) =
    CategorySettings("Carte", Organization.FACES, prefix = "carte", folder = "cartes", maxFaces = maxFaces)

internal val pages = CategorySettings("Livre", Organization.PAGES, prefix = "livre", folder = "livres")

internal fun <T> Outcome<T, *>.value(): T {
    assertTrue("Unexpected failure: $this", this is Outcome.Success)
    return (this as Outcome.Success).value
}

internal fun <E> Outcome<*, E>.error(): E {
    assertTrue("Unexpected success: $this", this is Outcome.Failure)
    return (this as Outcome.Failure).error
}

/** Short form of a preview, such as `[a.jpg, b.pdf#2]` for an image followed by the second page of a PDF. */
internal val ImportPreview.names: List<List<String>>
    get() =
        documents.map { draft ->
            draft.pages.map { (file, index) ->
                if (file.format == ImportFormat.PDF) "${file.name}#${index + 1}" else file.name
            }
        }
