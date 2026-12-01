plugins {
    id("gy.android.lib")
    id("gy.compose")
    // Paparazzi 快照试点：登录（Device Flow 卡片）。
    alias(libs.plugins.paparazzi)
}

dependencies {
    implementation(projects.core.domain)
    implementation(projects.feature.auth.domain)
    implementation(projects.core.presentation)
    implementation(libs.bundles.compose.ui)
    implementation(libs.koin.androidx.compose)
    implementation(libs.bundles.koin.common)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
