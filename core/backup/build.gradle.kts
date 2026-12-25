plugins {
    id("iscan.android.library")
    id("iscan.hilt")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.iscan.core.backup"

    // The logs, and the synchronization with the disk, do nothing in unit tests.
    testOptions.unitTests.isReturnDefaultValues = true
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:storage"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(testFixtures(project(":core:export")))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
