/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

plugins {
    id("com.android.test")
    // com.android.test 模块不能应用 androidx.benchmark 插件（它只支持 library 模块，
    // 且 macrobenchmark 并不依赖它）：self-instrumenting 由下方 experimentalProperties 手工设置。
    // quality（detekt/spotless/kover）补齐为与全仓一致的门禁。
    alias(libs.plugins.convention.quality)
}

android {
    namespace = "com.gy.githubclient.benchmark"
    compileSdk = 35

    defaultConfig {
        minSdk = 24
        // 跑基线的目标 APK 是 app 的 benchmark 变体（release 衍生）。
        testInstrumentationRunner = "androidx.benchmark.junit4.AndroidBenchmarkRunner"
    }

    // 被测工程：:app。
    targetProjectPath = ":app"

    experimentalProperties["android.experimental.self-instrumenting"] = true

    buildTypes {
        create("benchmark") {
            isDebuggable = false
        }
    }
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.benchmark.macro.junit4)
    implementation(libs.uiautomator)
}
