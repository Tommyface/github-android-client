#!/usr/bin/env bash
# 把发布签名所需的东西一次性写进 GitHub，避免换机器/换人时靠手抄口令。
#
# 写进去的东西：
#   - release 环境的四个 Secret：GHC_KEYSTORE_B64 / GHC_KEYSTORE_PASSWORD / GHC_KEY_ALIAS / GHC_KEY_PASSWORD
#   - 仓库级的 Variable：GHC_EXPECTED_CERT_SHA256（证书指纹，断言用）
#
# 用法：
#   tools/sync-signing-secrets.sh app/release.keystore
#   tools/sync-signing-secrets.sh --key-repo Tommyface/ghc-keys keys/release.keystore
#
# 前置：gh 已登录（gh auth status），本机有 keytool（JDK 自带）。
# 口令交互输入，不回显、不进 shell history。

set -euo pipefail

REPO="${GHC_REPO:-Tommyface/github-android-client}"
ENVIRONMENT="${GHC_ENVIRONMENT:-release}"
KEY_REPO=""
KEYSTORE=""

die() { echo "❌ $*" >&2; exit 1; }
say() { echo "→ $*"; }

while [ $# -gt 0 ]; do
  case "$1" in
    --repo) REPO="$2"; shift 2 ;;
    --env) ENVIRONMENT="$2"; shift 2 ;;
    --key-repo) KEY_REPO="$2"; shift 2 ;;
    -h|--help) sed -n '2,18p' "$0"; exit 0 ;;
    -*) die "未知参数 $1" ;;
    *) KEYSTORE="$1"; shift ;;
  esac
done

command -v gh >/dev/null || die "没装 gh（https://cli.github.com）"
command -v keytool >/dev/null || die "找不到 keytool，需要 JDK"
gh auth status >/dev/null 2>&1 || die "gh 未登录，先执行 gh auth login"

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

# 密钥库可以从私有仓拉，这样换机器时不用手动搬文件
if [ -n "$KEY_REPO" ]; then
  [ -n "$KEYSTORE" ] || die "--key-repo 需要再给一个仓内路径，例如 keys/release.keystore"
  say "从私有仓 $KEY_REPO 拉取 $KEYSTORE"
  gh api "repos/$KEY_REPO/contents/$KEYSTORE" -H "Accept: application/vnd.github.raw" \
    > "$TMP_DIR/release.keystore" || die "拉取失败（私有仓需要 gh 有 repo 权限）"
  LOCAL_KEYSTORE="$TMP_DIR/release.keystore"
else
  [ -n "$KEYSTORE" ] || die "用法：$0 <keystore 路径> [--key-repo owner/repo]"
  [ -f "$KEYSTORE" ] || die "$KEYSTORE 不存在"
  LOCAL_KEYSTORE="$KEYSTORE"
fi

say "密钥库：$LOCAL_KEYSTORE"

echo
read -r -p "keyAlias: " KEY_ALIAS
read -r -s -p "storePassword: " STORE_PASSWORD; echo
read -r -s -p "keyPassword（与 storePassword 相同则直接回车）: " KEY_PASSWORD; echo
[ -n "$KEY_PASSWORD" ] || KEY_PASSWORD="$STORE_PASSWORD"

# 先用 keytool 验一遍口令和别名，错了别往 CI 里写垃圾
CERT_INFO="$(keytool -list -v -keystore "$LOCAL_KEYSTORE" \
  -storepass "$STORE_PASSWORD" -alias "$KEY_ALIAS" 2>/dev/null)" \
  || die "keytool 打不开密钥库：口令或别名不对"

FINGERPRINT="$(printf '%s' "$CERT_INFO" \
  | grep -i 'SHA256:' | head -1 | cut -d: -f2- | tr -d ' :' | tr 'A-Z' 'a-z')"
[ ${#FINGERPRINT} -eq 64 ] || die "提取指纹失败，请手动检查：keytool -list -v -keystore $LOCAL_KEYSTORE"

echo
say "证书指纹（SHA-256）：$FINGERPRINT"
say "有效期：$(printf '%s' "$CERT_INFO" | grep -i 'Valid from' | head -1 | cut -d: -f2-)"

# base64 用 GNUsed 兼容写法：-w0 在 macOS 上不存在
KEYSTORE_B64="$(base64 < "$LOCAL_KEYSTORE" | tr -d '\n')"

echo
say "写入 $REPO 的环境 $ENVIRONMENT（四个 Secret）"
printf '%s' "$KEYSTORE_B64"    | gh secret set GHC_KEYSTORE_B64        --repo "$REPO" --env "$ENVIRONMENT"
printf '%s' "$STORE_PASSWORD"  | gh secret set GHC_KEYSTORE_PASSWORD   --repo "$REPO" --env "$ENVIRONMENT"
printf '%s' "$KEY_ALIAS"       | gh secret set GHC_KEY_ALIAS           --repo "$REPO" --env "$ENVIRONMENT"
printf '%s' "$KEY_PASSWORD"    | gh secret set GHC_KEY_PASSWORD        --repo "$REPO" --env "$ENVIRONMENT"

say "写入仓库级 Variable：GHC_EXPECTED_CERT_SHA256"
gh variable set GHC_EXPECTED_CERT_SHA256 --repo "$REPO" --body "$FINGERPRINT"

echo
say "核对"
gh secret list --repo "$REPO" --env "$ENVIRONMENT"
gh variable list --repo "$REPO"

cat <<EOF

完成。之后发版流程：
  git tag vX.Y.Z && git push origin vX.Y.Z
  → release job 停在 Waiting for approval，批准后才构建

换机器时不必再手抄：同一台机器上重跑本脚本即可，或把 keystore 放进私有仓用 --key-repo 拉。
EOF
