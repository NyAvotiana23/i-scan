plugins {
    id("iscan.android.library")
    id("iscan.hilt")
}

android {
    namespace = "com.iscan.core.ocr"
    defaultConfig.consumerProguardFiles("consumer-rules.pro")

    // FakeRecognitionEngine, for the tests of the other modules.
    testFixtures.enable = true

    // The logs of the queue do nothing in unit tests.
    testOptions.unitTests.isReturnDefaultValues = true
}

dependencies {
    // Part of the RecognitionEngine signature.
    api(project(":core:model"))
    implementation(project(":core:extraction"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.mlkit.text.recognition)

    testImplementation(testFixtures(project(":core:ocr")))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
