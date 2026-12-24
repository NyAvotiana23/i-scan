plugins {
    id("iscan.android.library")
}

android {
    namespace = "com.iscan.core.export"
}

dependencies {
    // Flow is part of the public API.
    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
