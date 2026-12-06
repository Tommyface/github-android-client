plugins {
    id("gy.android.lib")
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(projects.core.domain)
    implementation(projects.core.data)
    implementation(projects.feature.download.domain)
    implementation(libs.bundles.ktor.common)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.bundles.koin.common)
    implementation(libs.koin.android)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.datetime)
    implementation(libs.datastore.preferences)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.work.runtime.ktx)
    implementation(libs.core.ktx)
    testImplementation(libs.junit)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
    // 真实迁移测试（M4.2）：room-testing 的 MigrationTestHelper + Robolectric，
    // 在 JVM 单测中执行真实 Room 迁移管线（非模拟）。
    testImplementation(libs.room.testing)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}

// Room schema 导出（M0-10）：导出后 schema 版本历史可入库，
// 后续 schema 变更才能用 MigrationTestHelper 写真实迁移测试。
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// 真实迁移测试（M4.2）：
//  - includeAndroidResources：Robolectric 需要 Android 资源/清单才能启动 MigrationTestHelper；
//  - schemas 作为 test assets：MigrationTestHelper 从 classpath assets 读取历史 schema JSON。
// 正式签名证书指纹的单一真源是 gradle.properties 的 ghcReleaseCertSha256。
// 缺失即构建失败：宁可编不过，也不要在运行时静默退化成「不校验」——
// ApkSignatureVerifier 把空字符串视为「未配置校验」，那等于把防替换闸门关掉。
val releaseCertSha256: String =
    providers.gradleProperty("ghcReleaseCertSha256").orNull
        ?: error("gradle.properties 缺少 ghcReleaseCertSha256（正式签名证书指纹真源）")

android {
    // 指纹经 BuildConfig 进入 Kotlin，代码里不再保留字面量。
    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        buildConfigField("String", "RELEASE_CERT_SHA256", "\"$releaseCertSha256\"")
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
    sourceSets {
        getByName("test") {
            assets.srcDir("$projectDir/schemas")
        }
    }
}
