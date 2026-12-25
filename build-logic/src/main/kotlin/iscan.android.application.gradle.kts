import com.iscan.buildlogic.TARGET_SDK
import com.iscan.buildlogic.configureAndroid
import com.iscan.buildlogic.versionCodeOf

plugins {
    id("com.android.application")
    // Lists the licenses of the libraries of the APK, those of Google Play services and ML Kit included.
    id("com.google.android.gms.oss-licenses-plugin")
    id("iscan.quality")
}

// Releases pass -PappVersion from the tag. The default stays below any published version.
val appVersion = providers.gradleProperty("appVersion").getOrElse("0.0.1")
val keystorePath = providers.environmentVariable("KEYSTORE_FILE").orNull

fun requiredEnv(name: String): String =
    providers.environmentVariable(name).orNull
        ?: throw GradleException("KEYSTORE_FILE is set but $name is missing")

android {
    configureAndroid()

    defaultConfig {
        targetSdk = TARGET_SDK
        versionCode = versionCodeOf(appVersion)
        versionName = appVersion
    }

    // Without a keystore the release APK is still built, but unsigned.
    if (keystorePath != null) {
        signingConfigs.create("release") {
            storeFile = file(keystorePath)
            storePassword = requiredEnv("KEYSTORE_PASSWORD")
            keyAlias = requiredEnv("KEY_ALIAS")
            keyPassword = requiredEnv("KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            // Lets a debug build live next to the real application and its data.
            applicationIdSuffix = ".debug"
            // x86_64 is only there for the emulator.
            ndk.abiFilters += setOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            ndk.abiFilters += setOf("arm64-v8a", "armeabi-v7a")
            signingConfig = signingConfigs.findByName("release")
        }
        // The release code as R8 leaves it, on the emulator of the CI. Never published.
        create("minified") {
            initWith(getByName("release"))
            applicationIdSuffix = ".minified"
            matchingFallbacks += "release"
            ndk.abiFilters += "x86_64"
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}
