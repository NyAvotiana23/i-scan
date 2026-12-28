plugins {
    id("iscan.android.library")
    id("iscan.android.compose")
    // Tags are chosen from several screens, with the same view model.
    id("iscan.hilt")
}

android {
    namespace = "com.iscan.core.ui"

    // In-memory repositories, for the view model tests of the features.
    testFixtures.enable = true
}

dependencies {
    // Categories, documents and errors are part of the component signatures.
    api(project(":core:model"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.coil.compose)

    // The Compose compiler also runs on the fixtures and needs its runtime.
    testFixturesImplementation(platform(libs.compose.bom))
    testFixturesImplementation(libs.compose.ui)
    testFixturesApi(libs.junit)
    testFixturesApi(libs.kotlinx.coroutines.test)

    testImplementation(libs.junit)
}
