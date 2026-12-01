plugins {
    id("gy.android.lib")
    id("gy.compose")
    // Paparazzi 快照试点：仓库详情（信息卡）+ Issue 详情。
    alias(libs.plugins.paparazzi)
}

dependencies {
    testImplementation(libs.junit)
    implementation(projects.core.domain)
    implementation(projects.core.presentation)
    implementation(projects.feature.repo.domain)
    implementation(projects.feature.download.domain)
    implementation(libs.bundles.compose.ui)
    implementation(libs.coil.compose)
    implementation(libs.koin.androidx.compose)
    implementation(libs.bundles.koin.common)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
