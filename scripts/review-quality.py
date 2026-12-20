#!/usr/bin/env python3
"""R-20 审阅质量评分卡入口。

真实 30 份脱敏材料未随仓提供时，运行合成材料回归（bench ReviewQualityBenchTest）；
真实材料到位后可用 --real 指定 labels.jsonl（当前只做存在性检查，不伪造评分）。
"""
from __future__ import annotations

import argparse
import base64
import json
import os
import subprocess
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def fetch_materials() -> int:
    root = ROOT / "fixtures" / "review-quality"
    manifest = root / "manifest.jsonl"
    if not manifest.is_file():
        print(f"BLOCKED: manifest 不存在：{manifest}")
        return 1
    rows = [json.loads(line) for line in manifest.read_text(encoding="utf-8").splitlines() if line.strip()]
    ok = 0
    for row in rows:
        target = root / row["file"]
        target.parent.mkdir(parents=True, exist_ok=True)
        if target.is_file() and target.stat().st_size == row["bytes"]:
            ok += 1
            continue
        req = urllib.request.Request(
            row["source"],
            headers={"User-Agent": "str-agent-review-quality", "Accept": "application/vnd.github+json"},
        )
        try:
            obj = json.loads(urllib.request.urlopen(req, timeout=60).read())
            data = base64.b64decode(obj["content"])
            target.write_bytes(data)
            ok += 1
            print(f"OK {row['file']} {len(data)}B")
        except Exception as error:
            print(f"FAIL {row['file']}: {error}")
    print(f"fetched {ok}/{len(rows)}")
    return 0 if ok == len(rows) else 1


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--real", help="真实材料 labels.jsonl 路径（可选）")
    parser.add_argument("--fetch", action="store_true", help="按 manifest 下载真实材料（GitHub Contents API）")
    args = parser.parse_args()
    if args.fetch:
        return fetch_materials()
    if args.real:
        labels = Path(args.real)
        if not labels.is_file():
            print(f"REAL MATERIALS SKIP: labels 不存在：{labels}")
            return 2
        print(f"REAL MATERIALS: {labels}（当前仅登记，评分器待材料齐备后接入）")
        return 0
    print("SYNTHETIC SCORECARD: 30 条合成材料（真实材料未提供，结果不冒充真实 precision）")
    gradlew = "gradlew.bat" if os.name == "nt" else "./gradlew"
    env = os.environ.copy()
    jdk = env.get("STRAGENT_JDK17_HOME", r"C:\Users/<user>\toolchain\jdk-17")
    env["JAVA_HOME"] = jdk
    cmd = [gradlew, "--no-daemon", ":bench:test", "--tests",
           "com.stragent.bench.review.ReviewQualityBenchTest"]
    return subprocess.run(cmd, cwd=ROOT, env=env).returncode


if __name__ == "__main__":
    sys.exit(main())
