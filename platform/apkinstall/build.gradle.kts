plugins {
    id("gy.android.lib")
}

dependencies {
    implementation(projects.core.domain)
    implementation(libs.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
