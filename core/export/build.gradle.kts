plugins {
    id("iscan.android.library")
    id("iscan.hilt")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.iscan.core.export"

    // Fake service and repositories in memory, for the tests of the other modules.
    testFixtures.enable = true

    // The logs do nothing in unit tests.
    testOptions.unitTests.isReturnDefaultValues = true
}

dependencies {
    api(project(":core:model"))
    // Flow is part of the public API.
    api(libs.kotlinx.coroutines.core)
    implementation(project(":core:extraction"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(testFixtures(project(":core:export")))
    testImplementation(testFixtures(project(":core:ui")))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
