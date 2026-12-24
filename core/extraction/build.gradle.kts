plugins {
    id("iscan.jvm.library")
}

dependencies {
    implementation(libs.libphonenumber)
    implementation(libs.re2j)

    testImplementation(libs.junit)
}
