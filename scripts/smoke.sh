#!/usr/bin/env bash
# M1 冒烟脚本：能自动跑的自动跑，跑不了的打印人工清单。
# 用法：./scripts/smoke.sh          跑单测 + 静态检查 + 打印人工清单
#      ./scripts/smoke.sh --fast   只跑单测，不跑 detekt
set -uo pipefail

cd "$(dirname "$0")/.." || exit 1

FAST=0
[[ "${1:-}" == "--fast" ]] && FAST=1

PASS=0
FAIL=0
FAILED_TASKS=()

run() {
  local name="$1"; shift
  printf '\n▶ %s\n' "$name"
  if "$@"; then
    printf '  ✅ %s\n' "$name"
    PASS=$((PASS + 1))
  else
    printf '  ❌ %s\n' "$name"
    FAIL=$((FAIL + 1))
    FAILED_TASKS+=("$name")
  fi
}

GRADLE_ARGS=(--console=plain -Dkotlin.compiler.execution.strategy=in-process)

# 本机没有 ANDROID_HOME 时回退到项目里 local.properties 的 sdk.dir，
# 否则 Gradle 会在配置阶段直接报 "SDK location not found"。
if [[ -z "${ANDROID_HOME:-}" && -f local.properties ]]; then
  sdk_dir=$(sed -n 's/^sdk\.dir=//p' local.properties | head -1)
  [[ -n "$sdk_dir" ]] && export ANDROID_HOME="$sdk_dir"
fi

# 注意模块类型不同，任务名不同：
#   Android library → testDebugUnitTest
#   纯 JVM 模块     → test
# 写错会直接以 "task not found" 失败，且此时一条单测都没跑。

# ── 1. 单元测试：核心链路 ────────────────────────────────────────────
run "repo 数据层单测（Issue/PR/Actions/Commits）" \
  ./gradlew :feature:repo:data:testDebugUnitTest "${GRADLE_ARGS[@]}"

run "repo 领域层单测（写操作校验）" \
  ./gradlew :feature:repo:domain:test "${GRADLE_ARGS[@]}"

run "auth 数据层单测（登录态）" \
  ./gradlew :feature:auth:data:testDebugUnitTest "${GRADLE_ARGS[@]}"

run "search 领域层单测（四类检索）" \
  ./gradlew :feature:search:domain:test "${GRADLE_ARGS[@]}"

run "download 数据层单测（Range 断点续传）" \
  ./gradlew :feature:download:data:testDebugUnitTest "${GRADLE_ARGS[@]}"

# ── 2. 静态检查 ──────────────────────────────────────────────────────
if [[ $FAST -eq 0 ]]; then
  run "detekt 静态检查" ./gradlew detekt "${GRADLE_ARGS[@]}"
fi

# ── 3. 人工清单 ──────────────────────────────────────────────────────
cat <<'EOF'

══════════════════════════════════════════════════════════════
以下 24 条必须真机点，脚本替代不了。逐条打勾，失败记现象。
完整版见 docs/SMOKE.md
══════════════════════════════════════════════════════════════

【账号】1  □ PAT 登录后直接进主页（不需杀进程）
        2  □ 多账号切换后头像与仓库列表同步变
        3  □ 退出登录后 token 从本机清除（设置里看不到残留）

【仓库】4  □ 文件树逐级下钻 + 任意层级返回
        5  □ README 里的相对图片能显示
        6  □ 语言占比条与 GitHub 网页一致
        7  □ Issue 列表 open/closed 切换有数据
        8  □ 点开 Issue 能看到正文 + 评论时间线
        9  □ 发一条评论，列表立刻出现
       10  □ 关闭 Issue 有二次确认，关闭后状态变
       11  □ PR 详情能看到可合并性
       12  □ Actions 运行详情有步骤级状态
       13  □ 大日志（>5MB）能打开不闪退

【发现】14  □ Trending 切日/周/月都有数据
       15  □ 切语言筛选结果变化
       16  □ 粘贴 github.com/owner/repo 能直达仓库页
       17  □ 粘贴 .../issues/123 能直达 Issue

【搜索】18  □ 四类（仓库/代码/Issue/用户）切换都有结果
       19  □ 翻页到底有"已到末尾"提示而非无限转圈

【下载】20  □ 下载 Release 资产，进度可见
       21  □ 下载到一半杀进程，重进能从断点续（不从头）
       22  □ 未授予"安装未知应用"时，提示可点击跳设置
       23  □ 装完 APK 后条目状态变"已安装"

【设置】24  □ 主题切浅/深/跟随系统，全应用即时生效

══════════════════════════════════════════════════════════════
EOF

printf '\n──────── 自动部分：通过 %d，失败 %d ────────\n' "$PASS" "$FAIL"
if [[ $FAIL -gt 0 ]]; then
  printf '失败项：\n'
  for t in "${FAILED_TASKS[@]}"; do printf '  - %s\n' "$t"; done
  exit 1
fi
printf '自动部分全绿。接下来按上面 24 条人工点验。\n'
