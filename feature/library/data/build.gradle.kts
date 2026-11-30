plugins {
    id("gy.android.lib")
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(projects.core.domain)
    implementation(projects.core.data)
    implementation(projects.feature.library.domain)
    implementation(projects.feature.discover.domain)
    implementation(projects.feature.discover.data)
    implementation(libs.bundles.ktor.common)
    implementation(libs.bundles.koin.common)
    implementation(libs.koin.android)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)
}

// Room schema 导出（M0-10）：导出后 schema 版本历史可入库，
// 后续 schema 变更才能用 MigrationTestHelper 写真实迁移测试。
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
