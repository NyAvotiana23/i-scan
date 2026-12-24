plugins {
    id("iscan.android.library")
    id("iscan.android.compose")
    id("iscan.hilt")
    // Typed navigation routes are serializable.
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.iscan.feature.scan"
}

dependencies {
    implementation(project(":core:scanner"))
    implementation(project(":core:ui"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(testFixtures(project(":core:scanner")))
    testImplementation(testFixtures(project(":core:ui")))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
