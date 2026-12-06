#!/usr/bin/env python3
"""签名证书指纹一致性门禁（0.21.4）。

背景（历史事故）：0.20.0 更换了发布密钥，README 与 SECURITY.md 记录的是新指纹，
但 `ApkSignatureVerifier.RELEASE_CERT_SHA256` 仍是旧值。结果是应用内自更新下载
自己发布的正式包时，签名校验不通过、文件被删除、安装被拒绝——功能看起来在，
实际完全不可用，而且文件已经没了。

因此把指纹收敛成一处真源（`gradle.properties` 的 `ghcReleaseCertSha256`），
本脚本负责守住这条链：

  1. 真源本身是合法的 64 位 SHA-256 十六进制；
  2. README.md / SECURITY.md 公示同一个值（容忍大写与冒号分隔）；
  3. `ApkSignatureVerifier.kt` 里不再出现 64 位十六进制字面量（必须走 BuildConfig）。

可选：传入 keystore 参数时，用 keytool 读出实际证书指纹与真源比对，
把"文档写的是不是这把钥匙"也变成机器可查的事实。

用法：
  python3 tools/verify_cert_fingerprint.py
  python3 tools/verify_cert_fingerprint.py --keystore signing/release.keystore \\
      --alias ghc-release --storepass-file signing/.password
"""

from __future__ import annotations

import argparse
import re
import subprocess
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
GRADLE_PROPERTIES = REPO_ROOT / "gradle.properties"
README = REPO_ROOT / "README.md"
SECURITY = REPO_ROOT / "SECURITY.md"
VERIFIER = (
    REPO_ROOT
    / "feature/download/data/src/main/kotlin/com/gy/githubclient/feature/download/data/download/ApkSignatureVerifier.kt"
)

HEX64_RE = re.compile(r"\b[0-9a-fA-F]{64}\b")
PROPERTY_KEY = "ghcReleaseCertSha256"


def fail(message: str) -> None:
    print(f"::error::{message}", file=sys.stderr)
    raise SystemExit(1)


def read_truth() -> str:
    if not GRADLE_PROPERTIES.exists():
        fail(f"缺少 {GRADLE_PROPERTIES}。")
    for raw in GRADLE_PROPERTIES.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if line.startswith("#") or "=" not in line:
            continue
        key, _, value = line.partition("=")
        if key.strip() == PROPERTY_KEY:
            value = value.strip().lower()
            if not re.fullmatch(r"[0-9a-f]{64}", value):
                fail(f"{PROPERTY_KEY} 不是 64 位小写十六进制：'{value}'。")
            return value
    fail(f"gradle.properties 缺少 {PROPERTY_KEY}（正式签名证书指纹真源）。")


def normalize(text: str) -> str:
    """去掉冒号与空白，统一小写，便于比较 keytool 的 `86:40:...` 形式。"""
    return re.sub(r"[^0-9a-f]", "", text.lower())


def check_doc(path: Path, truth: str) -> None:
    if not path.exists():
        fail(f"缺少 {path.name}。")
    body = normalize(path.read_text(encoding="utf-8"))
    if truth not in body:
        fail(
            f"{path.name} 未公示当前正式指纹 {truth}。"
            "换密钥后必须同步 README 与 SECURITY.md，否则用户核验会误判。"
        )


def check_verifier_has_no_literal() -> None:
    if not VERIFIER.exists():
        fail(f"未找到 {VERIFIER}。")
    text = VERIFIER.read_text(encoding="utf-8")
    literals = [
        match
        for match in HEX64_RE.findall(text)
        # 调试密钥指纹是公开的、不随发布密钥变化，允许保留字面量。
        if match.lower() != "59c6360807fc8eb3700f067093cdf1ca2c8e2d4aa026ebcd353a3aea4ed8cdb8"
    ]
    if literals:
        fail(
            "ApkSignatureVerifier.kt 出现硬编码的 64 位十六进制指纹："
            f"{literals[:2]}。release 指纹必须从 BuildConfig 读取，"
            "否则换密钥时会重现 0.20.0 的自更新失效事故。"
        )


def check_keystore(keystore: Path, alias: str, storepass: str) -> None:
    if not keystore.exists():
        fail(f"keystore 不存在：{keystore}")
    result = subprocess.run(
        [
            "keytool",
            "-list",
            "-v",
            "-keystore",
            str(keystore),
            "-alias",
            alias,
            "-storepass",
            storepass,
        ],
        capture_output=True,
        text=True,
    )
    if result.returncode != 0:
        fail(f"keytool 读取 keystore 失败：{result.stderr.strip()[:200]}")
    match = re.search(r"SHA256:\s*([0-9A-Fa-f:]+)", result.stdout)
    if not match:
        fail("keytool 输出里没有 SHA256 行，无法核对。")
    actual = normalize(match.group(1))
    if actual != read_truth():
        fail(
            f"keystore 实际证书指纹 {actual} 与真源 {read_truth()} 不一致；"
            "真源写错了，或换密钥后忘了更新 gradle.properties。"
        )
    print(f"  keystore 实测指纹与真源一致：{actual}")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--keystore", type=Path)
    parser.add_argument("--alias", default="ghc-release")
    parser.add_argument("--storepass-file", type=Path)
    args = parser.parse_args()

    truth = read_truth()
    print(f"[cert] 真源 {PROPERTY_KEY} = {truth}")

    check_doc(README, truth)
    print("  README.md 公示值一致")
    check_doc(SECURITY, truth)
    print("  SECURITY.md 公示值一致")

    check_verifier_has_no_literal()
    print("  ApkSignatureVerifier 无硬编码 release 指纹")

    if args.keystore:
        if not args.storepass_file or not args.storepass_file.exists():
            fail("传入 --keystore 时必须同时给 --storepass-file。")
        check_keystore(
            args.keystore,
            args.alias,
            args.storepass_file.read_text(encoding="utf-8").strip(),
        )

    print("[cert] 指纹一致性门禁通过")


if __name__ == "__main__":
    main()
