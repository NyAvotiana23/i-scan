plugins {
    `kotlin-dsl`
    alias(libs.plugins.detekt)
    alias(libs.plugins.ktlint)
}

dependencies {
    implementation(libs.android.gradlePlugin)
    implementation(libs.android.lint.gradlePlugin)
    implementation(libs.compose.gradlePlugin)
    implementation(libs.detekt.gradlePlugin)
    implementation(libs.hilt.gradlePlugin)
    implementation(libs.kotlin.gradlePlugin)
    implementation(libs.kotlin.serialization.gradlePlugin)
    implementation(libs.ksp.gradlePlugin)
    implementation(libs.ktlint.gradlePlugin)
    implementation(libs.oss.licenses.gradlePlugin)
    implementation(libs.room.gradlePlugin)
    testImplementation(libs.junit)
}

// The convention plugins cannot apply themselves to the build that defines them.
ktlint {
    version = libs.versions.ktlint
    filter { exclude { "generated-sources" in it.file.path } }
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(file("../config/detekt/detekt.yml"))
}
