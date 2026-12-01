/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.benchmark

import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.StartupBenchmarkRule
import org.junit.Rule
import org.junit.Test

/**
 * 冷启动基线（无真机，需开发者/CI 真机执行，见 README.md）。
 *
 * 跑法：
 *   ./gradlew :benchmark:connectedBenchmarkAndroidTest
 * 结果 JSON 落在 benchmark/build/outputs/ 下（每个迭代一份 timing）。
 *
 * Baseline Profile 提升启动：先生成 profile（见 BaselineProfileGenerator），
 * 再在同一真机上重跑本测试，对比生成前后的 startupTimingMs。
 */
class StartupBenchmark {
    @get:Rule
    val benchmarkRule = StartupBenchmarkRule()

    @Test
    fun coldStart() {
        benchmarkRule.measureRepeated(
            packageName = "com.gy.githubclient",
            metrics = listOf(StartupTimingMetric()),
            iterations = 5,
            startupMode = StartupMode.COLD,
            setupBlock = { pressHome() },
        )
    }
}
