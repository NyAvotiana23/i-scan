import com.android.build.api.dsl.CommonExtension
import com.iscan.buildlogic.catalog

// Applied on top of iscan.android.application or iscan.android.library.
plugins {
    id("org.jetbrains.kotlin.plugin.compose")
}

extensions.getByType<CommonExtension>().buildFeatures.compose = true

dependencies {
    val bom = platform(catalog.findLibrary("compose-bom").get())
    "implementation"(bom)
    "implementation"(catalog.findLibrary("compose-material3").get())
    "implementation"(catalog.findLibrary("compose-ui").get())
    "implementation"(catalog.findLibrary("compose-ui-tooling-preview").get())
    "debugImplementation"(catalog.findLibrary("compose-ui-tooling").get())
    "androidTestImplementation"(bom)
}
