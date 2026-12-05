#!/usr/bin/env python3
"""校验真源（BundledFeatured.kt）里的精选仓库是否仍然有效。

精选清单是硬编码的产品配置，仓库改名、迁移、归档后不会自动失效：
用户点进「版本详情」只会看到一句「该仓库暂无 Release 或拉取失败」，很难排查。
本脚本逐个请求 GitHub API，报告：

  * 仓库不存在（404）—— 清单需要改成新 owner/name 或删除
  * 仓库存在但没有 Release —— 对「发现 → 下载 APK」的入口没有意义
  * 请求被限流或网络失败 —— 本次结果不可信，脚本以非零退出提示

用法：
    GITHUB_TOKEN=xxx python3 tools/check_featured.py
    python3 tools/check_featured.py --token xxx --strict

仅本地/发版前手工执行，不接入 CI：CI 里打 GitHub API 会额外吃额度与网络抖动。
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

CATALOG = (
    Path(__file__).resolve().parent.parent
    / "feature/discover/data/src/main/kotlin/com/gy/githubclient/feature/discover/data/catalog/BundledFeatured.kt"
)

# FeaturedRepo("owner", "name", ...) 与多行写法都能命中。
ENTRY = re.compile(r'FeaturedRepo\(\s*(?:")?([\w.-]+)(?:")?\s*,\s*(?:")?([\w.-]+)(?:")?\s*,')


def entries(text: str) -> list[tuple[str, str]]:
    return ENTRY.findall(text)


def api(path: str, token: str | None) -> tuple[int, object]:
    req = urllib.request.Request(f"https://api.github.com{path}")
    req.add_header("Accept", "application/vnd.github+json")
    req.add_header("User-Agent", "ghc-featured-check")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            return resp.status, json.loads(resp.read().decode())
    except urllib.error.HTTPError as e:
        return e.code, None
    except Exception as e:  # noqa: BLE001 - 网络异常统一当作"未知"
        return -1, str(e)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--token", default=os.environ.get("GITHUB_TOKEN"))
    parser.add_argument("--strict", action="store_true", help="有任何问题时以非零退出")
    args = parser.parse_args()

    found = entries(CATALOG.read_text(encoding="utf-8"))
    if not found:
        print(f"未能从 {CATALOG} 解析出条目，正则可能需要更新")
        return 2

    problems: list[str] = []
    for owner, name in found:
        full = f"{owner}/{name}"
        code, repo = api(f"/repos/{owner}/{name}", args.token)
        if code == 404:
            problems.append(f"不存在：{full}（仓库已改名/删除，请更新清单）")
            print(f"✗ {full}: 404")
            continue
        if code != 200 or not isinstance(repo, dict):
            problems.append(f"无法校验：{full}（HTTP {code}，可能是限流或网络问题）")
            print(f"? {full}: HTTP {code}")
            continue

        canonical = repo.get("full_name") or full
        if canonical.lower() != full.lower():
            problems.append(f"已改名：{full} → {canonical}")
            print(f"! {full}: 实际是 {canonical}")

        code, releases = api(f"/repos/{canonical}/releases?per_page=1", args.token)
        if code != 200:
            problems.append(f"Release 查询失败：{canonical}（HTTP {code}）")
            print(f"? {canonical}: releases HTTP {code}")
        elif isinstance(releases, list) and not releases:
            problems.append(f"无 Release：{canonical}（发现页点进去是空态，建议换仓库或改入口）")
            print(f"✗ {canonical}: 没有 Release")
        else:
            print(f"✓ {canonical}")

    print()
    if not problems:
        print(f"全部 {len(found)} 条精选仓库有效且都有 Release")
        return 0
    print(f"发现 {len(problems)} 个问题：")
    for p in problems:
        print(f"  - {p}")
    return 1 if args.strict else 0


if __name__ == "__main__":
    sys.exit(main())
