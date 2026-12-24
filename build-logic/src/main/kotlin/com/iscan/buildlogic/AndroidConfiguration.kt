package com.iscan.buildlogic

import com.android.build.api.dsl.CommonExtension
import com.android.build.api.dsl.Lint
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

internal const val TARGET_SDK = 37
internal val JAVA_VERSION = JavaVersion.VERSION_17
private const val MIN_SDK = 26

/** Type-safe `libs` accessors do not exist inside precompiled script plugins. */
internal val Project.catalog: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

/** Settings shared by the application and every Android library. */
internal fun CommonExtension.configureAndroid() {
    compileSdk {
        version = release(TARGET_SDK) { minorApiLevel = 0 }
    }
    defaultConfig.minSdk = MIN_SDK
    defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    compileOptions.sourceCompatibility = JAVA_VERSION
    compileOptions.targetCompatibility = JAVA_VERSION
    lint.configureLint()
}

internal fun Lint.configureLint() {
    warningsAsErrors = true
    // These checks depend on what was published today, not on the code: they would turn an
    // unchanged branch red. Upgrades are a deliberate change to the version catalog.
    disable +=
        setOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable", "OldTargetApi")
}
