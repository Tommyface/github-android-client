# 工具链成套升级

这份文件记录一件事：**Kotlin / AGP / Room / coroutines 这几项不能单独升**，以及真要升的时候按什么顺序走。

## 为什么不能单点升

证据在 PR #11。它只改了 `gradle/libs.versions.toml` 一行：

```toml
-coroutines = "1.9.0"
+coroutines = "1.11.0"
```

Kotlin 仍是 2.0.21。CI 的失败点不是测试，是编译：

```
Execution failed for task ':core:domain:compileKotlin'
> A failure occurred while executing ...GradleKotlinCompilerWorkAction
   > Internal compiler error
```

`:core:mutation:compileKotlin` 是同一个错。原因是 coroutines 1.11 的 Kotlin metadata 版本高于 2.0.21 能读的上限，编译器在反序列化元数据时直接崩，不是语法层面的报错。同类问题也出现在 konsist 0.17 → 0.18.1（它跑在编译产物上，API 变过）和 room 2.6.1 → 2.8.5（KSP 处理链跟着变）。

所以 `dependabot.yml` 里把这四项的 minor / major 都 ignore 掉了，只留 patch。这不是放弃升级，是把「注定红」的 PR 和「真的能合」的 PR 分开，后者才值得看。

## 当前的连锁面

| 项 | 现值 | 谁必须跟着动 |
|---|---|---|
| Kotlin | 2.0.21 | KSP（前缀必须完全一致）、Compose 编译器插件（随 Kotlin 发布）、konsist |
| AGP | 8.7.3 | Gradle 版本下限、compileSdk、Room 的 KSP 处理 |
| Room | 2.6.1 | KSP、schema 导出、`RoomSchemaGateTest` |
| coroutines | 1.9.0 | 只依赖 Kotlin |
| Gradle | 8.11.1 | 由 AGP 决定下限 |

## 升级顺序

1. **先定 Kotlin**。它管 KSP 和 Compose 编译器插件，KSP 的版本号前缀（`2.0.21-1.0.25` 里的前半段）必须与 Kotlin 完全一致，错一个字符就编不过。
2. **AGP + Gradle 一起动**。AGP 9 对 Gradle 有最低版本要求，两个分开升等于两次踩坑。
3. **Room 跟着 KSP 动**。动完必须重跑 `RoomSchemaGateTest`，并确认 `feature/discover/data/schemas/` 下的历史 json 都还在——R1—R4 会检查这一条，缺一个就失败。
4. **coroutines 最后动**，它只依赖 Kotlin，前面的都稳了再动它。
5. **konsist 收尾验**。0.18 改过规则 API，`ArchitectureTest` 里的 12 条可能要改写法，白名单（只减不增）也要重新核。

## 一次 CI 要看的

`./verify.sh` 的 8 项，加上 `RoomSchemaGateTest` 和 `:konsist-test:test`。冷缓存 12—14 分钟，热缓存 3 分钟左右，别把热缓存的数字当普遍收益。

## 已知的坑

- spotless 的 `standard:filename` 规则要求单类文件与类同名，改类名时文件名要一起改。
- detekt 的 `CyclomaticComplexMethod` 阈值是 15，超了抽子组件比压阈值好。
- 本地 `spotlessApply` 会被缓存判成 UP-TO-DATE 而不真正执行，改完格式用 `--rerun-tasks`。

## 什么时候做

没有明确收益就不做。当前版稳定可用，工具链落后不影响任何已交付能力；真要升，按上面的顺序一次性做完，别拆成几个 PR 分批试。
