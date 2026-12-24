plugins {
    id("iscan.android.application")
    id("iscan.android.compose")
    id("iscan.hilt")
}

android {
    namespace = "com.iscan.app"

    defaultConfig {
        applicationId = "com.iscan.app"
    }

    // The interface is in French only: drop the translations shipped by the libraries.
    androidResources.localeFilters += "fr"
}

dependencies {
    implementation(project(":core:database"))
    implementation(project(":core:model"))
    implementation(project(":core:ocr"))
    implementation(project(":core:scanner"))
    implementation(project(":core:storage"))
    implementation(project(":feature:library"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)

    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
