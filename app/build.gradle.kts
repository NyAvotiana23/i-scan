plugins {
    id("iscan.android.application")
    id("iscan.android.compose")
    id("iscan.hilt")
}

android {
    namespace = "com.iscan.app"

    defaultConfig {
        applicationId = "com.iscan.app"
        testInstrumentationRunner = "com.iscan.app.HiltTestRunner"
    }

    // The interface is in French only: drop the translations shipped by the libraries.
    androidResources.localeFilters += "fr"

    // The application is in French on every phone: a store must not remove the French texts from it.
    bundle.language.enableSplit = false
}

dependencies {
    // Their Hilt modules are only found if the application sees them.
    implementation(project(":core:backup"))
    implementation(project(":core:database"))
    implementation(project(":core:export"))
    implementation(project(":core:importer"))
    implementation(project(":core:model"))
    implementation(project(":core:ocr"))
    implementation(project(":core:scanner"))
    implementation(project(":core:storage"))
    implementation(project(":feature:category"))
    implementation(project(":feature:document"))
    implementation(project(":feature:export"))
    implementation(project(":feature:import"))
    implementation(project(":feature:library"))
    implementation(project(":feature:scan"))
    implementation(project(":feature:settings"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)

    // Fills the library before the measures.
    "minifiedImplementation"(libs.androidx.sqlite.bundled)

    androidTestImplementation(testFixtures(project(":core:export")))
    androidTestImplementation(testFixtures(project(":core:scanner")))
    androidTestImplementation(libs.androidx.work.runtime)
    androidTestImplementation(libs.androidx.core.ktx)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.compose.ui.test.accessibility)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
    debugImplementation(libs.compose.ui.test.manifest)
}
