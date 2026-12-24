plugins {
    id("iscan.jvm.library")
    // An interrupted save is described by a file: see ImageBatch.
    id("org.jetbrains.kotlin.plugin.serialization")
}

dependencies {
    // Flow is part of the repository signatures.
    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
