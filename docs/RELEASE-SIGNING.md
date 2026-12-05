# 发布签名与密钥管理

> 目标：任何一台机器、任何一次 CI 构建出的正式包，签名证书都与上一次发布完全一致；
> 同时保证 release 私钥不出现在仓库、日志、命令行任何一个地方。

## 两套签名，用途完全不同

| | 文件 | 是否入库 | 口令 | 用途 |
|---|---|---|---|---|
| debug | `app/debug.keystore` | **是**（`.gitignore` 里显式 `!` 放行） | `android`（公开约定） | 内部装机、覆盖安装 |
| release | `app/release.keystore` | **否**（`*.keystore` 默认忽略） | 仅 CI Secret / 本地环境变量 | 对外发布 |

debug 签名的证书指纹（可作为「换环境后签名是否一致」的基准）：

```
59C6360807FC8EB3700F067093CDF1CA2C8E2D4AA026EBCD353A3AEA4ED8CDB8
```

它之所以能入库：debug 包本来就允许调试、允许被任何人重签，签名在这里不构成安全边界。
**release key 相反：它是这个 applicationId 的唯一身份，泄漏即等于任何人可以发布冒充包。**

## 密钥放在哪

GitHub → Settings → Secrets and variables → Actions：

**Secrets**（四个，建议挂在 `release` 环境上，而不是仓库级）

| 名称 | 内容 |
|---|---|
| `GHC_KEYSTORE_B64` | `release.keystore` 的 Base64：`base64 -w0 app/release.keystore` |
| `GHC_KEYSTORE_PASSWORD` | storePassword |
| `GHC_KEY_ALIAS` | keyAlias |
| `GHC_KEY_PASSWORD` | keyPassword |

**Variables**（一个，非机密，放仓库级即可）

| 名称 | 内容 |
|---|---|
| `GHC_EXPECTED_CERT_SHA256` | release 证书的 SHA-256，大小写、冒号随意（断言里会归一化） |

为什么指纹用 Variable 而不是 Secret：轮换密钥时，Variable 的改动是可见、可审阅的 diff；
Secret 改了没人知道改成了什么，反而给"偷偷换 key"留了空间。

取值方式（两种等价，任选其一）：

```bash
# 从密钥库取（推荐，首次配置时用）
keytool -list -v -keystore app/release.keystore -storepass "$GHC_KEYSTORE_PASSWORD" | grep SHA256

# 从上一版已发布产物取（核对用）
apksigner verify --print-certs github-android-client-X.Y.Z-universal.apk | grep 'SHA-256 digest'
```

## `release` 环境

`release.yml` 的 job 声明了 `environment: release`，环境本身负责两件事：
**密钥注入的边界**和**发布留痕**。人工审批是这层上的可选项，不是必需品。

**当前状态（0.21.0 起）**：关闭了 Required reviewers。推 tag 直接构建、直接发布，
不再停在 "Waiting for approval"。理由是这个仓库只有一个人在发版，
每次点一下批准只是多一次点击，拦不住误操作（tag 推错了，批准这一步照样会点）。

要重新开启（多人协作、或想让发版必须停下来看一眼时）：

1. Settings → Environments → `release`
2. 勾选 **Required reviewers**，加上负责发版的人
3. 可选：**Deployment branches** 限制为 `main` 与 `v*` tag

开启后：job 停在 "Waiting for approval"，批准后才构建，密钥也只在批准之后注入，
每次发布都有"谁批的、什么时候"的记录。

四个密钥 Secret 建议**迁到该环境**（Environment secrets 优先于 Repo secrets）。
不迁也能跑，但就少了"只有该环境（及批准后）才注入"这层隔离。

## 本地发正式版

Convention plugin 的读取顺序是 Gradle 属性优先、环境变量兜底。**本地一律用环境变量**：

```bash
export GHC_KEYSTORE_PASSWORD='...'
export GHC_KEY_ALIAS='...'
export GHC_KEY_PASSWORD='...'
cp /path/from/password-manager/release.keystore app/release.keystore
./gradlew :app:assembleRelease
rm -f app/release.keystore   # 用完即删，别留在工作区
```

不要用 `-PghcKeystorePassword=...`：Gradle 属性会进命令行，`ps` 与 shell history 都能看到。

## 轮换密钥

**只有在确认泄漏、或迁移到 Play App Signing 时才轮换**。自签名分发（本项目走 GitHub Release）
没有托管方，换 key 意味着老用户无法覆盖安装，必须卸载重装——所以轮换要和版本说明一起发布。

步骤：

1. 生成新 keystore，确认有效期足够长（`keytool -list -v` 看 Valid 到哪一年）
2. 更新 Secret `GHC_KEYSTORE_B64` 与三个口令
3. 更新 Variable `GHC_EXPECTED_CERT_SHA256` 为新指纹
4. 让 `release.yml` 跑一次，确认断言通过、产物可安装
5. 在 Release 说明里写明"本次更换签名，需要卸载旧版后重装"

如果切换 Play App Signing：上传密钥（upload key）可以随时轮换，真正的 app signing key 由 Google 托管，
上述风险随之消失——这也是长期建议。

## 丢了怎么办

| 丢失内容 | 后果 | 应对 |
|---|---|---|
| `release.keystore` 文件 | 无法再签出可覆盖安装的包 | 只能换新 key + 要求用户卸载重装；无技术手段恢复 |
| 口令（文件还在） | 同上（keystore 无法打开） | 无解，只能轮换 |
| Secret 配置 | 发布流水线红 | 用备份的 keystore 与口令重新填 |

因此必须做**离线双备份**：keystore 文件与口令分开存放（例如加密 U 盘 + 密码管理器/纸质记录），
且至少一份不在同一物理位置。在线备份只有一份时，账号被盗 = 密钥一起没了。

## 跨环境/跨机器怎么保持一致

目标是**同一个 applicationId 下的包能被覆盖安装**，所以不同环境签出来的包，签名必须来自同一把私钥。
三件事按重要性排序：

1. **debug 包**：靠入库的 `app/debug.keystore`。任何机器 clone 下来就是同一把钥匙，`adb install -r` 永远互盖。
   这就是 PR #38 特意把它放进仓库的原因——它本来就不是秘密，Android 官方模板默认口令 `android`。
2. **release 包**：私钥绝不能入库。分发的唯一路径是 GitHub 上的 Secret（CI）或密码管理器（本地）。
   环境之间靠 `tools/sync-signing-secrets.sh` 一键对齐，不靠人抄。
3. **指纹断言**：`GHC_EXPECTED_CERT_SHA256` 是"签名没被换过"的检测器。它只能配一次、由一处生效，
   多个环境各配一份就会出现"CI 通过、本地包装不上"这种最难查的错位。

一键对齐（写 Secret + 写指纹 Variable，口令交互输入）：

```bash
tools/sync-signing-secrets.sh app/release.keystore
```

密钥库放在私有仓时的写法（换机器只需 gh 有权限，不必手动搬文件）：

```bash
tools/sync-signing-secrets.sh --key-repo Tommyface/ghc-keys keys/release.keystore
```

不建议的做法，以及在什么前提下才可接受：

| 做法 | 问题 | 何时可接受 |
|---|---|---|
| 把 `release.keystore` 提交进主仓库 | 等于公开私钥，任何人能签出"官方更新" | 永远不可接受 |
| 提交进私有仓并 clone 到工作区 | 私钥落到磁盘，容易误 commit 到主仓 | 可以，但私有仓要开 2FA、只自己可读，且工作区路径进 `.gitignore` |
| 用 1Password/CI Secret 手动复制粘贴 | 换机器时容易抄错、抄漏 | 应急可以，长期应该脚本化 |
| 每次构建生成随机签名 | 无法覆盖安装，用户必须卸载 | 只在纯本地调试、不对外分发时 |

私有仓方案的完整约束（如果选它）：仓库私有 + 只有 owner 可读 + 开 2FA + 开启 secret scanning，
仓库里只放 `*.keystore` 与一份写明口令怎么取的 README（口令本身仍走密码管理器，不写进仓库）。
这样即使仓库泄漏，没有口令也打不开 keystore。

## CI 侧已有的硬断言

`release.yml` 会依次校验，任何一条不过就红：

1. 四个 Secret 齐全（缺失直接失败，禁止明文口令兜底）
2. 产物存在、体积过下限、签名可解析
3. `GHC_EXPECTED_CERT_SHA256` 必须配置且与产物逐字相等（归一化后比较）
4. `tools/verify_apk_cert.py` 独立解析签名块，与 `apksigner` 文本输出交叉校验
   （两条独立路径给出同一个指纹，防止正则失配写出错的 fingerprint）
