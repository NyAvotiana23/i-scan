plugins {
    id("iscan.android.library")
    id("iscan.hilt")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.iscan.core.importer"

    // Fake service and reader, for the view model tests of the feature.
    testFixtures.enable = true
}

dependencies {
    api(project(":core:model"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(testFixtures(project(":core:importer")))
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
