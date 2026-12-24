plugins {
    id("iscan.android.library")
}

android {
    namespace = "com.iscan.core.scanner"
}

dependencies {
    // Both are part of the DocumentScanner signature.
    api(project(":core:model"))
    api(libs.androidx.activity)
}
