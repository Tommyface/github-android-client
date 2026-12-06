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
    // 读取已下载 APK 的包内 versionName（台账回写用）；平台层不反向依赖 feature。
    implementation(projects.platform.apkinstall)
    implementation(libs.bundles.ktor.common)
    implementation(libs.bundles.koin.common)
    implementation(libs.koin.android)
    implementation(libs.kotlinx.coroutines.android)
    // 台账自动登记时写 addedAt，与其余模块统一用 kotlinx-datetime（minSdk 24 无 java.time）。
    implementation(libs.kotlinx.datetime)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    // 真实迁移测试（B2/B3）：MigrationTestHelper 在 JVM 上跑真实 Room 迁移管线。
    testImplementation(libs.room.testing)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)
}

// Room schema 导出（M0-10）：导出后 schema 版本历史可入库，
// 后续 schema 变更才能用 MigrationTestHelper 写真实迁移测试。
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// 真实迁移测试（B2/B3）：
//  - includeAndroidResources：Robolectric 需要 Android 资源/清单才能启动 MigrationTestHelper；
//  - schemas 作为 test assets：MigrationTestHelper 从 classpath assets 读取历史 schema JSON。
android {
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
