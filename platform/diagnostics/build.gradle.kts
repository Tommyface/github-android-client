plugins {
    id("gy.android.lib")
}

dependencies {
    implementation(projects.core.domain)
    implementation(libs.core.ktx)
    implementation(libs.acra.core)

    testImplementation(libs.junit)
}
