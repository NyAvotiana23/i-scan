package com.iscan.buildlogic

private val SEMVER = Regex("""(0|[1-9]\d{0,4})\.(0|[1-9]\d?)\.(0|[1-9]\d?)""")
private const val MAJOR_WEIGHT = 10_000
private const val MINOR_WEIGHT = 100

/**
 * Computes the Android version code of a `major.minor.patch` version name.
 *
 * Minor and patch stay below 100 so that two different versions never share a code:
 * Android refuses an update whose code is not higher than the installed one.
 */
fun versionCodeOf(versionName: String): Int {
    val match =
        requireNotNull(SEMVER.matchEntire(versionName)) {
            "Invalid version '$versionName': expected major.minor.patch, minor and patch below 100"
        }
    val (major, minor, patch) = match.destructured
    val code = major.toInt() * MAJOR_WEIGHT + minor.toInt() * MINOR_WEIGHT + patch.toInt()
    require(code > 0) { "Invalid version '$versionName': Android requires a positive version code" }
    return code
}
