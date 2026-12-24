plugins {
    id("iscan.android.library")
    id("iscan.hilt")
    id("androidx.room3")
}

android {
    namespace = "com.iscan.core.database"
}

// Committed: migration tests rebuild every past version from these files.
room3 {
    schemaDirectory("$projectDir/schemas")
}

// A test reads the shipped prompt from the sources, which Gradle does not track by itself.
tasks.withType<Test>().configureEach {
    inputs.dir("src/main/res/raw").withPathSensitivity(PathSensitivity.RELATIVE)
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:extraction"))
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.sqlite.bundled)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(project(":core:storage"))
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
