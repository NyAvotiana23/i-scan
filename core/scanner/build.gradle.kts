plugins {
    id("iscan.android.library")
    id("iscan.hilt")
}

android {
    namespace = "com.iscan.core.scanner"
    defaultConfig.consumerProguardFiles("consumer-rules.pro")

    // FakeDocumentScanner, for the interface tests of the other modules.
    testFixtures.enable = true
}

dependencies {
    // Both are part of the DocumentScanner signature.
    api(project(":core:model"))
    api(libs.androidx.activity)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.mlkit.document.scanner)

    androidTestImplementation(testFixtures(project(":core:scanner")))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
