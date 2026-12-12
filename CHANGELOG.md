# 更新日志

> 本文件遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)；
> 版本号以 `gradle.properties` 的 `ghcVersionName` / `ghcVersionCode` 为唯一真源。

## [Unreleased]

## [0.21.25] - 2026-12-12

### 修复

- **两条 15% 的通知是真在下载，不是孤儿**。上一版判断错了方向：装完 0.21.24 点「清理」无效，
  而且两张截图的进度从 15% 变成 13%——进度回退说明有 worker 正在**重新开始下载**，通知是它自己贴的。
  根因是 `DownloadWorker` 的全部入参都来自 work 自带的 `inputData`，不读 Room：
  `WorkManager` 的 work 是持久化的，跨版本覆盖安装后旧 work 仍会被恢复调度，于是它照常下载、
  照常每秒贴通知，而库里早就没有这条任务——所以列表里 0 条、界面上没有任何入口能取消它，
  通知 cancel 掉一瞬间又被下一个进度回调贴回来。
  - **Worker 增加自检**：每次调度先 `dao.getById(taskId)`，库里没有记录、或记录已是终态，
    立刻撤掉通知并 `Result.failure()` 收摊，不再闷头下载。
  - **对账增加反向清理**：`reconcile()` 现在会拿「WorkManager 里还活着的 work」与「库里全部任务 id」
    求差集，把幽灵 work 逐个 `cancelWorkById` 杀掉；等 800ms 让 worker 真正停下之后，再清通知。
    顺序反了就会白忙——通知先清、worker 后死，用户只会看到一次闪烁。
  - **启动时清扫**：对账不再只挂在下载页的 ViewModel 上，`Application.onCreate` 也扫一次。
    用户根本不会主动进那个页面，把清理只放在那里等于没做。

### 说明

- `ReconcileReport` 增加 `cancelledGhostWorks`，单测据此断言「幽灵 work 被取消」而不只是「没抛异常」。
- 版本 0.21.25 / 84。

## [0.21.24] - 2026-12-12

### 修复

- **0.21.23 的孤儿通知对账没有真正生效**：装上之后通知栏那两条 15% 依旧挂着，列表里仍然 0 条。
  复盘出三个问题，逐个堵掉：
  - **顺序错了**：通知清理被写在 `WorkManager` 查询之后，查询一失败（超时、未就绪）就整轮 early return，
    连本来不需要 WorkManager 的通知清理也被跳过。现在先清通知、再对账任务状态，两件事互不牵连。
  - **查询会无限期挂起**：`getWorkInfosByTag(...).get()` 没有超时，WorkManager 的 executor 一卡住，
    整个对账协程就悬在那里，界面看起来「什么都没发生」。现在加 3 秒超时，超时即视为本轮不可信。
  - **只认 id 区间，认不出通知**：判定从「id 落在 [2000,12000)」改为「渠道名是 downloads 或 id 落在区间」，
    渠道名由通知自身携带，不受 id 生成规则变化影响；`activeNotifications` 枚举为空、且库里确实没有
    进行中任务时，再按 id 区间兜底扫一遍（部分定制 ROM 的枚举实现会返回空数组）。

### 新增

- 下载管理空态增加「清理通知栏残留下载」按钮：自动对账只在进页面时跑一次，若那时没生效，
  用户现在可以自己反复触发，不用等版本更新或清应用数据。

### 说明

- `reconcile()` 现在返回 `ReconcileReport`（标记中断数、清掉通知数），单测据此断言，不再只看「没抛异常」。

## [0.21.23] - 2026-12-12

### 修复

- **通知栏挂着下载、下载管理里却是 0 个任务**。现象是两条 15% 卡死的通知横在通知中心，
  打开「下载管理」显示「进行中 0 · 已完成 0 · 失败 0」，无从下手清理。两个独立缺陷叠在一起：
  - **work 的 id 与任务 id 不是同一个**：入队时 `WorkManager` 自己生成 UUID，而取消/删除用的是
    任务 id，`cancelWorkById` 取消的是一个不存在的 work —— 所以界面上点「取消」等于没做任何事。
    现在入队时显式 `setId(UUID.fromString(taskId))`，两者对齐。
  - **进程被系统回收后没人收尾**：Worker 死掉时通知留在通知栏，库里任务状态停留在「进行中」，
    而清过数据/换过版本之后库里连记录都没有，于是变成一批无法触碰的孤儿通知。
    新增 `reconcile()`：进下载页时对账一次，库里的「进行中」若在 WorkManager 中已无对应 work
    就标记为「任务已中断」，并把 id 落在下载通知区间、库里却没有对应任务的通知取消掉。

### 说明

- 对账只在能拿到 WorkManager 状态时执行；查询失败就整轮跳过，宁可不修，也不误伤正在下载的任务。
- 单测补了 3 例（中断任务被标记失败、work 仍存活时不误伤、work id 与任务 id 一致）。

## [0.21.22] - 2026-12-12

### 新增

- **仓库授权可以加回了**：App 安装详情页新增「添加仓库」，从「你可见的仓库」里挑一个加回该 App
  （`PUT /user/installations/{id}/repositories/{repoId}`，成功 204），支持按名字搜索，
  加回后列表即时更新，不用退出重进。
  - 候选池 = `GET /user/repos`（最多 3 页）减去已授权仓库——GitHub 没有「未授权仓库」的端点，
    只能拉全量在本地做差集。
  - 与收回对称：只对「指定仓库」授权的安装有效，授权「全部仓库」的会 422，
    提示里直接点明了这个原因。

### 说明

- 这两个端点（`/user/installations/**`）要求 Token 具备「GitHub App installation repository access」
  权限：列表要 Read、加回要 Write。缺权限时 GitHub 返回 403，界面会明确提示去哪补权限，
  而不是笼统报「失败」。

## [0.21.21] - 2026-12-12

### 新增

- **GitHub App Manifest Flow（P1 真身）**：设置 → 开发者设置里新增「创建 GitHub App」，
  可以在手机上直接建一个 GitHub App，不必再开电脑。
  - 链路：本机占一个回环端口（8747 起顺延）→ 打开 GitHub Pages 上的静态中转页，
    由它把 manifest 以 form POST 提交给 `settings/apps/new` → 用户在 GitHub 点创建 →
    GitHub 跳回 `http://127.0.0.1:<port>/cb?code=…` → App 内极简 HTTP server 接住 code →
    `POST /app-manifests/{code}/conversions` 换取 id / slug / 私钥 / client_secret。
  - 私钥与 client_secret 走 Keystore 主密钥加密的独立存储（`app_credentials_prefs`），
    不进 UI 状态、不进日志；页面只展示 slug 与 App ID，可随时删除本机凭据。
  - 权限两档：默认 `contents:read + metadata:read`，打开「允许写入仓库内容」则 `contents:write`。
  - 回调带 state 校验，不匹配的请求直接丢弃；端口被占用会顺延并在全部失败时给出明确提示。

### 说明（实测结论，修正 0.21.20 的判断）

- 之前判定「manifest flow 纯客户端做不了」是**对了一半**：form POST 确实只能在浏览器里发，
  但 GitHub 接受 `http://127.0.0.1:<port>` 作为 `redirect_url`，且 `conversions` 端点免认证。
  因此不需要自建后端，只要一个静态中转页 + 本机回环端口就能闭环。
- 已用真实账号跑通端到端：conversions 返回 201，私钥签出的 App JWT 调 `GET /app` 返回 200。

## [0.21.20] - 2026-12-12

### 新增

- **已安装 GitHub App 的详情页**：点开任意一个 App，能看到它当前能访问哪些仓库
  （`GET /user/installations/{id}/repositories`），并逐个收回授权
  （`DELETE /user/installations/{id}/repositories/{repoId}`）。收回只对「指定仓库」
  授权的安装有效，「全部仓库」会返回 422，失败提示里直接点明了这个原因。

### 说明（P1 的边界）

- **GitHub App manifest flow 在纯客户端做不了**。创建 App 要求浏览器对
  `github.com/settings/apps/new` 发一个 form POST，页面本身没有 manifest 输入框：
  Custom Tabs 打不开 `file://` / `data:` 用于 form 提交，WebView 内走 GitHub 登录
  违反 GitHub 的登录策略，托管 helper 页又需要后端。P1 因此只做了有 REST 支撑的
  那一半——已安装 App 的授权管理。

## [0.21.19] - 2026-12-11

### 新增

- **细粒度 PAT 模板页（P2）**：GitHub 至今没有创建 fine-grained PAT 的 API，但创建页
  在 2025-08 支持了 query 参数预填。据此做了三套权限配方（只读浏览 / 日常开发 /
  工作台全套），每套可「用模板创建」直接打开预填好的创建页，或「复制清单」拿一份
  逐项对照的文本。

- 参数按官方规范拼：`name`、`description`、`expires_in`，权限是**逐项独立参数**
  （`&contents=read&actions=read`），不是打包成 `permissions=`。

- 没有做 notifications 配方：fine-grained token 不支持通知端点，通知必须 classic PAT，
  做了反而误导。

## [0.21.18] - 2026-12-11

### 新增

- **新增 SSH / GPG 公钥**：补上 P0 缺的另一半。SSH 填「标题 + 公钥」走
  `POST /user/keys`，GPG 粘 armored 公钥走 `POST /user/gpg_keys`，成功后把服务端
  返回的对象直接追加进列表。

- 本地只判明显不像的前缀（`ssh-` / `ecdsa-`、`-----BEGIN PGP PUBLIC KEY BLOCK-----`），
  真正合法性交给 GitHub 的 422 兜底——前后缀规则会随算法演进变，客户端不适合当权威。

- 两个新增都是 `idempotent = false`：重复添加同一把公钥本来就该 422，自动重试没有意义。

## [0.21.17] - 2026-12-11

### 新增

- **开发者设置页（P0）**：设置页新增入口，落地 GitHub「Developer settings」中有公开
  REST 的那部分——SSH 公钥列表与删除（`/user/keys`）、GPG 公钥列表与删除
  （`/user/gpg_keys`）、已安装 GitHub App 列表（`/user/installations`）。

- 删除是危险操作，走二次确认；页面底部写明细粒度 PAT 与 OAuth App 没有公开 API，
  并给出网页端直达入口。

- 新增 `feature:devsettings` 三层模块，未引入任何 feature 间横向依赖。

## [0.21.16] - 2026-12-11

### 修复（真因）

- **点「下载」闪退、之后每次启动都闪退 —— 真因是前台服务的 `foregroundServiceType`**。
  真机堆栈（Android 17 / API 37）第一次拿到了：

  ```
  java.lang.RuntimeException: Unable to start service
    androidx.work.impl.foreground.SystemForegroundService with Intent { act=ACTION_START_FOREGROUND … }
  Caused by: android.app.InvalidForegroundServiceTypeException:
    Starting FGS with type none callerApp=… targetSDK=35 has been prohibited
    at android.app.Service.startForeground(Service.java:862)
    at androidx.work.impl.foreground.SystemForegroundService.onStartCommand(SourceFile:91)
  ```

  `DownloadWorker` 用的是 `ForegroundInfo(id, notification)` **两参构造**，它把
  `foregroundServiceType` 置为 `0`（none）。WorkManager 随即用 type=none 调
  `Service.startForeground`，系统拒绝。清单里虽然声明了 `dataSync`，但运行时显式传 0
  会覆盖它——声明再对也没用。

  更致命的是这行异常发生在 `SystemForegroundService.onStartCommand` 里、由主线程
  `UncaughtException` 带出，`safeForeground` 的 `runCatching` **根本兜不住**。

  后果链完整解释了这半个月的现象：

  1. 点下载 → 前台服务起不来 → 进程崩（最初报的「下载管理闪退」）；
  2. 重开 App → WorkManager 重跑那个失败任务 → 同一个异常 → 又崩（「启动闪退、
     进不去界面」）；
  3. 清掉应用数据 → 任务队列清空 → 能启动（被我误判成"数据损坏"，绕了两版）。

  修法：显式传 `FOREGROUND_SERVICE_TYPE_DATA_SYNC`（API 29+），低版本保持两参构造。

- 顺带保留：崩溃留痕不再依赖 ACRA（v0.21.15）与三个 Room 库的打开探活（v0.21.14）。
  它们不是这次的根因，但都是有价值的防线——尤其留痕，正是靠它才拿到上面那段堆栈。

## [0.21.15] - 2026-12-10

### 修复（诊断链路）

- **导出的崩溃记录一直是空壳，这次找到原因了**：`acraReady` 为 true 时 `writeFallback = false`，
  于是记录只由 ACRA 的本地 sender 写；而 `StringFormat.KEY_VALUE_LIST` 下 ACRA 交给 sender 的
  报告取不到任何单字段——`STACK_TRACE` 空，连 `PHONE_MODEL` 都空，v0.21.11 加的
  "退回整份 JSON" 也救不回来（那份 JSON 同样没内容）。结果就是十条记录 thread / exception /
  message / stack 全空，等于没有诊断能力。

  现在**不再依赖 ACRA 采集**：始终用自带 `Thread.setDefaultUncaughtExceptionHandler`，
  直接拿 `Throwable`，堆栈必然完整；设备与版本信息在安装时算一次补进记录头部。
  ACRA 保留在依赖里但不再参与留痕。

- **「启动崩溃诊断」手里的现场也能导出了**。`StartupCrashDiag` 在 `attachBaseContext`
  就装好，早于 ACRA / Koin，是启动崩溃唯一可靠的现场；此前它只在诊断屏上显示，用户不进
  App 就导不出来。现在诊断屏出现时会把那份文本同时写进崩溃记录文件，
  「设置 → 崩溃日志 → 导出」就能拿到真堆栈。

## [0.21.14] - 2026-12-10

### 修复

- **本地数据库文件损坏会让应用一开就退**。真机验证：同一份 APK，清掉应用数据后立刻恢复正常。
  也就是说 0.21.11 之后那几次"启动闪退"不是代码回归——是之前下载页反复崩溃打断了写库，
  把 Room 的数据文件写坏了；`fallbackToDestructiveMigration` 只处理版本跳跃，处理不了文件损坏，
  于是每次启动只要碰到那个库就抛 `SQLiteException`，直接带崩进程。

  现在三个 Room 库（下载 / 发现 / 审计）在提供实例时**主动开一次库做探活**：打不开就关掉、
  删掉损坏文件、重建空库。取舍与 `SecureTokenStore` 一致——可用性优先于本地数据，
  丢的只是下载记录 / 缓存列表，换应用能起来。

  > 备份一句话：这次的教训是"崩溃会二次伤害数据"。崩溃本身修好了，但如果下次还崩，
  > 至少不会再把应用拖成打不开。

### 说明

- 0.21.12 记录的"回退 compose-bom"已更正为事实陈述（那条配置全项目无人引用），见该条。

## [0.21.13] - 2026-12-10

### 修复

- **"启动崩溃诊断"整屏会一直挡在主界面前面，观感就是"点图标就退、进不去界面"**。
  这一屏本来就是为"上次启动崩了"准备的可读堆栈页，但它的"已读"标记只在用户点
  「继续启动」时才清：用户如果直接退出、或者首屏组合又崩一次（recreate 后又崩），
  标记会一直留着，于是**每次启动都被这一屏挡住**，永远到不了主界面。

  现在改成"只挡一次"：展示过就记 `crash_shown`，下一次启动直接进主界面，崩溃记录本身
  不清（堆栈还在，仍可从「设置 → 崩溃日志」导出）。发生新的一次崩溃时会重置该标记，
  所以新堆栈依然会被展示一次。

## [0.21.12] - 2026-12-10

### 记录更正（这一版没有实际代码变化）

原先这里写的是"回退 compose-bom 修启动即退"，那是错的，保留下来会误导后来的人。

查明的事实：`gradle/libs.versions.toml` 里的 `composeBom` **全项目无人引用**，真正生效的是
`build-logic/convention/src/main/kotlin/ComposeConventionPlugin.kt` 里硬编码的
`platform("androidx.compose:compose-bom:2024.12.01")`，从 0.21.10 起就没变过。
证据：v0.21.11 与 v0.21.12 的 `classes.dex` 都是 `7,706,436` 字节，内容只差版本号字符串；
manifest、`resources.arsc`、三个 native 库逐字节同尺寸。

所以「0.21.11 因为 BOM 跨代而启动崩溃」这个判断作废，本条不再是修复项。
产物等价于 0.21.11，装了既不更好也不更坏。

## [0.21.11] - 2026-12-10

### 修复

- **打开「下载管理」或「镜像设置 → 测速」直接闪退**（真机 vivo V2419A / Android 17 实测，
  4 秒内连崩 9 次）。两个页面的数据订阅与按钮事件此前都是裸的 `viewModelScope.launch { … }`
  和裸 `stateIn`——数据层抛一次异常（Room 打不开、DAO 查询报错、偏好写入失败），异常就从
  协程冒到主线程，表现成"点一下就闪退"。现在读失败退回空态、写失败不带走进程，
  取消仍照常向上传递。补了回归测试：数据流先发一条再抛，断言界面收敛到默认值而不是崩溃。

- **崩溃记录十条全是空壳**。这是上一版排查不下去的直接原因：ACRA 配了 `KEY_VALUE_LIST`
  格式，报告在交给本地 sender 之前已被整份格式化成一段文本，`getString(STACK_TRACE)`
  恒为空，于是 thread / exception / message / stack 四个字段全空。现在取不到单字段就退回
  整份报告文本——宁多不漏，至少能看见。

## [0.21.10] - 2026-12-09

### 修复

- **第三方 APK 下载完被当成「签名被替换」删掉**。下载器对所有 `.apk` 无条件比对签名指纹，
  而期望值恒为**本 App 自己的证书**——商店、应用库、Discover 下的全是别人签名的包，于是
  「下载成功 → 校验不匹配 → 删文件 → 任务失败」。0.10.0 加应用库时就该发现：这个 App 早期
  只下自己的更新包，校验逻辑当时是对的，后来多了三个下载入口，没人回头看这里。
- 签名钉子现在只挂在自更新包上（`DownloadRequest.requireOwnSignature`，只有更新页传 `true`）。
  第三方包的可信性交给 GitHub 资产自带的 SHA-256 digest；资产没有摘要时不硬拦——
  拿不到期望值还拦，只会让正常下载全部失败。
- 这个标记**存进了数据库**（`download_tasks` 新列，v2→v3），否则「重试」重建请求时会把它丢掉，
  自更新重试就退化成不校验签名。旧数据默认 0，被误删的包不会自己回来，需要重新下载。

## [0.21.9] - 2026-12-07

### 新增

- 趋势榜显示窗口内**真实增加的 star**，不只是总数。GitHub 没有 star 历史接口，只能自己采快照：
  新增 `rank_snapshots` 表（`fullName` + `snapshotDate` 复合主键），`discover.db` v1→v2 写了真实
  Migration 而不是 `fallbackToDestructiveMigration`——快照是跨天累积的资产，冲库等于让用户白等一周。

### 说明

- 快照跨度不足、或日期非法时，一律只显示总数、不显示增量。**不编造数字。**

## [0.21.8] - 2026-12-06

### 新增

- 应用库顶部加了一条跨仓库的发布时间线：每仓库取近 3 个、最多 10 条，点进去是该仓库的 Release 列表。
  按「仓库 + tag」去重、按时间倒序，**时间缺失的沉到最后**（空串不能冒充最新）。
  只在点「检查更新」时刷新，不在进页面时打网络；单个仓库失败只是少几条。

## [0.21.7] - 2026-12-06

### 修复

- **同一仓库被追踪多次时，检查更新会给出互相矛盾的版本**。原来对每个条目各打一次 `/releases/latest`，
  既烧配额，两次请求之间若刚好发了新版，两个条目会显示不同的"最新"。现在按 `owner/name` 分组、
  共用一次拉取，各条目仍按自己的 ABI 选资产，界面标「同仓库 N 个条目（共用一次更新检查）」。

## [0.21.6] - 2026-12-06

### 新增

- 创建 Release 时可以一并上传附件。GitHub 不允许建 Release 的请求直接带文件，必须
  「先建 Release 拿到 id，再逐个 `POST /releases/{id}/assets`」；资产接口不接受 multipart，
  网络层因此新增走裸字节流的 `mutateBinary`。
- 单个附件失败**不中断其余、也不把整体判成失败**——Release 已经建好了，报失败会让用户再点一次撞 422。
  提示里明确写「已创建但 N 个附件失败」。

### 修复

- 写路径的 `BASE_URL` 原本是硬编码常量而不是注入的 `baseUrl`，注入 MockWebServer 时写请求其实仍指向
  线上地址，只因 MockEngine 拦下全部请求才没暴露。

## [0.21.5] - 2026-12-06

### 新增

- 下载完成并通过 SHA-256 与签名校验后，从 APK 里读出 `versionName` 自动回写到应用库。
  回写点只能挂在这里：系统安装器不回传结果，`PACKAGE_ADDED` 又是隐式广播。
- 打开应用库时用 PackageManager 对账本机实际安装的版本。台账新增 `packageName` 列
  （库表 v1→v2，带 `MIGRATION_1_2`），界面分「可更新 / 已是最新 / 本机已卸载」三段，
  已卸载的条目不再发起网络请求、也不计入「更新全部」。

## [0.21.4] - 2026-12-06

### 修复

- **应用内自更新会把自己发布的包判为伪造并删除**。`ApkSignatureVerifier` 里的正式签名指纹还是
  换密钥前的老值，0.20.0 起的新包一校验就对不上，下载完直接删文件、拒绝安装。
  现在指纹只在 `gradle.properties` 的 `ghcReleaseCertSha256` 定义一次、经 BuildConfig 注入，
  另有 `tools/verify_cert_fingerprint.py` 作为门禁第 0 项核对真源、代码、README、SECURITY 与 keystore 五处一致。
- 自更新不再下 universal 包（33.8 MB），只取 `arm64-v8a`（11.4 MB）。

### 杂项

- README / SECURITY 的版本、体积、指纹对齐到实测值。
- 8 项门禁合并 Gradle 调用，热缓存下墙钟明显下降；冷缓存仍在 12—14 分钟量级。

## [0.21.3] - 2026-12-06

### 修复

- **译文只覆盖前 3000 字**。原来翻译前用 `body.take(3000)` 一刀切，README 后半段
  永远没有译文，只能标一句"译文只覆盖前 3000 字"。现在改成分块翻完整篇再拼回去：
  按段落/换行切成 ≤1200 字符的块，逐块翻译，块边界不会把一句话拦腰截断。
  普通 README（几千到两万字）整篇都有译文，只有超过 2 万字这种极端长文才截断。

- 右上角按钮现在显示进度「翻译中 3/12」：长 README 要分十几块、耗时几十秒，
  只写"翻译中"三个字不动，用户还是会以为卡死。

## [0.21.2] - 2026-12-05

### 修复

- **点翻译毫无反应（真正原因：翻译引擎根本没编进包）**。`gradle.properties` 里
  `ghcDisableTranslate=true`，`TranslateEngine` 是 `UnavailableTranslateEngine`：
  语言检测恒返回 null → 决策成 UNDETECTED → 界面只把按钮从「译」变成「重试」，
  没有任何可见错误。0.20.x 之所以关掉，是 language-id 17.0.4 的 arm64 原生库
  4KB 对齐、在 16KB 页内核（天玑 9400 等）上会崩。实测 17.0.6 的 arm64/x86_64
  已改为 16KB 对齐（readelf p_align=0x4000），升级后可以安全内置。

- **翻译请求缺源语言**。ML Kit 的 `TranslatorOptions` 要求 source + target 同时给出，
  原实现 `translate(text, target)` 不传 source，`getClient` 直接抛异常；
  模型下载同样缺 source，必然失败。现在把语言识别的结论显式传下去（不支持的小语种回落 en）。

- **README 露出 HTML 源码**。清理用的正则是 `<[^>]{1,80}>`，超过 80 字符的长标签
  （带 srcset / alt / width 的 `<img>`、带 rel 的 `<a>`）全部漏网，界面上就是一堆
  `<source media=... srcset=...>`。改为**标签名白名单 + 属性不限长**：
  `<picture>/<video>` 整块丢弃，`<br>` 转换行，其余标签删除、文字保留，
  并还原 `&amp;` 这类 HTML 实体；`List<T>`、`a < b` 不会被误删。

### 改进

- 失败不再"静默"：卡片里明写「翻译失败：原因」，并给「用其他应用翻译」的出口
  （本机模型下不来时仍可用）。
- 超长 README 只译前 3000 字时，界面标注「译文只覆盖前 3000 字」。
- 项目介绍还没加载出来时翻译按钮置灰，避免点了没反应。

## [0.21.1] - 2026-12-05

### 修复

- **「项目介绍」点展开没反应**：折叠和展开两态都调 `ReadmeSummary.summarize()`，
  而它只取**第一个像正文的段落**并截到 1200 字。多数 README 的首段就是一句话
  （几十个字符），5 行本就能放下，展开后内容一字节没变——看起来就是按钮坏了。
  现在展开态改用新增的 `ReadmeSummary.toPlainText()`：保留全部段落、去标记不截断；
  同时只有在"全文确实比摘要长"时才渲染展开按钮，避免再出现点了没变化的按钮。

### 新增

- **版本详情通栏右上角「译」**：把项目介绍译成中文，再点一次回原文。
  复用项目既有的离线翻译纪律（ML Kit on-device，正文不外传）：
  走 `TranslateEngine` + `TranslationDecider`，模型未下载时先弹二次确认（下载属于联网大流量操作），
  译文只驻留内存、退出页面即失效。翻不动时说清楚原因（网络 / 识别不出语言 / 已是中文），不假装成功。
- 版本详情页改为自绘通栏（登记进 `selfChromeRoutes`），这样右上角才有放 action 的位置。

## [0.21.0] - 2026-12-05

### 新增

- **趋势榜加「今日 / 本周 / 本月」三段**：原来只有固定的「近 30 天」一种口径，
  看不到短期爆发。现在按窗口切换，且 star 门槛与窗口绑定：
  今日 `created:>1天 stars:>5`、本周 `7天 >30`、本月 `30天 >100`。
  门槛写死在 `RankWindow` 上而不是调用方传，避免出现「今日 + stars:>100」这种必然空结果的组合。
  - 分段控件用 `selectableGroup` + `Role.Tab`，TalkBack 报「已选中」而不是「按钮」；
  - 口径说明带实际天数（`近 %d 天`），不写死 30；
  - 空态区分窗口：`这 1 天里还没有攒到 ★5 的新仓库，可切到更长的时间段看看`，
    而不是笼统的「暂无榜单数据」；
  - 「新发布」「热门」两个 tab 不带 created 过滤，切窗口不重拉——避免无意义的加载。

## [0.20.0] - 2026-12-05

> 首个使用独立 release 签名的正式版（此前 v0.19.13 及更早为另一把钥匙）。
> **装过旧版本的用户需要先卸载再安装**，否则会报签名不一致；之后各版本可正常覆盖升级。

### 重要变更

- **正式签名改用新的 release 密钥**：DN 与旧证书一致
  （`O=GitHub Android Client, CN=GitHub Android Client`），RSA 4096，有效期至 2054-04。
  新证书 SHA-256 指纹：`864050d339eecf6947efb4051f6734797d97305ea9b6759d26833d71b9523216`。
- **发布流程加人工审批**：`release.yml` 绑定 `release` 环境，推 tag 后停在
  "Waiting for approval"，批准后才构建；密钥只在批准之后注入，误推 tag 不再自动发版。
- **证书指纹改为强制断言**：钉值缺失即发布失败（来源：Repository variable 优先，
  回落到仓库内 `signing/release-cert.sha256`），比较前归一化大小写与冒号。
- 新增 `tools/sync-signing-secrets.sh` 与 `docs/RELEASE-SIGNING.md`，
  把"换机器/换环境怎么保持签名一致"写成可执行流程，不再靠手抄口令。

### 新增

- **卡片与详情展示 README 简介（0.19.35–0.19.36）**：
  GitHub 的 `repository.description` 常常为空或只有半句话，发现页此前还用的是内置编辑文案
  （如「开源天气应用」），和仓库实际内容无关。现在：
  - 发现页卡片、搜索结果卡片优先显示 README 首段（去掉徽章/图片/HTML/代码块，链接只留文字，
    截 ~110 字），取不到才回退原描述；
  - 版本详情新增「项目介绍（README）」卡片，默认 5 行、可展开全文；
  - **没有 Release 的仓库也展示 README**：`build-your-own-x` 这类项目没有 Release，
    旧版本整页只有一句「暂无 Release」，等于把入口做成死胡同；
  - README 走 `GET /repos/{o}/{r}/readme`，`encoding=none`（>1MB blob）时回退
    `raw.githubusercontent.com` 取原文；内存 LRU 200 条 + 4 路并发限流，避免一屏 20+ 卡片打成尖峰。

- **镜像策略新增「自动」并设为默认（0.19.33）**：
  此前 `MirrorPreferencesStore` 在从未保存偏好时返回 `Direct`，而 `candidateChain` 见到 `Direct`
  直接返回直连 —— 下载完全绕过镜像系统，测速、延迟排序、熔断全都没参与。
  新增 `MirrorPreference.Auto`：全池按实测延迟升序排队，最快失败自动切下一个；
  首次下载若从未测速，先补测一轮；镜像设置页增加对应选项。

- **PR 变更文件与 diff 视图（M19，对标 githup 的「Review PR」）**：
  仓库详情的 PR 区块新增「变更文件」列表，逐文件显示改名、状态、`+N −M`，
  以及按行着色的 patch（`+` 绿 / `−` 红 / `@@` 次要色，等宽字体）。
  - 数据走 `GET /repos/{o}/{r}/pulls/{n}/files`，仅在 `isPullRequest=true` 时请求
    （该端点对 Issue 返回 404，误调会把正文一起拖红）；
  - diff 与正文**解耦**：拉取失败只在区块内提示并给「重试」，正文与评论照常展示；
  - 二进制 / 仅改名（`patch` 为空）显示「无可显示的文本差异」，不当成加载失败；
  - 单文件超过 120 行截断并提示剩余行数，避免超长 diff 拖慢首屏；
  - 切换 Issue/PR 时先清空上一条的 diff，防止串内容。

### 修复

- **点「下载 APK」闪退，重开仍闪退（P0，0.19.33）**：
  WorkManager 的前台服务在 targetSdk 34+ 必须在清单声明 `foregroundServiceType`，
  原先缺失导致 `setForeground()` 抛 `MissingForegroundServiceTypeException`；
  该调用又写在 `doWork` 的 `try` 之外，异常直接逃出协程崩掉进程。
  于是第一次点下载崩 → 任务已落库、WorkManager 重跑同一任务再崩 → 重试耗尽后才能进首页。
  - 清单为 `SystemForegroundService` 声明 `dataSync`；
  - `DownloadWorker` 抽出 `safeForeground()`，前台服务起不来就降级为无通知继续下载；
  - 两个 ViewModel 的裸 `viewModelScope.launch { enqueue() }` 加入队异常兜底。

- **发现页点仓库进空态（0.19.34–0.19.36）**：
  精选清单把 aweather 写成了 `olibre/aweather`（该路径 404），详情页只能显示
  「该仓库暂无 Release 或拉取失败」，把「仓库不存在」「没有 Release」「请求失败」三种原因混成一句。
  - 清单条目修正为实际仓库；
  - 404 单独提示「仓库不存在或已改名迁移」并给「在浏览器打开仓库主页」；
  - 新增 `tools/check_featured.py`，本地批量校验清单里的仓库是否存在、是否有 Release；
  - Room 里的孤儿条目：刷新时 `deleteNotIn(当前清单)`，读取时再按清单过滤一次
    （老版本升级后不刷新也能立即生效）。

- **分享出去的不是 GitHub 链接（0.19.34）**：
  发现页分享输出 `githubclient://repo/owner/name` 深链，对方未安装本应用时是死链。
  改为 `https://github.com/owner/name` + 最新版本 + 直接下载地址。

- **token 登录「没有反应」（P0，登录页可达之后暴露的第一个功能缺陷）**：
  `AuthRepositoryImpl.signIn()` 在拿到 `/user` 成功后，只把用户写进 `AccountRecord`，
  **没有写 `users` 画像缓存**。而 `AuthSession.isSignedIn = hasPrimaryToken && user != null`，
  `buildSession()` 的 `user` 正取自这份缓存 —— 于是 `publish()` 把刚登录成功的会话判成
  `SignedOut`，MainActivity 停在登录页，用户看到的就是「点登录没反应」；而杀掉进程重开
  反而进得去（冷启动 `restoreSession()` → `refreshActiveProfile()` 会把画像补上）。
  现在登录成功时先回填缓存再 `upsert`，并显式 `publish()`（不再依赖
  `registry.version` 在 `Dispatchers.Default` 上的异步收集，消掉与 `buildSession()` 的竞争）。
  PAT 与 OAuth 共用 `signIn()`，一处修两处通。

- 补回归测试 `AuthRepositorySignInTest`：断言 token 登录成功后 `observeAuthState()`
  立即是 `SignedIn`（此前会一直是 `SignedOut`）。

## [0.19.25] - 2026-12-04

> 0.19.14 → 0.19.25 是一轮持续的界面重构与缺陷修复，按安装包迭代了十余版。
> 0.19.4 → 0.19.13 为重构前的内部试错，未逐版记录。

### 变更

- **界面体系重构：从「磨砂玻璃」改为「白卡 + 细描边 + 极浅灰底」**（对标 komi-store）：
  改动集中在令牌层 `Frost.kt` / `FrostSurface.kt` / `FrostChrome.kt`，一处生效全站。
  页面底色改 `#F8F9FB → #F2F4F7`；卡片填充改为不透明纯白（原 62% 半透明）、描边
  `#EDEFF3 / #E7EAEF / #E2E6EC` 三级；关闭四角彩色光斑与噪点（`noiseAlpha = 0f`）；
  阴影由 18dp / 5% 收到 16dp / 12%（浅色下才看得见，解决"既不融合也不悬浮"的中间态）。
- **通栏（TopBar）重建**：18dp 渐变雾带改为 1dp 分割线；标题 16sp → 20sp 粗体；
  顶栏高度 56 → 50dp；删掉「GitHub · 磨砂玻璃」这类设计说明副标题。
- **Insets 判定改为白名单**：原逻辑认为「有通栏就免外壳 padding」，但只有 `Search`
  与 `Settings` 真正自己消费 `LocalFrostContentInsets`，导致 `Home` / `Discover`
  从 y=0 开始绘制、被半透明通栏盖住，出现双层重影大字。现由 `consumingTabRoutes`
  显式声明，其余页面一律由外壳补 padding。
- **底部导航悬浮化**：`NavBarSideGap` 14 → 18dp、底部间距 12 → 14dp、圆角 28 → 27dp；
  卡片与排版的紧凑化：`CardPaddingH` 16 → 14dp、`CardPaddingV` 14 → 11dp、
  `CardRadius` 16 → 14dp、`CardGap` 8 → 6dp。
- **逐页收口**：仓库列表删掉与外壳重复的自绘标题、星标改为可点文本、去掉三层叠加的
  padding；「我的」页头部由垂直堆叠改为横排（头像 52dp 靠左，昵称/`@login`/bio 在右，
  元信息合并为一行，统计字号下调）；功能列表从整行绿色胶囊改为白底行 + 右侧 `›`；
  发现页删设计说明副标题、刷新并入榜单 Tab 行、精选卡「分享」从底部挪到标题右侧；
  下载管理 / 权限体检 / 镜像设置 / 发布版本 / 版本详情 5 个二级页改为由外壳统一提供
  通栏与返回键（`secondaryBarTitle()` 路由映射），不再各画一份。
- **发现页榜单改版**：每行改为「序号 + 仓库名 + 描述 + `● 语言 / ★ n / ⑂ n / N 天前更新`」，
  补上相对更新时间（`SimpleDateFormat` 解析 ISO，项目未启用 `java.time` desugaring）；
  删掉每卡重复的平台推断行，口径说明移到列表末尾只出现一次。

### 修复

- **版本详情永远显示「未找到该应用」**（从仓库详情、搜索进入时必现）：原实现从
  `DiscoverViewModel.uiState.allItems` 按 `owner/name` 匹配，而该缓存只有发现页刷过榜单
  才有内容，其它入口点进来永远匹配不到。现改为 `ReleaseListViewModel` 按 `owner/name`
  自行拉取 releases，空态区分「加载中 / 请求失败 / 未找到该版本 / 仓库无发布」四种。
- **版本详情无法定位到指定版本**：路由补可选 `tag` 参数
  （`release_detail/{owner}/{name}?tag={tag}`，tag 经 `Uri.encode`），发布版本列表项
  此前没有点击行为、根本进不去详情，现已可点并携带版本号；不传 tag 的入口回落到最新版。
- **登录后「按钮变灰、点击无反应」**：`AuthViewModel.doSignInWithPat()` 的
  `isSubmitting = false` 写在 `when` 之后且没有 `try/finally`，任一异常或取消就永久停在
  `true`，而该状态同时控制输入框与按钮的 `enabled`。现包 `try/finally` 复位，
  `CancellationException` 在 ViewModel 与 `GitHubAuthApi.getCurrentUser()` 两处原样重抛。
- **粘贴的 token 带换行导致 401**：登录前对 token 做 `trim()`（`Bearer xxx\n` 请求头非法）。
- **「我的」页头像从不加载**：`ProfileHeader` 只有 `Surface` + 首字母文字，全文件没有图片
  加载。现首字母垫底、`AsyncImage` 覆盖其上（成功盖住字母，失败自然露出）。

### 变更（安全性）

- **token 输入框改为明文**：去掉 `PasswordVisualTransformation` 与安全键盘
  （`KeyboardType.Password` → `Text`）。打码后用户无法核对首尾是否粘全、是否带进空格。
  TOTP 密钥框属长期密钥，保留打码。

## [0.19.3] - 2026-11-29

### 修复

- **网络层三项加固（P0）**：`CancellationException` 不再被 `catch (Exception)` 吞成"网络错误"（改
  `runCatching` + 原样重抛，DOWNLOAD 取消也走前置分支）；`AuditSink` 改为必需注入，生产侧不再静默
  降级成 `NoOpAuditSink`；5 处独立 `HttpClient(OkHttp)` 收归 `GitHubHttpClientFactory`，
  `app/` 内 `api.github.com` 字面量清零。

- **分页契约落地**：`core:domain` 新增 `PageResult<T>(items, truncated, nextPath)`，
  `requestAllPages` 改为返回它、且 mapper 语义修正为"一页的元素列表"（原签名会把每页结果
  整体塞进 list，得到 `List<List<T>>`，这也是它上线后一直没人接的原因）。

- **仓库设置的危险操作补二次确认**：`GitHubWriteApi` 早已把可见性/归档变更标成 `dangerous`，
  界面却只给"删除仓库"挂确认弹窗——改可见性只需按一次「保存设置」。现在保存前按方向弹
  `DangerConfirmSheet`（写清「公开 ⇄ 私有」方向、归档后立即只读、以及可撤销性），
  保存成功后推进基线，同一变更不会被要求确认第二次。

- **Issue 列表接上分页契约**：跟随 `Link` 头最多取 5 页 × 30 条，被截断时以 error 色提示
  「已加载前 N 条，还有更多未显示」，不再把首页当全量。

- **星标 / 搜索的「还有下一页」改由 `Link` 头回答**：星标不再用"本页条数 == perPage"猜
  （末页恰好满页会多出一个点不出内容的「加载更多」）；搜索不再拿 `total_count` 当分页信号
  （它是全量命中数，与能否再取下一页不是一回事）。

- **首页登录卡在「正在获取授权码」（真机首跑反馈）**：Device Flow 的端点在 `github.com`
  （不是 `api.github.com`），该域名在国内常被阻断；本次实测同一网络下
  `github.com/login/device/code` 25 秒无响应，而 `api.github.com/rate_limit` 200 / 0.38 秒。
  一次网络失败被四处细节放大成"卡死"：
  ① auth 客户端超时 30s × start 阶段重试 3 次（2s/4s 退避）≈ 最长 **96 秒**；
  ② Requesting 态界面只有一个转圈，没有取消、没有预算说明；
  ③ `GitHubOAuthApi` 的 `catch (Exception)` 把 `CancellationException` 一并吞成 "network error"，取消无效；
  ④ `AuthViewModel.deviceFlowJob` 结束后不释放，卡住后每次点击都被 `isActive` 拦掉，只能重启应用。
  修法：超时收紧为 connect 8s / socket 12s / request 12s；start 重试 3 → 2（预算 ≈ **26 秒**）；
  两处 catch 先捕获 `CancellationException` 原样上抛；`beginDeviceFlow` 用 `try/finally` 释放 job；
  Requesting 分支加「取消」按钮与"最长约 26 秒 · 可改用上方 Token"说明。
  附登录方式结论：GitHub 已于 2020-11-13 停止 REST API 的密码认证、2021-08-13 停止 Git 操作的密码认证
  （官方公告），**"用户名 + 密码"登录不可行**；可用路径是 PAT（走 `api.github.com`，已实现）与
  Device Flow（走 `github.com`）。

- **登录页把可达通道放回首位（真机反馈的第二层问题）**：上一版只给 Device Flow 加了进度与出口，
  但首屏仍是它——用户点的"GitHub 账号登录"其实就是 Device Flow，在网络不通的环境里怎么修都还是卡。
  本次调整：
  ① **Token 登录卡移到第一位**，标题改「GitHub 账号登录 · Token（推荐）」，副标题写明 Token 走
  `api.github.com`（国内通常可达）与创建路径；Device Flow 移到第二位，标题改
  「GitHub 授权登录 · 授权码（需能直连 github.com）」，按钮改「发起授权码登录」，
  不再用"账号登录"这个词伪装成唯一入口；
  ② Device Flow 发起失败或轮询连续出错中止时，`AuthUiState.suggestTokenLogin` 置 true，
  界面滚回顶部并**聚焦 Token 输入框**（`FocusRequester`），用户下一步直接粘贴即可；
  ③ 错误提示从 Token 卡片内部提到页面级（原先"通知通道 Token 无效"也显示在 Token 卡里，指向错误）；
  ④ 修正 `MAX_START_ATTEMPTS` 常量与注释不符：KDoc 与界面都承诺 ≈26 秒（2 次尝试），
  而常量仍是 3（实际 3 × 12s + 2s + 4s = 42s），等于对用户谎报预算。改为 2，并补一条
  「重试用尽请求次数必须正好等于 2」的回归用例，防止后续有人把次数调回去。

### 变更

- **搜索「加载更多」跟随 `Link` 路径续拉**：删掉 `hits.size / PAGE_SIZE + 1` 的页码算术——
  某页条数不等于 `PAGE_SIZE`（服务端过滤/截断）时会重复请求同一页或直接跳过一页；
  `GitHubSearchApi` 新增 `searchNext(path, query)`，直接请求上一页 `rel="next"` 给出的相对路径。

- **Fork 预览补截断信号**：`listForks` 返回 `PageResult<ForkItem>`，预览被截断时说明
  「已加载前 N 个 Fork，GitHub 还有更多未取回」，不再把 10 个预览当全量。

- **`.maestro/01` 登录页断言随卡片顺序更新**：Token 卡标题、授权码按钮文案、Device Flow 卡片标题
  三项断言改为当前代码字面量，并给两个第二屏入口补 `scrollUntilVisible`。

## [0.19.2] - 2026-11-28

### 变更

- **发版链路（#29）**：`version.json` 的 `fingerprint` 改为从 `apksigner verify --print-certs` 解析的
  **签名证书 SHA-256**。此前该字段误填 APK 文件摘要（与 `spec/ROADMAP.md` M0-08 的证书指纹语义不符），
  导致按证书做校验的客户端永远不可能匹配。解析失败即失败，不允许回退成文件摘要；新增可选
  `GHC_EXPECTED_CERT_SHA256` 钉值断言（未配置时打印 notice，不阻塞密钥轮换）。
  本版是本修正后**首次发版**，`version.json` 的 `fingerprint`（证书指纹）与 `sha256`（文件摘要）应当不同值。
- **E2E 资产（#30）**：M4-10 落地 12 条 Maestro 场景（`.maestro/`，覆盖登录页三入口、PAT 登录闭环、
  起始页、底部导航、发现页分类与三榜单口径、我的页 12 入口、通知中心、星标、下载+镜像、应用库、主题切换），
  附本地真机执行手册 `docs/E2E-LOCAL-DEVICE.md` 与 `tools/run_maestro_local.sh`。
- **CI（#27 / #28）**：`nightly` 设备环节改为按 `/dev/kvm` 条件执行；无 KVM 时跳过设备环节并在
  job summary 显式声明，不再每夜假红，也不再假装跑过设备测试。

### 修复

- **本地真机 E2E 场景与脚本（#32）**：12 条场景在首跑前逐条对回代码，修掉 8 处会直接跑挂的问题——
  `01` 的 `github_pat_...` 重复断言且漏掉通知通道的 `ghp_...`；`02` 未声明 `tags`，导致
  `--exclude-tags signin` 形同虚设；包装脚本用 `|| 重跑全量` 把失败掩盖成"跑了两遍"；
  `07`/`08`/`10` 直接操作"我的"页第二屏的入口却未滚动；`10` 拿条件渲染的 `清空已完成记录` 做断言；
  `09` 的 chips 可能只暴露 `contentDescription`；`03` 用 `仓库` 判"在仓库页"（该词底部 tab 上也有）。
  手册新增「附录 A 断言来源」逐条给出断言到代码行的出处，并列出这批缺陷的逐条性质与处置。
- **登录页小屏可达性（#32，应用缺陷）**：`LoginScreen` 根 `Column` 无滚动容器，三张卡片超过一屏时
  底部「通知通道」卡片与「绑定通知通道」会被裁掉，功能不可达。补 `verticalScroll`，
  高度仍由 `fillMaxSize()` 定，内容不足一屏时 `Arrangement.Center` 照旧生效。
- **发版证书指纹双路交叉校验（#32）**：新增 `tools/verify_apk_cert.py`（纯 Python，直接解析 APK 签名块取
  v2/v3 签名者的证书 SHA-256，不依赖 apksigner），发版时用它复核 `apksigner` 的解析结果——
  两条独立路径必须给出同一个值，避免"正则在某个 apksigner 版本上失配、写进 version.json 的指纹是错的"
  这类静默错值。SECURITY.md 同步给出离线复核命令。

### 未验证项（如实标注）

- 12 条 Maestro 场景**尚未在真机执行过**（沙箱无设备、CI 无 KVM）；首跑结果需回填手册第六节。
- 本版之前的 v0.19.1 产物里 `fingerprint` 仍是 APK 摘要（旧语义）；已发布资产不覆写，
  校验 v0.19.1 时请以 `sha256` 字段为准，证书指纹见 `SECURITY.md`。

## [0.19.1] - 2026-11-28

### 变更

- **通知中心（P-209 / PR #23）**：界面文案迁入 `feature/profile/presentation/res/values/strings.xml`（11 条）；
  `NotificationsViewModel` 改为输出 `NotificationsError` 语义类型，不再产出中文字符串；
  `Card` / `MaterialTheme.colorScheme` 全部换为 Frost 令牌；卡片、错误态、空态补齐无障碍语义
  （`contentDescription`、`liveRegion`、装饰元素 `clearAndSetSemantics`）。字符串白名单 37 → 35。
- **发现页（P-210 / PR #25）**：文案迁入 `feature/discover/presentation/res/values/strings.xml`（36 条）；
  `DiscoverViewModel` 输出 `RankNoteKind` / `DiscoverError`，文案下沉界面层；配色全换 Frost 令牌。
  字符串白名单 35 → 33，UI 审计基线同步收紧（`--update-baseline`）。

### 修复

- **发现页历史缺陷**：刷新失败此前完全静默（`ShowMessage` 事件有生产者、消费方丢弃），现改为
  `refreshError` 状态 + 错误行 + 重试；删除卡片内与整卡同义的「详情 / 下载」嵌套 clickable；
  语言（10）/ 分类（6）筛选条在窄屏溢出裁切，改为 `horizontalScroll`；
  `fullName.split("/")` 改用 `ownerLogin` 并在 owner/name 不可解析时不提供点击。
- **重构期回归（CI 捕获）**：`ReleaseDetailScreen` 与 `DiscoverScreen` 复用同一个 `DiscoverViewModel`，
  重构中一度误删 `resolveDownload` / `onDownloadAsset`（编译失败）与既有
  `@Suppress("LongParameterList")`（detekt 阈值 7 触发）。两者均已恢复，并在 KDoc / 注释中标注复用关系。
- **文档漂移**：`spec/ROADMAP.md` 字符串化存量由 39 修正为实测 33；`gradle.properties` 覆盖率实测行
  更新为 `26759/73209 = 36.55%`（CI verify 实测，阈值 33）。

### 无破坏性变更

无权限变更、无新增路由、无 API 行为变更；两屏均为纯重构。

## [0.19.0] - 2026-11-27

### 新增

- **版本单一真源**：`gradle.properties` 统一声明 `ghcVersionName` / `ghcVersionCode` / `ghcCoverageThreshold`，
  构建脚本不再硬编码版本号；CI 校验「gradle.properties == git tag == version.json」三处一致。
- **CI 四件套**：`ci.yml`（8 门禁 + 并行预检 + 版本校验）、`release.yml`（签名构建 + 硬断言 + 产物三件套）、
  `security.yml`（OSV / gitleaks / 依赖锁定 / SBOM）、`nightly.yml`（Maestro / Paparazzi / 基准）。
- **行为规格体系**：`spec/parity/`（基线锁定、清洁室 SOP、七步法、P-XXX 模板与首个规格 P-101）、
  `spec/adr/ADR-001`、`spec/threat-model.md`、`spec/ROADMAP.md`。
- **P-101 UpdateLevel**：纯函数更新语义判定（x.y 变化强制、仅 z 变化可选、同版本指纹不同可选、
  版本不可解析静默、跳过记指纹、30 分钟安装 TTL），附 15 条验收用例。
- **Room 结构安全门禁**：schema 导出 + `RoomSchemaGateTest`（version ≥2 必须有 Migration 且已注册），
  并补齐 DownloadDatabase v1→v2 迁移（新增 `expectedSha256` 列）。
- **覆盖率阈值门禁**：`tools/check_coverage.py`（阈值来自 `gradle.properties`，当前 60%）。
- **协作模板**：PR 模板（规格 ID / 端点探测证据 / UI 三门禁自查）、缺陷与建议 ISSUE 模板、
  dependabot、gitleaks 配置。

### 变更

- release 构建开启**混淆与资源压缩**（新增 `app/proguard-rules.pro`）。
- release 签名改为从 CI Secrets 还原 `app/release.keystore`；**无密钥直接失败，不再有明文口令兜底**。
- 依赖治理：移除未使用的 `KSafe` 与 jitpack 仓库、修正错误的 `fileprovider` alias；
  依赖来源收敛为 `google()` + `mavenCentral()`；Kotlin/Java toolchain 统一为 17。
- 移除零源码空壳模块 `feature/release/*` 与 `feature/share/presentation`（实现时随功能创建）。
- 移除脚手架残留 `PlaceholderScreen` / `DownloadEntryScreen` 与过期 TODO。
- 17 份历史交付报告归档至 `docs/versions/`，并附「版本 → 报告 → tag」索引。

### 安全

- release 签名指纹与 `ApkSignatureVerifier` 的钉子改为指向正式密钥（debug 指纹仅保留兼容期）。
- 威胁模型与写操作安全 Gate 落为 `spec/threat-model.md`，纳入评审流程。

### 已知限制

- `ApkSignatureVerifier` 的正式指纹需在首次用真实密钥发布后固化（当前仍为 debug 指纹，兼容期）。
- 字符串资源化（M0-18）依赖 UI 里程碑的组件化改造，尚未完成。
- Room 的真实 MigrationTestHelper 迁移测试需在 schema 首次 bump 时补齐（历史 schema JSON 尚未入库）。

### 本轮新增（P-205 ~ P-207）

- **P-205 仓库写操作界面**：仓库设置（简介 / 可见性 / 归档）、新建仓库、上传文件三屏与三个 ViewModel；
  删除仓库走 `DangerConfirmSheet` 并要求逐字输入仓库名；上传路径先过 `UploadPathValidator`
  （拒绝绝对路径、`..` 穿越与空段）；新增三条路由 `repo_settings` / `create_repository` / `upload_file`。
- **P-206 Frost 化与无障碍**：「我的」页与「星标仓库」页改用 `FrostCard` 与 Frost 令牌；
  11 个入口按钮、排序筛选片、移除星标按钮补 `contentDescription` / `semantics`。
- **P-207 字符串化第 1 批**：starred 域界面文案全部进 `strings.xml`；
  ViewModel 不再吐中文文案，改为吐语义消息（`StarredMessage` / `StarredErrorKind`）由界面层映射。

### 本轮修掉的门禁缺陷

- 字符串化门禁（konsist 规则 13）此前同时存在**误报**（KDoc 里的中文引号被当成文案）与**漏检**
  （feature 层 30+ 个界面文件根本不在扫描范围内），且只拦"新增"不拦"登记项失效"——
  现改为：先剔除注释再判定、覆盖 feature 全量、**双向棘轮**。
- UI 审计脚本的硬编码中文上限原本写成 `max 999`（形同虚设），nightly 还带 `|| true` 吞掉失败——
  现改为可机读基线的**真棘轮**，CI 与 nightly 均以 `--strict` 失败退出。
- 修掉 P-204 遗留的三处红灯：`RepoDataTest` 缺 `writeApi` 实参、`DangerConfirmSheet` 连续 KDoc、
  领域测试替身未实现新增的四个写操作契约。

### 已发布：v0.19.0（2026-11-27）

- Release：<https://github.com/Tommyface/github-android-client/releases/tag/v0.19.0>
- 产物三件套：`github-android-client-v0.19.0.apk`（3,523,641 字节） + `.sha256` + `version.json`
- APK SHA-256：`6b54686acc1b12bbe763c6b1427e701048d49fac62afe9bfe22d561a1a2c7c62`
- 签名证书 SHA-256：`e86de404352ba7a1a03f3ed80565a6fd56d9f50672fbf106db160d796c62cb77`
  （与 README / SECURITY.md / `ApkSignatureVerifier` 钉的值一致 —— M0-08 由"待固化"变为"已实测确认"）
- 本次发版前修掉了 release 流水线的四处硬伤（此前该流水线**从未实跑过**）：
  1. CHANGELOG 步骤直推受保护的 `main` → 改推一次性分支；
  2. 自动生成器覆盖人工版本说明 → 已有同名章节则跳过生成；
  3. R8 缺失类（`error_prone_annotations` 等 compileOnly 注解）→ 按事实补 `dontwarn`；
  4. release 签名口令环境变量名与约定插件对不上 → 统一为 `GHC_*`；
  5. APK 体积下限按未混淆体积设为 5 MB → 混淆压缩后实测 3.5 MB 被误判 → 下限改 2 MB。
