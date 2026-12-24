import com.iscan.buildlogic.configureAndroid

plugins {
    id("com.android.library")
    id("iscan.quality")
}

android {
    configureAndroid()
}

// Without this, each module without instrumented tests still builds an empty test APK, which takes
// most of the memory of the CI.
androidComponents.beforeVariants { variant ->
    variant.androidTest.enable = file("src/androidTest").exists()
}
