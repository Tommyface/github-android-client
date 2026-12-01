# :benchmark —— 性能基线模块

`com.android.test` 模块（`androidx.benchmark` 1.3.4），被测工程 `:app`。**所有 connected\* 任务必须真机**：云端/CI 容器无设备，只能编译验证（`./gradlew :benchmark:assemble`）。

## 内容

| 文件 | 作用 |
|---|---|
| `StartupBenchmark.kt` | 冷启动基线（`StartupTimingMetric`，COLD × 5 次迭代） |
| `BaselineProfileGenerator.kt` | Baseline Profile 生成（启动路径 `includeInStartupProfile = true`） |

## 前置条件

1. 真机（Android 7 / API 24+，建议 API 26+ 才能区分编译模式）；
2. `:app` 的 `benchmark` 变体（release 衍生、不可调试，已在 app/build.gradle.kts 定义）。

## 跑法

```bash
# 编译验证（无设备）
./gradlew :benchmark:assemble

# 冷启动基线（需真机）
./gradlew :benchmark:connectedBenchmarkAndroidTest

# 生成 Baseline Profile（需真机；产物由 androidx.baselineprofile 插件收入 :app）
./gradlew :app:generateBaselineProfile
```

结果：timing JSON 在 `benchmark/build/outputs/connected_android_test_additional_output/`；Android Studio 里用 Run > Profiler > Startup 面板亦可看。

## 基线对比口径

- 生成 profile 前后各跑一次 `connectedBenchmarkAndroidTest`；
- 对比 `generalEnterToFirstFrameMs`（P50/P90）；
- 提升 <10% 视为无意义，不要为数字优化而牺牲功能路径覆盖。

## 增量

后续按「关键用户路径」追加交互：登录 → 仓库列表 → Issue 详情 → 设置页。每条路径一个 `scope.startActivityAndWait()` + 定位交互即可，不需要新指标。
