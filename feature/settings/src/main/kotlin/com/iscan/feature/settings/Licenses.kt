package com.iscan.feature.settings

import androidx.annotation.RawRes

/**
 * Raw resources written by the Gradle plugin of Google from the libraries that are really in the APK.
 *
 * They belong to the application, the only module that knows all of them.
 */
class LicenseFiles(
    /** One library per line: `start:length name`, a place in [texts] in bytes. */
    @get:RawRes val index: Int,
    @get:RawRes val texts: Int,
)

internal data class License(
    val library: String,
    val text: String,
)

private const val APACHE = "https://www.apache.org/licenses/LICENSE-2.0.txt"

/** What the plugin leaves out: the first two only name their license in a parent POM, the last one is copied. */
private val OTHER_LICENSES =
    listOf("Guava ListenableFuture", "libphonenumber", "Material Symbols").map { License(it, APACHE) }

/**
 * Reads the two files of [LicenseFiles], and completes them. An entry of [fullTexts] replaces an address by the text
 * that the license asks to ship.
 */
internal fun parseLicenses(
    index: String,
    texts: ByteArray,
    fullTexts: Map<String, String>,
): List<License> {
    val listed =
        index
            .lineSequence()
            .filter { it.isNotBlank() }
            .map { line ->
                val (start, length) = line.substringBefore(' ').split(':').map(String::toInt)
                val library = line.substringAfter(' ')
                License(library, fullTexts[library] ?: String(texts, start, length).trim())
            }
    return (listed + OTHER_LICENSES).sortedBy { it.library.lowercase() }.toList()
}
