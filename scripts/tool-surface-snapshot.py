#!/usr/bin/env python3
"""工具定义快照：生成或校验 tools.snapshot.json（防 rug pull——工具面即契约）。

用法：
  python scripts/tool-surface-snapshot.py --write   # 生成/刷新快照（确认变更后）
  python scripts/tool-surface-snapshot.py --check   # 与快照比对，漂移退出 1（CI 门禁）

判据：MCP 官方与 OWASP 均把「工具定义当代码、CI 快照 diff」列为防 rug pull 必控项。
--check 发现漂移时打印 +新增 / -移除 / ~变更字段 清单，确认为预期变更后 --write 刷新。

跨平台：Windows 下 subprocess 不能执行 bash 形态的 ./gradlew（WinError 193），
按 os.name 选 gradlew.bat / ./gradlew（与 scripts/publish.py 同款纪律）。
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SNAPSHOT = ROOT / "bench" / "baseline" / "tools.snapshot.json"
HASH_FILE = ROOT / "bench" / "baseline" / "tools.snapshot.sha256"


def gradlew_cmd() -> list[str]:
    return ["gradlew.bat"] if os.name == "nt" else ["./gradlew"]


OUT_REL = "build/list-tools.json"
# JavaExec 的工作目录是模块目录（实测落 host/build/），根目录作兜底——两处都查
OUT_CANDIDATES = [ROOT / "host" / "build" / "list-tools.json", ROOT / OUT_REL]


def collect() -> dict:
    """通过**文件通道**取 tools/list，不经 stdout。

    stdout 经 Gradle JavaExec 转发时会按平台默认码重编码子进程输出——Windows（GBK）
    会把中文描述毁成 U+FFFD，同一份快照在 ubuntu CI 上全条不一致（2026-12-02 实证）。
    host 的 `--list-tools <path>` 由本进程按 UTF-8 直写文件，跨平台字节一致。
    """
    for p in OUT_CANDIDATES:
        if p.exists():
            p.unlink()
    r = subprocess.run(
        gradlew_cmd() + ["-q", ":host:run", "--args=list-tools " + OUT_REL],
        cwd=ROOT, capture_output=True, text=True, encoding="utf-8", errors="replace",
    )
    found = next((p for p in OUT_CANDIDATES if p.is_file()), None)
    if found is None:
        raise SystemExit("list-tools 未生成文件（rc=%d）：\n%s"
                         % (r.returncode, (r.stdout + r.stderr)[-2000:]))
    data = json.loads(found.read_text(encoding="utf-8"))
    tools = data.get("tools") or data.get("result", {}).get("tools") or []
    normalized = [
        {
            "name": t.get("name"),
            "description": (t.get("description") or "").strip(),
            "inputSchema": t.get("inputSchema"),
            "annotations": t.get("annotations"),
        }
        for t in tools
    ]
    normalized.sort(key=lambda x: x["name"] or "")
    return {"toolCount": len(normalized), "tools": normalized}


def digest(payload: dict) -> str:
    raw = json.dumps(payload, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(raw.encode()).hexdigest()


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--write", action="store_true")
    args = ap.parse_args()

    current = collect()
    current_hash = digest(current)

    if args.write:
        SNAPSHOT.parent.mkdir(parents=True, exist_ok=True)
        SNAPSHOT.write_text(
            json.dumps(current, ensure_ascii=False, indent=2, sort_keys=True) + "\n",
            encoding="utf-8",
        )
        HASH_FILE.write_text(current_hash + "\n", encoding="utf-8")
        print(f"已写入快照：{current['toolCount']} 条工具，sha256={current_hash[:16]}…")
        return 0

    if not SNAPSHOT.is_file():
        print("缺少快照文件，先执行 --write")
        return 1

    recorded = json.loads(SNAPSHOT.read_text(encoding="utf-8"))
    if digest(recorded) != current_hash:
        old = {t["name"]: t for t in recorded.get("tools", [])}
        new = {t["name"]: t for t in current["tools"]}
        added = sorted(set(new) - set(old))
        removed = sorted(set(old) - set(new))
        changed = sorted(
            n for n in set(old) & set(new)
            if old[n] != new[n]
        )
        print("工具定义已变化：")
        for n in added:
            print(f"  + {n}")
        for n in removed:
            print(f"  - {n}")
        for n in changed:
            fields = [
                f for f in ("description", "inputSchema", "annotations")
                if old[n].get(f) != new[n].get(f)
            ]
            print(f"  ~ {n}（变更字段：{', '.join(fields)}）")
        print("\n确认变更后执行：python scripts/tool-surface-snapshot.py --write")
        return 1

    print(f"快照一致：{current['toolCount']} 条工具")
    return 0


if __name__ == "__main__":
    sys.exit(main())
