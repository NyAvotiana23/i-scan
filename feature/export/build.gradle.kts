plugins {
    id("iscan.android.library")
    id("iscan.android.compose")
    id("iscan.hilt")
    // Typed navigation routes are serializable.
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.iscan.feature.export"
}

dependencies {
    implementation(project(":core:ui"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)

    // Its repositories in memory.
    testImplementation(project(":core:export"))
    testImplementation(testFixtures(project(":core:ui")))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
