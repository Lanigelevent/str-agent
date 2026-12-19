#!/usr/bin/env python3
"""R-20 审阅质量评分卡入口。

真实 30 份脱敏材料未随仓提供时，运行合成材料回归（bench ReviewQualityBenchTest）；
真实材料到位后可用 --real 指定 labels.jsonl（当前只做存在性检查，不伪造评分）。
"""
from __future__ import annotations

import argparse
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--real", help="真实材料 labels.jsonl 路径（可选）")
    args = parser.parse_args()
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
