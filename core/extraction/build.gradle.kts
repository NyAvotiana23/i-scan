plugins {
    id("iscan.jvm.library")
}

dependencies {
    api(project(":core:model"))
    implementation(libs.libphonenumber)
    implementation(libs.re2j)

    testImplementation(libs.junit)
}
