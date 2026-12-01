plugins {
    id("gy.android.lib")
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(projects.core.data)
    implementation(projects.core.domain)
    implementation(projects.feature.auth.domain)
    // 崩溃兜底留痕：加密存储损坏（AEADBadTagException 等）经 CrashRecorder 落盘。
    implementation(projects.platform.diagnostics)
    implementation(libs.bundles.ktor.common)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.bundles.koin.common)
    implementation(libs.koin.android)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.datastore.preferences)
    implementation(libs.security.crypto)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockwebserver)
    // Robolectric：SecureTokenStore 的损坏兜底需要真实（Robolectric）Android 环境。
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}

android {
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}
