plugins {
    id("iscan.android.library")
    id("iscan.hilt")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.iscan.core.importer"
}

dependencies {
    api(project(":core:model"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
