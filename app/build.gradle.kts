import com.android.build.gradle.internal.api.BaseVariantOutputImpl

plugins {
    id("gy.android.app")
    alias(libs.plugins.ksp)
    // Baseline Profile 收口：:benchmark 生成 profile，:app 消费（真机运行 generateBaselineProfile）。
    alias(libs.plugins.androidx.baselineprofile)
    // 视觉回归试点（纯 JVM 快照，无真机依赖）：仅 5 屏，后续增量铺开。
    alias(libs.plugins.paparazzi)
}

android {
    namespace = "com.gy.githubclient"

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        // GitHub OAuth App client_id（公开信息，Device Flow 无需 client_secret）。
        buildConfigField("String", "OAUTH_CLIENT_ID", "\"Ov23li50RuIKE1lG7qe4\"")
    }

    // Macrobenchmark 被测变体：release 衍生、不可调试（benchmark 模块按变体名匹配）。
    buildTypes {
        create("benchmark") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    // P0 v0.19.12：仅剔除 libdatastore_shared_counter.so（仅多进程 DataStore 的
    // 跨进程计数器需要，本项目全部为单进程 DataStore，纯传递冗余）。
    // libandroidx.graphics.path.so 必须保留：androidx.graphics:graphics-path 的
    // PathIteratorImpl 静态块 loadLibrary，误剔后一旦 compose/ui-graphics 走到
    // PathIterator 路径即 UnsatisfiedLinkError 崩溃。
    packaging {
        jniLibs {
            // manifest android:extractNativeLibs=true 要求 AGP 走 legacy 打包
            // （.so 不 page-align 存于 zip 内，安装时解压），否则 packageRelease 校验失败。
            useLegacyPackaging = true
            excludes += setOf("lib/**/libdatastore_shared_counter.so")
        }
    }

    // ABI 拆分瘦身：ML Kit 的四架构 .so 占了 APK 绝大部分体积（v0.19.5 约 63.9MB），
    // 拆分后单架构产物可降到 ~18MB。保留全部四个架构的拆分 + universal 全量包，
    // 由用户在 Release 页自选；version.json 的更新链路仍指向 universal 全量包。
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
            isUniversalApk = true
        }
    }

    // 产物命名含版本号 + ABI，保持可校验性（sha256 逐个对应）。
    applicationVariants.all {
        outputs.all {
            val output = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            val abi =
                output.getFilter("ABI")
                    ?: "universal"
            val version = project.property("ghcVersionName") as String
            output.outputFileName = "github-android-client-$version-$abi.apk"
        }
    }
}

dependencies {
    baselineProfile(projects.benchmark)
    implementation(projects.core.domain)
    implementation(projects.core.audit)
    implementation(projects.core.data)
    implementation(projects.core.presentation)
    implementation(projects.platform.diagnostics)

    implementation(projects.platform.apkinstall)
    implementation(projects.feature.auth.domain)
    implementation(projects.feature.auth.data)
    implementation(projects.feature.auth.presentation)
    implementation(projects.feature.repo.domain)
    implementation(projects.feature.repo.data)
    implementation(projects.feature.repo.presentation)
    implementation(projects.feature.discover.domain)
    implementation(projects.feature.discover.data)
    implementation(projects.feature.discover.presentation)
    implementation(projects.feature.download.domain)
    implementation(projects.feature.download.data)
    implementation(projects.feature.download.presentation)
    implementation(projects.feature.search.domain)
    implementation(projects.feature.search.data)
    implementation(projects.feature.search.presentation)
    implementation(projects.feature.starred.domain)
    implementation(projects.feature.starred.data)
    implementation(projects.feature.starred.presentation)
    implementation(projects.feature.profile.domain)
    implementation(projects.feature.profile.data)
    implementation(projects.feature.profile.presentation)
    implementation(projects.feature.devsettings.domain)
    implementation(projects.feature.devsettings.data)
    implementation(projects.feature.devsettings.presentation)
    implementation(projects.feature.library.domain)
    implementation(projects.feature.library.data)
    implementation(projects.feature.library.presentation)

    implementation(libs.bundles.ktor.common)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.bundles.koin.common)
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    implementation(libs.bundles.compose.ui)
    implementation(libs.core.ktx)
    implementation(libs.work.runtime.ktx)

    ksp(libs.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.koin.test)
    testImplementation(libs.koin.test.jvm)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
