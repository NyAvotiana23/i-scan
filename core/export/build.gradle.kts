plugins {
    id("iscan.android.library")
}

android {
    namespace = "com.iscan.core.export"
}

// A test reads the shipped prompt from the sources, which Gradle does not track by itself.
tasks.withType<Test>().configureEach {
    inputs.dir("src/main/res/raw").withPathSensitivity(PathSensitivity.RELATIVE)
}

dependencies {
    // Flow is part of the public API.
    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
