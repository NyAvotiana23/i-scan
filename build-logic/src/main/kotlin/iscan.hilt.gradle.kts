import com.iscan.buildlogic.catalog

// Applied on top of iscan.android.application or iscan.android.library.
plugins {
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}

// Hilt 2.61 ships a kotlin-metadata-jvm that cannot read classes compiled by Kotlin 2.5.
// Remove this once a Hilt release supports the Kotlin version of the catalog.
val metadataLibrary = catalog.findLibrary("kotlin-metadata-jvm").get()
configurations.matching { it.name.startsWith("hiltAnnotationProcessor") }.configureEach {
    resolutionStrategy.force(metadataLibrary)
}

dependencies {
    "implementation"(catalog.findLibrary("hilt-android").get())
    "ksp"(catalog.findLibrary("hilt-compiler").get())
}
