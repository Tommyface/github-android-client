plugins {
    id("gy.android.lib")
    id("gy.compose")
}

dependencies {
    implementation(projects.core.domain)
    implementation(projects.core.presentation)
    implementation(projects.feature.library.domain)
    implementation(projects.feature.download.domain)
    implementation(libs.bundles.compose.ui)
    implementation(libs.koin.androidx.compose)
    implementation(libs.bundles.koin.common)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    // 添加追踪时写 addedAt；与下载侧自动登记统一用 ISO 时间，避免两种字符串混排。
    implementation(libs.kotlinx.datetime)
    testImplementation(libs.junit)
}
