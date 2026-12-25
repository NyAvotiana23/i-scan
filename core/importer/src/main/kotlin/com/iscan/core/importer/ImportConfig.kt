package com.iscan.core.importer

/** Every value that decides how files are read, grouped and converted. */
internal object ImportConfig {
    const val PDF_PAGE_JPEG_QUALITY = 90

    const val PDF_PAGE_LONG_SIDE_PX = 3_000

    /** Beyond that many starts without any progress, a document is probably what stops the application. */
    const val MAX_ATTEMPTS = 3

    /** Below this, a failed copy is explained by a full phone, as in the image store. */
    const val MIN_FREE_BYTES = 20L * 1024 * 1024

    /** Enough to find the signature of a PDF, which may follow up to 1024 bytes of something else. */
    const val HEADER_BYTES = 1_032

    /** Small pages kept in memory by the preview: several screens of a list. */
    const val THUMBNAIL_CACHE_BYTES = 16 * 1024 * 1024

    const val READ_BUFFER_BYTES = 64 * 1024

    /** Below two, grouping images would be the same as one file per document. */
    const val MIN_IMAGES_PER_DOCUMENT = 2
}
