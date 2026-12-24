import com.iscan.buildlogic.JAVA_VERSION
import com.iscan.buildlogic.configureLint
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("com.android.lint")
    id("iscan.quality")
}

java {
    sourceCompatibility = JAVA_VERSION
    targetCompatibility = JAVA_VERSION
}

kotlin {
    compilerOptions.jvmTarget = JvmTarget.fromTarget(JAVA_VERSION.toString())
}

lint {
    configureLint()
}

// Same task name as the Android modules, so one command runs every unit test.
tasks.register("testDebugUnitTest") {
    group = "verification"
    description = "Runs the unit tests of this JVM module."
    dependsOn("test")
}
