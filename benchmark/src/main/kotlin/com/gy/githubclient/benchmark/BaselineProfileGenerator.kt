/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import org.junit.Rule
import org.junit.Test

/**
 * Baseline Profile 生成器：真机运行后自动产出 baseline-prof.txt，
 * 由 androidx.baselineprofile 插件收入 :app 的 benchmark 变体。
 *
 * 跑法（需真机）：
 *   ./gradlew :app:generateBaselineProfile
 *   # 或分步：./gradlew :benchmark:connectedBaselineProfileAndroidTest
 * 产物：app/src/main/generated/baselineProfiles/（插件管理，勿手改）。
 */
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() {
        rule.collect(
            packageName = "com.gy.githubclient",
            includeInStartupProfile = true,
        ) {
            pressHome()
            // 冷启动覆盖主入口路径；后续按需追加「登录 → 仓库列表 → Issue 详情」等关键路径。
            startActivityAndWait()
        }
    }
}
