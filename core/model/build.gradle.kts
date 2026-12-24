plugins {
    id("iscan.jvm.library")
}

dependencies {
    // Flow is part of the repository signatures.
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
}
