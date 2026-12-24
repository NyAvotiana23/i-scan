plugins {
    id("iscan.android.library")
    id("iscan.android.compose")
    // Typed navigation routes are serializable.
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.iscan.feature.library"
}

dependencies {
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
}
