import com.iscan.buildlogic.JAVA_VERSION
import com.iscan.buildlogic.catalog
import io.gitlab.arturbosch.detekt.Detekt

plugins {
    id("io.gitlab.arturbosch.detekt")
    id("org.jlleitschuh.gradle.ktlint")
}

ktlint {
    version = catalog.findVersion("ktlint").get().requiredVersion
    filter { exclude { "/build/generated/" in it.file.invariantSeparatorsPath } }
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    // The default source sets leave out instrumented tests.
    source.from("src/androidTest/kotlin")
}

tasks.withType<Detekt>().configureEach {
    jvmTarget = JAVA_VERSION.toString()
}
