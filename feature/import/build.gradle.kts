plugins {
    id("iscan.android.library")
    id("iscan.android.compose")
    id("iscan.hilt")
    // The navigation route and the saved draft are serializable.
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    // "import" is a reserved word and cannot be part of a package name.
    namespace = "com.iscan.feature.importer"
}

dependencies {
    implementation(project(":core:importer"))
    implementation(project(":core:ui"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(testFixtures(project(":core:importer")))
    testImplementation(testFixtures(project(":core:ui")))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
